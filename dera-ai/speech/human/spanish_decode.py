"""Open-vocabulary character CTC prefix beam + own smoothed character LM."""
import math
from collections import Counter, defaultdict
NEG=-math.inf
def add(a,b):
    if a==NEG:return b
    if b==NEG:return a
    m=max(a,b)
    return m+math.log1p(math.exp(min(a,b)-m))
class CharLM:
    def __init__(self,texts,alphabet,n=4):
        self.n=n; self.alphabet=alphabet; self.count=defaultdict(Counter)
        for text in texts:
            hist=""
            for c in text:
                if c not in alphabet:continue
                for k in range(min(n-1,len(hist))+1):
                    self.count[hist[-k:] if k else ""][c]+=1
                hist=(hist+c)[-(n-1):]
        self.total={k:sum(v.values()) for k,v in self.count.items()}
    def score(self,prefix,c):
        # Interpolated backoff with nonzero probability for every character.
        prob=1/len(self.alphabet)
        for k in range(min(self.n-1,len(prefix))+1):
            h=prefix[-k:] if k else ""
            if h in self.count:
                prob=(self.count[h][c]+5*prob)/(self.total[h]+5)
        return math.log(prob)
def beam(log_probs,alphabet,width=8,topk=8,lm=None,alpha=0.0):
    # Prefix state stores blank/nonblank path mass; LM applies only on extension.
    states={"":(0.,NEG)}
    for row in log_probs:
        ids=sorted(range(len(row)),key=lambda i:row[i],reverse=True)[:topk]
        nexts=defaultdict(lambda:(NEG,NEG))
        for p,(pb,pn) in states.items():
            total=add(pb,pn)
            b,n=nexts[p];nexts[p]=(add(b,total+float(row[0])),n)
            choices=set(ids)
            if p: choices.add(alphabet.index(p[-1])+1)
            for i in choices:
                if i==0:continue
                c=alphabet[i-1];v=float(row[i])
                same=bool(p and p[-1]==c)
                if same:
                    b,n=nexts[p];nexts[p]=(b,add(n,pn+v))
                q=p+c
                s=(pb if same else total)+v
                if lm is not None and alpha:s+=alpha*lm.score(p,c)
                b,n=nexts[q];nexts[q]=(b,add(n,s))
        states=dict(sorted(nexts.items(),key=lambda x:add(*x[1]),reverse=True)[:width])
    return max(states,key=lambda p:add(*states[p])).strip()
def smoke():
    def lp(rows):return [[math.log(x) for x in r] for r in rows]
    assert beam(lp([[.01,.98,.01],[.98,.01,.01],[.01,.98,.01]]),"ab")=="aa"
    assert beam(lp([[.01,.98,.01],[.01,.98,.01]]),"ab")=="a"
    assert beam(lp([[.98,.01,.01]]),"ab")==""
    lm=CharLM(["ab ab ab","ab"],"ab ")
    assert lm.score("a","b")>lm.score("a","a")
    assert math.isfinite(lm.score("zz"," "))
    # Exact enumeration against unpruned prefix beam on a tiny distribution.
    import itertools
    rows=[[.4,.35,.25],[.3,.4,.3],[.5,.2,.3]]
    mass=Counter()
    for path in itertools.product(range(3),repeat=3):
        s="";prev=-1;prob=1
        for i,k in enumerate(path):
            prob*=rows[i][k]
            if k and k!=prev:s+="ab"[k-1]
            prev=k
        mass[s]+=prob
    assert beam(lp(rows),"ab",width=100,topk=3)==max(mass,key=mass.get)
    print("6 prefix/LM assertions passed")
if __name__=="__main__":smoke()
