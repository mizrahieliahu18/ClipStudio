"""DERA Speech: original, random-init multilingual character CTC, human read speech pilot.
FLEURS: Google, CC BY 4.0, https://huggingface.co/datasets/google/fleurs.
No pretrained weights. No private audio or transcripts. Use official speaker-disjoint splits.
"""
import argparse, hashlib, io, json, pathlib, random, time, unicodedata
import numpy as np
import scipy.signal as sig
import soundfile as sf
import pyarrow.parquet as pq
from huggingface_hub import hf_hub_download
import torch
from torch import nn

REV="10b20dadef85684efea8561331323382da703432"
LANGS=("es_419","he_il")
ALPHABET=" abcdefghijklmnñopqrstuvwxyzáéíóúüàèìòùâêîôûäëïöç0123456789'אבגדהוזחטיךכלםמןנסעףפץצקרשת"
IDS={c:i+1 for i,c in enumerate(ALPHABET)}
assert len(IDS)==len(ALPHABET)

def normalize(text):
    text=unicodedata.normalize("NFC",text.lower())
    text="".join(c if c.isalnum() or c=="'" else " " for c in text if unicodedata.category(c)!="Mn")
    return " ".join(text.split())

def mel_bank():
    f=np.arange(257)*16000/512
    edges=700*(10**(np.linspace(2595*np.log10(1+80/700),2595*np.log10(1+7600/700),66)/2595)-1)
    return np.stack([np.maximum(0,np.minimum((f-a)/(b-a),(c-f)/(c-b))) for a,b,c in zip(edges,edges[1:],edges[2:])]).astype(np.float32)
BANK=mel_bank()

def features(raw):
    x,sr=sf.read(io.BytesIO(raw),dtype="float32",always_2d=True)
    x=x.mean(axis=1)
    if sr!=16000: x=sig.resample_poly(x,16000,sr)
    if len(x)<400 or len(x)>16000*18 or not np.isfinite(x).all(): return None
    _,_,z=sig.stft(x,fs=16000,nperseg=400,noverlap=240,nfft=512,boundary=None,padded=False)
    y=np.log(np.maximum(BANK@(np.abs(z)**2),1e-9)).astype(np.float32)
    return torch.from_numpy(((y-y.mean())/(y.std()+1e-6)).T.copy())

def read_split(lang, split, limit):
    path=pathlib.Path(hf_hub_download("google/fleurs",f"{lang}/{split}-00000-of-00001.parquet",
          repo_type="dataset",revision=REV,token=False))
    with path.open("rb") as f: digest=hashlib.file_digest(f,"sha256").hexdigest()
    rows=pq.ParquetFile(path)
    out=[]; skipped=0
    for batch in rows.iter_batches(batch_size=16,columns=["audio","transcription"]):
        for row in batch.to_pylist():
            text=normalize(row["transcription"])
            raw=row["audio"]["bytes"]
            if not text or any(c not in IDS for c in text) or not raw:
                skipped+=1;continue
            x=features(raw)
            ids=[IDS[c] for c in text]
            required=len(ids)+sum(a==b for a,b in zip(ids,ids[1:]))
            if x is None or (len(x)+1)//2<required:
                skipped+=1;continue
            out.append((x,torch.tensor(ids),text,lang))
            if len(out)>=limit: break
        if len(out)>=limit: break
    if len(out)<min(limit,30): raise RuntimeError(f"Insufficient {lang}/{split} examples")
    meta=dict(language=lang,split=split,count=len(out),skipped_before_limit=skipped,sha256=digest,
              hours=round(sum(len(x[0])*.01 for x in out)/3600,4))
    print(json.dumps(meta),flush=True)
    return out,meta

class Acoustic(nn.Module):
    def __init__(self):
        super().__init__()
        self.layers=nn.ModuleList([nn.Conv1d(64,96,5,stride=2,padding=2)]+
            [nn.Conv1d(96,96,5,padding=2*d,dilation=d) for d in (1,2,4,8,1)])
        self.head=nn.Conv1d(96,len(ALPHABET)+1,1)
    def forward(self,x,l):
        x=x.transpose(1,2);l=(l+1)//2
        mask=torch.arange((x.shape[-1]+1)//2,device=x.device)[None,None,:]<l[:,None,None]
        for i,layer in enumerate(self.layers):
            z=torch.nn.functional.gelu(layer(x))
            x=(z if i==0 else x+z)*mask
        return self.head(x).log_softmax(1).permute(2,0,1),l

def batch(rows):
    x,y,t,langs=zip(*rows)
    return nn.utils.rnn.pad_sequence(x,batch_first=True),torch.tensor([len(a) for a in x]),torch.cat(y),torch.tensor([len(a) for a in y]),t,langs

def decode(ids):
    out=[];prev=-1
    for i in ids:
        if i and i!=prev:out.append(ALPHABET[i-1])
        prev=i
    return "".join(out).strip()

def edit(a,b):
    prev=list(range(len(b)+1))
    for i,x in enumerate(a,1):
        cur=[i]
        for j,y in enumerate(b,1):cur.append(min(prev[j]+1,cur[-1]+1,prev[j-1]+(x!=y)))
        prev=cur
    return prev[-1]

def measure(model,rows,train_words):
    model.eval();out={l:dict(utterances=0,exact=0,characters=0,char_errors=0,words=0,word_errors=0,unseen_reference_words=0) for l in LANGS}
    with torch.inference_mode():
        for i in range(0,len(rows),8):
            x,l,_,_,refs,langs=batch(rows[i:i+8]);z,l=model(x,l)
            for r,p,n,lang in zip(refs,z.argmax(-1).T,l,langs):
                h=decode(p[:int(n)].tolist());rw=r.split();hw=h.split();m=out[lang]
                m["utterances"]+=1;m["exact"]+=int(r==h);m["characters"]+=len(r);m["char_errors"]+=edit(r,h)
                m["words"]+=len(rw);m["word_errors"]+=edit(rw,hw);m["unseen_reference_words"]+=sum(w not in train_words[lang] for w in rw)
    for m in out.values():
        m["cer"]=m["char_errors"]/max(1,m["characters"]);m["wer"]=m["word_errors"]/max(1,m["words"])
    return out

def main():
    p=argparse.ArgumentParser();p.add_argument("--epochs",type=int,default=6);p.add_argument("--train",type=int,default=400);p.add_argument("--eval",type=int,default=60);p.add_argument("--out",type=pathlib.Path,required=True);p.add_argument("--resume",type=pathlib.Path);a=p.parse_args()
    if min(a.epochs,a.train,a.eval)<1: p.error("positive limits required")
    a.out.mkdir(parents=True,exist_ok=True);torch.manual_seed(42);torch.set_num_threads(4)
    start=time.monotonic();splits={s:[] for s in ("train","validation","test")};metadata=[]
    for lang in LANGS:
        for split in splits:
            rows,meta=read_split(lang,split,a.train if split=="train" else a.eval);splits[split]+=rows;metadata.append(meta)
    train=splits["train"];words={l:{w for _,_,t,k in train if k==l for w in t.split()} for l in LANGS}
    m=Acoustic();opt=torch.optim.AdamW(m.parameters(),lr=.001);lossfn=nn.CTCLoss(blank=0);rng=random.Random(42);history=[]
    first=0
    before=measure(m,splits["validation"],words)
    if a.resume:
        state=torch.load(a.resume,map_location="cpu",weights_only=True)
        if state["alphabet"]!=ALPHABET or state["revision"]!=REV or state["metadata"]!=metadata:
            raise ValueError("Checkpoint corpus or alphabet mismatch")
        m.load_state_dict(state["weights"]);opt.load_state_dict(state["optimizer"])
        torch.set_rng_state(state["torch_rng"]);rng.setstate(state["python_rng"])
        first=state["epoch"];history=state["history"]
    for epoch in range(first,first+a.epochs):
        m.train();total=0;count=0;order=list(range(len(train)));rng.shuffle(order);groups=[]
        for j in range(0,len(order),64):
            pool=sorted(order[j:j+64],key=lambda k:len(train[k][0]));groups.extend(pool[i:i+8] for i in range(0,len(pool),8))
        rng.shuffle(groups)
        for g in groups:
            x,l,y,yl,_,_=batch([train[k] for k in g]);z,ol=m(x+torch.randn_like(x)*.02,l);loss=lossfn(z,y,ol,yl)
            if not torch.isfinite(loss):raise RuntimeError("Nonfinite CTC loss")
            opt.zero_grad(set_to_none=True);loss.backward();nn.utils.clip_grad_norm_(m.parameters(),2.0);opt.step()
            total+=loss.item();count+=1
        val=measure(m,splits["validation"],words);row=dict(epoch=epoch+1,loss=total/count,validation=val);history.append(row)
        print(json.dumps(row),flush=True)
        tmp=a.out/"checkpoint.tmp";torch.save(dict(weights=m.state_dict(),optimizer=opt.state_dict(),alphabet=ALPHABET,epoch=epoch+1,revision=REV,metadata=metadata,history=history,torch_rng=torch.get_rng_state(),python_rng=rng.getstate()),tmp);tmp.replace(a.out/"checkpoint.pt")
    report=dict(scope="human read speech pilot, separate languages; NOT code-switch or long-form proof",pretrained_weights=False,seed=42,parameters=sum(p.numel() for p in m.parameters()),dataset="google/fleurs",license="CC-BY-4.0",revision=REV,metadata=metadata,validation_before=before,history=history,test=measure(m,splits["test"],words),seconds=round(time.monotonic()-start,2),torch=str(torch.__version__))
    (a.out/"report.json").write_text(json.dumps(report,indent=2)+"\n")
    print("DERA_HUMAN_SPEECH_REPORT "+json.dumps(report),flush=True)

if __name__=="__main__":main()
