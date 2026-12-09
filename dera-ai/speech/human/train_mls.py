"""Spanish MLS pilot: preserve own model, more speech and independently trained char LM."""
import argparse, hashlib, json, pathlib, random, time
import torch
import pyarrow.parquet as pq
from huggingface_hub import hf_hub_download, HfApi
import train as tr
from acoustic_v2 import AcousticV2
from diagnostics import summarize
from spanish_decode import CharLM, beam
from expand_train import inspect

def mls(limit, shard=0):
    repo="facebook/multilingual_librispeech"
    rev=HfApi().dataset_info(repo,revision="2e83e61",token=False).sha
    if not 0<=shard<30: raise ValueError("Invalid MLS training shard")
    file=f"spanish/train-{shard:05d}-of-00030.parquet"
    path=pathlib.Path(hf_hub_download(repo,file,revision=rev,repo_type="dataset",token=False))
    with path.open("rb") as f: digest=hashlib.file_digest(f,"sha256").hexdigest()
    table=pq.ParquetFile(path);rows=[];texts=[];skipped=0
    columns=set(table.schema_arrow.names)
    text_col=next((name for name in ("transcript","transcription","text","sentence") if name in columns),None)
    print("MLS_SCHEMA "+json.dumps(sorted(columns)),flush=True)
    if "audio" not in columns or text_col is None:
        raise ValueError("Unsupported MLS schema: "+str(sorted(columns)))
    if not pq.ParquetFile(path).schema_arrow.field(text_col).type.equals(__import__("pyarrow").string()) and not __import__("pyarrow").types.is_large_string(table.schema_arrow.field(text_col).type):
        raise ValueError("MLS transcript field must be text")
    for batch in table.iter_batches(batch_size=32,columns=["audio",text_col]):
        for row in batch.to_pylist():
            if not isinstance(row[text_col],str):skipped+=1;continue
            t=tr.normalize(row[text_col])
            if not t or any(c not in tr.IDS for c in t):continue
            texts.append(t)
            if len(rows)>=limit:continue
            raw=row["audio"]["bytes"]
            if not raw:skipped+=1;continue
            x=tr.features(raw);ids=[tr.IDS[c] for c in t]
            required=len(ids)+sum(a==b for a,b in zip(ids,ids[1:]))
            if x is None or (len(x)+1)//2<required:skipped+=1;continue
            rows.append((x,torch.tensor(ids),t,"es_419"))
    if len(rows)<100:raise RuntimeError("Insufficient eligible MLS recordings")
    meta=dict(dataset=repo,license="CC-BY-4.0",revision=rev,filename=file,sha256=digest,
              text_column=text_col,count=len(rows),hours=sum(len(r[0])*.01 for r in rows)/3600,text_rows=len(texts),skipped=skipped)
    print("MLS_DATA "+json.dumps(meta),flush=True)
    return rows,texts,meta

def compare(model,valid,words,lm):
    model.eval();pairs={k:[] for k in ("greedy","beam","beam_lm")}
    with torch.inference_mode():
        for i in range(0,len(valid),8):
            x,l,_,_,refs,_=tr.batch(valid[i:i+8]);z,n=model(x,l)
            for j,(r,k) in enumerate(zip(refs,n)):
                logits=z[:int(k),j]
                p=logits.tolist()
                for method,h in (("greedy",tr.decode(logits.argmax(-1).tolist())),
                                 ("beam",beam(p,tr.ALPHABET)),("beam_lm",beam(p,tr.ALPHABET,lm=lm,alpha=.25))):
                    pairs[method].append((r,h))
    return {name:dict(**summarize(items,words),cer=sum(tr.edit(r,h) for r,h in items)/sum(len(r) for r,h in items),
                      examples=[dict(reference=r,hypothesis=h) for r,h in items[:6]])
            for name,items in pairs.items()}

def main():
    p=argparse.ArgumentParser();p.add_argument("--initial",type=pathlib.Path,required=True)
    p.add_argument("--out",type=pathlib.Path,required=True);p.add_argument("--mls",type=int,default=2400)
    p.add_argument("--epochs",type=int,default=3);p.add_argument("--shards",type=int,nargs="+",default=[0]);a=p.parse_args()
    if len(set(a.shards))!=len(a.shards):p.error("Duplicate shards")
    a.out.mkdir(parents=True,exist_ok=True);torch.set_num_threads(4);torch.manual_seed(42);rng=random.Random(42)
    state=torch.load(a.initial,map_location="cpu",weights_only=True)
    tr.ALPHABET=state["alphabet"];tr.IDS={c:i+1 for i,c in enumerate(tr.ALPHABET)};tr.LANGS=("es_419",)
    assert state["architecture"]=="AcousticV2" and state["revision"]==tr.REV
    assert all(m["language"]=="es_419" for m in state["metadata"])
    assert not any(0x590<=ord(c)<=0x5ff for c in tr.ALPHABET)
    train,mt=tr.read_split("es_419","train",1600)
    valid,mv=tr.read_split("es_419","validation",60)
    assert state["metadata"]==[mt,mv],"FLEURS corpus mismatch"
    extra=[];texts=[];shard_meta=[]
    for shard in a.shards:
        rows,ts,sm=mls(a.mls,shard);extra+=rows;texts+=ts;shard_meta.append(sm)
    mm=dict(shards=shard_meta,count=len(extra),hours=sum(m['hours'] for m in shard_meta),text_rows=len(texts))
    # Validation text is never used to fit the language model.
    train+=extra;texts += [r[2] for r in train[:1600]]
    words={w for r in train for w in r[2].split()};lm=CharLM(texts,tr.ALPHABET)
    model=AcousticV2(len(tr.ALPHABET)+1);model.load_state_dict(state["weights"])
    opt=torch.optim.AdamW(model.parameters(),lr=.0005);lossfn=torch.nn.CTCLoss(blank=0)
    initial=compare(model,valid,words,lm);best=min(v["wer"] for v in initial.values());best_epoch=0
    best_metrics=initial;history=[]
    def save(name,epoch):
        target=a.out/name;tmp=target.with_suffix(".tmp")
        torch.save(dict(architecture="AcousticV2",weights=model.state_dict(),optimizer=opt.state_dict(),
                        alphabet=tr.ALPHABET,revision=tr.REV,metadata=[mt,mv],mls_metadata=mm,
                        epoch=epoch,torch_rng=torch.get_rng_state(),python_rng=rng.getstate()),tmp);tmp.replace(target)
    def report():
        d=dict(scope="Spanish fixed validation only; MLS selected-shard subset, not speaker-balanced",
               dataset_attribution="Google FLEURS; Pratap et al. Multilingual LibriSpeech, CC BY 4.0",
               mls=mm,fleurs=[mt,mv],train_hours=mt["hours"]+mm["hours"],initial=initial,
               best_epoch=best_epoch,best_validation=best_metrics,history=history,alpha=.25,beam_width=8)
        tmp=a.out/"report.tmp";tmp.write_text(json.dumps(d,ensure_ascii=False,indent=2)+"\n");tmp.replace(a.out/"report.json")
        print("DERA_MLS_REPORT "+json.dumps(d,ensure_ascii=False),flush=True)
    save("best.pt",0);report()
    # Preserve learned language model counts, not the source audio or user data.
    (a.out/"lm.json").write_text(json.dumps({"alphabet":lm.alphabet,"n":lm.n,"counts":lm.count},ensure_ascii=False))
    for epoch in range(1,a.epochs+1):
        model.train();order=list(range(len(train)));rng.shuffle(order);groups=[]
        for j in range(0,len(order),64):
            pool=sorted(order[j:j+64],key=lambda i:len(train[i][0]))
            groups.extend(pool[i:i+8] for i in range(0,len(pool),8))
        rng.shuffle(groups);total=0
        for g in groups:
            x,l,y,yl,_,_=tr.batch([train[i] for i in g]);z,ol=model(x+torch.randn_like(x)*.02,l)
            loss=lossfn(z,y,ol,yl)
            if not torch.isfinite(loss):raise RuntimeError("nonfinite loss")
            opt.zero_grad(set_to_none=True);loss.backward();torch.nn.utils.clip_grad_norm_(model.parameters(),2);opt.step();total+=loss.item()
        scores=compare(model,valid,words,lm)
        history.append(dict(epoch=epoch,loss=total/len(groups),validation={k:{x:y for x,y in v.items() if x!="examples"} for k,v in scores.items()}))
        save("last.pt",epoch)
        if min(v["wer"] for v in scores.values())<best:
            best=min(v["wer"] for v in scores.values());best_epoch=epoch;best_metrics=scores;save("best.pt",epoch)
        report()
if __name__=="__main__":main()
