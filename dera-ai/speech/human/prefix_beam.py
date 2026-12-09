"""Open-vocabulary CTC prefix beam search; no lexicon or language model."""
import math
from itertools import product

NEG = -math.inf

def add(a, b):
    if a == NEG: return b
    if b == NEG: return a
    m = max(a, b)
    return m + math.log1p(math.exp(-abs(a-b)))

def prefix_beam(frames, alphabet, width=16):
    if width < 1 or len(set(alphabet)) != len(alphabet):
        raise ValueError("invalid beam or alphabet")
    beams = {(): (0., NEG)}
    for frame in frames:
        if len(frame) != len(alphabet)+1 or any(math.isnan(x) or x == math.inf for x in frame):
            raise ValueError("invalid frame")
        nxt = {}
        def merge(p, b=NEG, n=NEG):
            old = nxt.get(p, (NEG, NEG))
            nxt[p] = (add(old[0], b), add(old[1], n))
        for p, (b,n) in beams.items():
            total = add(b,n)
            merge(p, b=total+frame[0])
            for c in range(1,len(frame)):
                if p and c == p[-1]:
                    merge(p, n=n+frame[c])
                    merge(p+(c,), n=b+frame[c])
                else:
                    merge(p+(c,), n=total+frame[c])
        beams = dict(sorted(nxt.items(), key=lambda kv: (-add(*kv[1]), kv[0]))[:width])
    p, scores = min(beams.items(), key=lambda kv: (-add(*kv[1]), kv[0]))
    return "".join(alphabet[c-1] for c in p), add(*scores)

def self_test():
    def collapse(path):
        return "".join("ab"[c-1] for i,c in enumerate(path) if c and (i==0 or c!=path[i-1]))
    for probs in [
        [[.4,.35,.25],[.4,.35,.25]],
        [[.1,.8,.1],[.8,.1,.1],[.1,.8,.1]],
        [[.2,.3,.5],[.3,.6,.1],[.5,.2,.3],[.1,.2,.7]],
    ]:
        exact = {}
        for path in product(range(3), repeat=len(probs)):
            s = collapse(path)
            exact[s] = exact.get(s,0.)+math.prod(probs[i][c] for i,c in enumerate(path))
        h, score = prefix_beam([[math.log(x) for x in f] for f in probs],"ab",128)
        assert abs(math.exp(score)-max(exact.values()))<1e-12 and abs(exact[h]-max(exact.values()))<1e-12
    assert prefix_beam([], "ab")[0]==""
    assert prefix_beam([[0.,NEG,NEG]],"ab")[0]==""
    assert prefix_beam([[NEG,0.,NEG],[0.,NEG,NEG],[NEG,0.,NEG]],"ab")[0]=="aa"
    print("Six CTC prefix beam assertions passed; no human accuracy claim")

if __name__ == "__main__":
    self_test()
