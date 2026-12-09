"""Independent contextual ASR pilot; compare fixed validation, no private audio."""
import argparse, json, pathlib, random, time
import torch
import train as tr
from acoustic_v2 import AcousticV2
from expand_train import inspect

def main():
    p=argparse.ArgumentParser();p.add_argument("--out",type=pathlib.Path,required=True)
    p.add_argument("--train",type=int,default=800);p.add_argument("--epochs",type=int,default=8)
    p.add_argument("--spanish-only",action="store_true",help="Train only on Spanish; remove Hebrew output symbols entirely")
    a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
    if a.spanish_only:
        tr.LANGS=("es_419",)
        tr.ALPHABET=" abcdefghijklmnñopqrstuvwxyzáéíóúüàèìòùâêîôûäëïöç0123456789\'"
        tr.IDS={ch:i+1 for i,ch in enumerate(tr.ALPHABET)}
        assert len(tr.IDS)==len(tr.ALPHABET) and not any("\u0590"<=ch<="\u05ff" for ch in tr.ALPHABET)
    torch.set_num_threads(4);torch.manual_seed(42);rng=random.Random(42);start=time.monotonic()
    train=[];valid=[];meta=[];words={}
    for lang in tr.LANGS:
        rows,m=tr.read_split(lang,"train",a.train);meta.append(m);train+=rows
        words[lang]={w for _,_,t,_ in rows for w in t.split()}
        rows,m=tr.read_split(lang,"validation",60);meta.append(m);valid+=rows
    model=AcousticV2(len(tr.ALPHABET)+1)
    opt=torch.optim.AdamW(model.parameters(),lr=.001);lossfn=torch.nn.CTCLoss(blank=0)
    history=[];best=(float("inf"),float("inf"));best_epoch=None;best_metrics=None
    for epoch in range(1,a.epochs+1):
        model.train();order=list(range(len(train)));rng.shuffle(order);groups=[]
        for j in range(0,len(order),64):
            pool=sorted(order[j:j+64],key=lambda i:len(train[i][0]))
            groups.extend(pool[i:i+8] for i in range(0,len(pool),8))
        rng.shuffle(groups);total=0
        for g in groups:
            x,l,y,yl,_,_=tr.batch([train[i] for i in g]);z,ol=model(x+torch.randn_like(x)*.02,l)
            loss=lossfn(z,y,ol,yl)
            if not torch.isfinite(loss):raise RuntimeError("nonfinite CTC loss")
            opt.zero_grad(set_to_none=True);loss.backward();torch.nn.utils.clip_grad_norm_(model.parameters(),2);opt.step();total+=loss.item()
        metrics=inspect(model,valid,words)
        score=tuple(sum(metrics[lang][k] for lang in tr.LANGS)/len(tr.LANGS) for k in ("wer","cer"))
        history.append(dict(epoch=epoch,loss=total/len(groups),validation={l:{k:v for k,v in m.items() if k!="examples"} for l,m in metrics.items()}))
        state=dict(architecture="AcousticV2",weights=model.state_dict(),optimizer=opt.state_dict(),epoch=epoch,alphabet=tr.ALPHABET,revision=tr.REV,metadata=meta,torch_rng=torch.get_rng_state(),python_rng=rng.getstate())
        tmp=a.out/"last.tmp";torch.save(state,tmp);tmp.replace(a.out/"last.pt")
        if score<best:
            best=score;best_epoch=epoch;best_metrics=metrics
            tmp=a.out/"best.tmp";torch.save(state,tmp);tmp.replace(a.out/"best.pt")
        report=dict(scope="fixed monolingual human validation; no independent test or mixed-language claim",languages=list(tr.LANGS),alphabet=tr.ALPHABET,initialization="random; no pretrained weights",dataset="Google FLEURS CC BY 4.0",parameters=sum(p.numel() for p in model.parameters()),metadata=meta,best_epoch=best_epoch,best_validation=best_metrics,history=history,seconds=round(time.monotonic()-start,2))
        (a.out/"report.json").write_text(json.dumps(report,ensure_ascii=False,indent=2)+"\n")
        print("DERA_V2_REPORT "+json.dumps(report,ensure_ascii=False),flush=True)
if __name__=="__main__":main()
