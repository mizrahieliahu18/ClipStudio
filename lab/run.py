import json,os,re,time,urllib.request,urllib.error,gzip,base64
K=os.environ['LAB_KEY'];CAP=float(os.environ['LAB_DOLLARS']);spent=0.0
rd=lambda f:open('lab/'+f,encoding='utf8').read()
def show(name,t):
    b=base64.b64encode(gzip.compress(t.encode())).decode()
    for i in range(0,len(b),3000): print('LAB',name,b[i:i+3000],flush=True)
def ask(model,prompt,name,level='high'):
    global spent
    for go in range(5):
        if spent+.22>CAP: print('CLASE tope: no se pide',name,flush=True); return None
        body={'contents':[{'role':'user','parts':[{'text':prompt}]}],'generationConfig':{'maxOutputTokens':22000,'thinkingConfig':{'thinkingLevel':level}}}
        r=urllib.request.Request(f'https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent',json.dumps(body).encode(),{'Content-Type':'application/json','x-goog-api-key':K})
        try:
            t0=time.time(); o=json.load(urllib.request.urlopen(r,timeout=600))
        except urllib.error.HTTPError as e:
            m=e.read().decode(errors='ignore')[:200].replace(K,'***'); print('CLASE',name,model,e.code,re.sub(r'\s+',' ',m),flush=True)
            if e.code in(429,500,503): time.sleep(40*(go+1)); continue
            return None
        except Exception as e:
            spent+=.15; print('CLASE',name,model,type(e).__name__,flush=True); continue
        u=o.get('usageMetadata',{}); c=(u.get('promptTokenCount',0)*1.5+(u.get('candidatesTokenCount',0)+u.get('thoughtsTokenCount',0))*7.5)/1e6; spent+=c
        x=o['candidates'][0]; t=''.join(p.get('text','') for p in x.get('content',{}).get('parts',[]) if not p.get('thought'))
        print(f"CLASE {name} {model} {c:.3f} usd, lleva {spent:.3f}, {len(t.split())} palabras, {time.time()-t0:.0f} s, {x.get('finishReason')}",flush=True); show(name,t); return t
    return None
exec(rd('plan.py'))
print(f'CLASE total {spent:.3f} usd',flush=True)
