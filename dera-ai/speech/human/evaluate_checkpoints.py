"""Evaluate saved original DERA Speech checkpoints on validation only."""
import argparse, json, hashlib
from pathlib import Path
import torch
import train as tr
from diagnostics import summarize

def evaluate(checkpoint, rows, words, metadata):
    state=torch.load(checkpoint,map_location="cpu",weights_only=True)
    if state["alphabet"]!=tr.ALPHABET or state["revision"]!=tr.REV:
        raise ValueError("Checkpoint vocabulary or revision mismatch")
    expected=[m for m in state["metadata"] if m["split"] in ("train","validation")]
    if expected!=metadata:
        raise ValueError("Checkpoint data mismatch")
    model=tr.Acoustic()
    model.load_state_dict(state["weights"])
    model.eval()
    pairs={lang:[] for lang in tr.LANGS}
    with torch.inference_mode():
        for i in range(0,len(rows),8):
            x,l,_,_,refs,langs=tr.batch(rows[i:i+8])
            z,l=model(x,l)
            for ref,p,n,lang in zip(refs,z.argmax(-1).T,l,langs):
                pairs[lang].append((ref,tr.decode(p[:int(n)].tolist())))
    out={}
    for lang,p in pairs.items():
        counts=summarize(p,words[lang])
        reference_words=sum(len(r.split()) for r,h in p)
        assert sum(counts[k] for k in ("correct","substitution","deletion"))==reference_words
        assert counts["substitution"]+counts["deletion"]+counts["insertion"]==sum(tr.edit(r.split(),h.split()) for r,h in p)
        out[lang]={"utterances":len(p),"reference_words":reference_words,
                   "empty_hypotheses":sum(not h for r,h in p),
                   "exact_utterances":sum(r==h for r,h in p),**counts}
    with checkpoint.open("rb") as f: digest=hashlib.file_digest(f,"sha256").hexdigest()
    return {"epoch":state["epoch"],"checkpoint_sha256":digest,"metrics":out}

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--checkpoint",type=Path,action="append",required=True)
    p.add_argument("--out",type=Path,required=True)
    a=p.parse_args()
    torch.set_num_threads(4)
    meta=[];valid=[];words={}
    for lang in tr.LANGS:
        train,m=tr.read_split(lang,"train",400);meta.append(m)
        words[lang]={w for _,_,t,_ in train for w in t.split()}
        del train
        rows,m=tr.read_split(lang,"validation",60);meta.append(m);valid+=rows
    report={"scope":"validation only; separate monolingual human read speech; no retraining or test tuning",
            "dataset_revision":tr.REV,"metadata":meta,
            "checkpoints":[evaluate(c,valid,words,meta) for c in a.checkpoint]}
    a.out.parent.mkdir(parents=True,exist_ok=True)
    a.out.write_text(json.dumps(report,indent=2)+"\n")
    print("DERA_DIAGNOSTIC_REPORT "+json.dumps(report),flush=True)

if __name__=="__main__":main()
