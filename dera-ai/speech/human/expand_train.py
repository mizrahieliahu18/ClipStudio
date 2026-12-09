"""Broaden licensed human training; retain best validation checkpoint, expose literal examples."""
import argparse, json, pathlib, random, time
import torch
import train as tr
from diagnostics import summarize

def inspect(model, rows, words):
    model.eval(); pairs={lang:[] for lang in tr.LANGS}
    with torch.inference_mode():
        for i in range(0,len(rows),8):
            x,l,_,_,refs,langs=tr.batch(rows[i:i+8]); z,l=model(x,l)
            for r,p,n,lang in zip(refs,z.argmax(-1).T,l,langs):
                pairs[lang].append((r,tr.decode(p[:int(n)].tolist())))
    out={}
    for lang,items in pairs.items():
        c=summarize(items,words[lang]); chars=sum(len(r) for r,h in items)
        c["cer"]=sum(tr.edit(r,h) for r,h in items)/max(1,chars)
        c["exact_utterances"]=sum(r==h for r,h in items)
        c["utterances"]=len(items)
        # Fixed first six, not best-looking examples. FLEURS, CC BY 4.0.
        c["examples"]=[dict(reference=r,hypothesis=h) for r,h in items[:6]]
        out[lang]=c
    return out

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--out",type=pathlib.Path,required=True)
    p.add_argument("--initial",type=pathlib.Path,required=True)
    p.add_argument("--train",type=int,default=1600)
    p.add_argument("--epochs",type=int,default=18)
    a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
    torch.set_num_threads(4);torch.manual_seed(42);rng=random.Random(42);start=time.monotonic()
    train=[];valid=[];meta=[];words={}
    for lang in tr.LANGS:
        rows,m=tr.read_split(lang,"train",a.train);meta.append(m);train+=rows
        words[lang]={w for _,_,t,_ in rows for w in t.split()}
        rows,m=tr.read_split(lang,"validation",60);meta.append(m);valid+=rows
    state=torch.load(a.initial,map_location="cpu",weights_only=True)
    if state["alphabet"]!=tr.ALPHABET or state["revision"]!=tr.REV:
        raise ValueError("Initial model mismatch")
    for m in meta:
        old=next(x for x in state["metadata"] if x["language"]==m["language"] and x["split"]==m["split"])
        if old["sha256"]!=m["sha256"] or (m["split"]=="validation" and old!=m):
            raise ValueError("Corpus or validation mismatch")
    if any(m["count"]<=400 for m in meta if m["split"]=="train"):
        raise ValueError("Training corpus did not expand")
    model=tr.Acoustic();model.load_state_dict(state["weights"])
    opt=torch.optim.AdamW(model.parameters(),lr=.0005)
    lossfn=torch.nn.CTCLoss(blank=0)
    def key(metrics):return tuple(sum(metrics[l][k] for l in tr.LANGS)/len(tr.LANGS) for k in ("wer","cer"))
    base=inspect(model,valid,words);best=key(base);best_epoch=0;history=[]
    def save(name,epoch):
        target=a.out/name;tmp=target.with_suffix(".tmp")
        torch.save(dict(weights=model.state_dict(),optimizer=opt.state_dict(),alphabet=tr.ALPHABET,
                        revision=tr.REV,metadata=meta,epoch=epoch,source_epoch=state["epoch"],
                        torch_rng=torch.get_rng_state(),python_rng=rng.getstate()),tmp);tmp.replace(target)
    save("best.pt",0);best_metrics=base
    def report():
        data=dict(scope="expanded human read speech validation only; no test or code-switch claim",
                  dataset="Google FLEURS CC BY 4.0",revision=tr.REV,metadata=meta,
                  source_epoch=state["epoch"],initialization="own DERA checkpoint; no third-party pretrained ASR",
                  optimizer_reset=True,initial=base,best_epoch=best_epoch,best_validation=best_metrics,
                  history=history,seconds=round(time.monotonic()-start,2))
        (a.out/"report.json").write_text(json.dumps(data,ensure_ascii=False,indent=2)+"\n")
        print("DERA_EXPANDED_REPORT "+json.dumps(data,ensure_ascii=False),flush=True)
    report()
    for epoch in range(1,a.epochs+1):
        model.train();order=list(range(len(train)));rng.shuffle(order);groups=[]
        for j in range(0,len(order),64):
            pool=sorted(order[j:j+64],key=lambda i:len(train[i][0]))
            groups.extend(pool[i:i+8] for i in range(0,len(pool),8))
        rng.shuffle(groups);total=0
        for g in groups:
            x,l,y,yl,_,_=tr.batch([train[i] for i in g]);z,ol=model(x+torch.randn_like(x)*.02,l)
            loss=lossfn(z,y,ol,yl)
            if not torch.isfinite(loss):raise RuntimeError("Nonfinite loss")
            opt.zero_grad(set_to_none=True);loss.backward();torch.nn.utils.clip_grad_norm_(model.parameters(),2);opt.step();total+=loss.item()
        metrics=inspect(model,valid,words)
        history.append(dict(epoch=epoch,loss=total/len(groups),validation={l:{k:v for k,v in m.items() if k!="examples"} for l,m in metrics.items()}))
        save("last.pt",epoch)
        if key(metrics)<best:
            best=key(metrics);best_epoch=epoch;best_metrics=metrics;save("best.pt",epoch)
        report()
if __name__=="__main__":main()
