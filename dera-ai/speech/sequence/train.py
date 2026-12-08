"""Random-init character CTC recognizer; synthetic experiment only."""
import io, json, random, subprocess, time, pathlib, struct, argparse
import numpy as np
from scipy import signal
from scipy.io import wavfile
import torch
from torch import nn
ROOT=pathlib.Path(__file__).resolve().parent
KNOWN='shalóm salón halajá naranja minián niña mi kavaná cabaña torá toda shabát sábado ana leo paz casa mesa sol luna amigo libro agua día noche'.split()
UNSEEN='avión ventana corazón medicina teléfono computadora hospital manzana perro jardín'.split()
ABC=' abcdefghijklmnñopqrstuvwxyzáéíóúü'; IDS={c:i+1 for i,c in enumerate(ABC)}
TRAIN=['es+m1','es+f1','es-la+m2','es-la+f2']; VAL=['es+m3']; TEST=['es-la+f3','es+m4']
hz=700*(10**(np.linspace(2595*np.log10(1+80/700),2595*np.log10(1+7600/700),34)/2595)-1);bins=np.arange(257)*16000/512
BANK=np.stack([np.maximum(0,np.minimum((bins-a)/(b-a),(c-bins)/(c-b))) for a,b,c in zip(hz,hz[1:],hz[2:])]).astype(np.float32)
def feature(t,v,s,p):
    b=bytearray(subprocess.check_output(['espeak','--stdout','-v',v,'-s',str(s),'-p',str(p),t]));i=b.find(b'data',12);struct.pack_into('<I',b,4,len(b)-8);struct.pack_into('<I',b,i+4,len(b)-i-8)
    sr,w=wavfile.read(io.BytesIO(b));x=signal.resample_poly(w.astype(np.float32)/32768,16000,sr);x=x/(np.max(np.abs(x))+1e-6);a=np.flatnonzero(np.abs(x)>.01);x=x[max(0,a[0]-320):a[-1]+321]
    _,_,z=signal.stft(x,fs=16000,nperseg=400,noverlap=240,nfft=512,boundary=None,padded=False);y=np.log(np.maximum(BANK@(np.abs(z)**2),1e-8)).astype(np.float32);return torch.from_numpy(((y-y.mean())/(y.std()+1e-6)).T.copy())
def dataset():
    r=random.Random(42);used=set()
    def make(n,voices,unknown=False):
        d=[]
        while len(d)<n:
            words=r.choices(KNOWN,k=r.randint(2,3))
            if unknown:words[r.randrange(len(words))]=r.choice(UNSEEN)
            t=' '.join(words)
            if t in used:continue
            used.add(t);d.append((feature(t,r.choice(voices),r.randint(135,190),r.randint(39,61)),torch.tensor([IDS[c] for c in t]),t))
        return d
    return [make(480,TRAIN),make(48,VAL),make(48,TEST),make(48,TEST,True)]
def batch(d):
    x,y,t=zip(*d);return nn.utils.rnn.pad_sequence(x,batch_first=True),torch.tensor([len(v) for v in x]),torch.cat(y),torch.tensor([len(v) for v in y]),t
class Acoustic(nn.Module):
    def __init__(self):
        super().__init__();self.layers=nn.ModuleList([nn.Conv1d(32,64,5,stride=2,padding=2)]+[nn.Conv1d(64,64,5,dilation=d,padding=2*d) for d in (1,2,4,8,1)]);self.head=nn.Conv1d(64,len(ABC)+1,1)
    def forward(self,x,l):
        x=x.transpose(1,2);l=(l+1)//2
        for i,layer in enumerate(self.layers):
            z=torch.nn.functional.gelu(layer(x));x=z if i==0 else z+x;x=x*(torch.arange(x.shape[-1])[None,None,:]<l[:,None,None])
        return self.head(x).log_softmax(1).permute(2,0,1),l
def decode(v):
    out=[];p=-1
    for k in v:
        if k and k!=p:out.append(ABC[k-1])
        p=k
    return ''.join(out).strip()
def edit(a,b):
    r=list(range(len(b)+1))
    for i,x in enumerate(a,1):
        q=[i]
        for j,y in enumerate(b,1):q.append(min(r[j]+1,q[-1]+1,r[j-1]+(x!=y)))
        r=q
    return r[-1]
def measure(m,d):
    m.eval();pairs=[]
    with torch.no_grad():
        for j in range(0,len(d),24):
            x,l,_,_,t=batch(d[j:j+24]);p,l=m(x,l);pairs.extend((r,decode(v[:int(n)].tolist())) for r,v,n in zip(t,p.argmax(-1).T,l))
    ce=sum(edit(r,h) for r,h in pairs);cn=sum(len(r) for r,h in pairs);we=sum(edit(r.split(),h.split()) for r,h in pairs);wn=sum(len(r.split()) for r,h in pairs)
    return dict(cer=ce/cn,wer=we/wn,char_errors=ce,characters=cn,word_errors=we,words=wn,exact=sum(r==h for r,h in pairs),utterances=len(pairs),pairs=[dict(reference=r,hypothesis=h) for r,h in pairs])
def main():
    p=argparse.ArgumentParser();p.add_argument('--epochs',type=int,default=10);p.add_argument('--resume',action='store_true');a=p.parse_args();torch.set_num_threads(2);torch.manual_seed(42);start=time.monotonic()
    cache=ROOT/'features.pt'
    if cache.exists():tr,va,te,un=torch.load(cache,weights_only=True)
    else:tr,va,te,un=dataset();torch.save([tr,va,te,un],cache)
    print('dataset ready',round(time.monotonic()-start,2),flush=True)
    m=Acoustic();opt=torch.optim.AdamW(m.parameters(),lr=.001);lossfn=nn.CTCLoss(blank=0);path=ROOT/'sequence.pt';first=0;history=[]
    if a.resume:
        s=torch.load(path,weights_only=True);m.load_state_dict(s['weights']);opt.load_state_dict(s['optimizer']);torch.set_rng_state(s['rng']);first=s['epochs'];history=s['history']
    for ep in range(first,first+a.epochs):
        m.train();total=0;order=torch.randperm(len(tr)).tolist();groups=[]
        for j in range(0,len(order),120):
            pool=sorted(order[j:j+120],key=lambda i:len(tr[i][0]));groups.extend(pool[k:k+24] for k in range(0,len(pool),24))
        for i in torch.randperm(len(groups)).tolist():
            x,l,y,yl,_=batch([tr[k] for k in groups[i]]);z,ol=m(x+torch.randn_like(x)*.025,l);loss=lossfn(z,y,ol,yl)
            if not torch.isfinite(loss):raise ValueError('nonfinite CTC loss')
            opt.zero_grad(set_to_none=True);loss.backward();nn.utils.clip_grad_norm_(m.parameters(),2.0);opt.step();total+=loss.item()
        v=measure(m,va);row=dict(epoch=ep+1,loss=total/len(groups),validation_cer=v['cer'],validation_wer=v['wer']);history.append(row);print(json.dumps(row),flush=True)
        tmp=path.with_suffix('.tmp');torch.save(dict(weights=m.state_dict(),optimizer=opt.state_dict(),rng=torch.get_rng_state(),epochs=ep+1,alphabet=ABC,history=history),tmp);tmp.replace(path)
    result=dict(scope='synthetic Spanish TTS sequences; not human speech or native Hebrew',pretrained_weights=False,parameters=sum(p.numel() for p in m.parameters()),training=len(tr),validation=len(va),epochs=first+a.epochs,history=history,known_words_new_phrases=measure(m,te),phrases_with_unseen_words=measure(m,un),seconds=round(time.monotonic()-start,2),torch=str(torch.__version__))
    (ROOT/'result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n');print(json.dumps({k:{x:y for x,y in v.items() if x!='pairs'} if isinstance(v,dict) else v for k,v in result.items() if k!='history'},ensure_ascii=False),flush=True)
if __name__=='__main__':main()
