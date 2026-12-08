"""Word alignment diagnostics; no external dependencies or forced corrections."""

def align(reference, hypothesis):
    r, h = reference.split(), hypothesis.split()
    d = [[0]*(len(h)+1) for _ in range(len(r)+1)]
    for i in range(len(r)+1): d[i][0] = i
    for j in range(len(h)+1): d[0][j] = j
    for i in range(1,len(r)+1):
        for j in range(1,len(h)+1):
            d[i][j] = min(d[i-1][j]+1,d[i][j-1]+1,d[i-1][j-1]+(r[i-1]!=h[j-1]))
    i,j=len(r),len(h); out=[]
    while i or j:
        if i and j and d[i][j]==d[i-1][j-1]+(r[i-1]!=h[j-1]):
            out.append(('correct' if r[i-1]==h[j-1] else 'substitution',r[i-1],h[j-1]));i-=1;j-=1
        elif i and d[i][j]==d[i-1][j]+1:
            out.append(('deletion',r[i-1],None));i-=1
        else:
            out.append(('insertion',None,h[j-1]));j-=1
    return list(reversed(out))

def summarize(pairs, vocabulary):
    counts=dict(correct=0,substitution=0,deletion=0,insertion=0,unseen=0,unseen_correct=0)
    for reference,hypothesis in pairs:
        for op,r,h in align(reference,hypothesis):
            counts[op]+=1
            if r is not None and r not in vocabulary:
                counts['unseen']+=1
                counts['unseen_correct']+=int(op=='correct')
    n=counts['correct']+counts['substitution']+counts['deletion']
    counts['wer']=(counts['substitution']+counts['deletion']+counts['insertion'])/n if n else None
    counts['unseen_recall']=counts['unseen_correct']/counts['unseen'] if counts['unseen'] else None
    return counts

if __name__=='__main__':
    assert align('hola שלום','hola שלום')==[('correct','hola','hola'),('correct','שלום','שלום')]
    assert summarize([('a b','a x y b')],{'a'})['wer']==1
    assert summarize([('a b','')],set())['deletion']==2
    assert summarize([('','a')],set())['wer'] is None
    assert summarize([('a b','a c')],{'a'})['unseen_recall']==0
    assert summarize([('a b','a b')],{'a'})['unseen_recall']==1
    assert summarize([('a','x y z')],set())['wer']==3
    print('7 diagnostic assertions passed')
