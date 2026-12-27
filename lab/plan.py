import subprocess
def ask1(model,prompt,name,level,top):
    worst=len(prompt)/3.2*1.5e-6+top*7.5e-6
    global spent
    for go in range(6):
        if spent+worst>CAP: print('CLASE tope: no se pide',name,flush=True); return None
        body={'contents':[{'role':'user','parts':[{'text':prompt}]}],'generationConfig':{'maxOutputTokens':top,'thinkingConfig':{'thinkingLevel':level}}}
        r=urllib.request.Request(f'https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent',json.dumps(body).encode(),{'Content-Type':'application/json','x-goog-api-key':K})
        try: o=json.load(urllib.request.urlopen(r,timeout=600))
        except urllib.error.HTTPError as e:
            print('CLASE',name,model,e.code,flush=True)
            if e.code in(429,500,503): time.sleep(40*(go+1)); continue
            return None
        except Exception as e: spent+=worst; print('CLASE',name,type(e).__name__,flush=True); return None
        u=o.get('usageMetadata',{}); c=(u.get('promptTokenCount',0)*1.5+(u.get('candidatesTokenCount',0)+u.get('thoughtsTokenCount',0))*7.5)/1e6; spent+=c
        x=o['candidates'][0]; t=''.join(p.get('text','') for p in x.get('content',{}).get('parts',[]) if not p.get('thought'))
        print(f"CLASE {name} {model} {c:.3f} usd, lleva {spent:.3f}, {len(t.split())} palabras, {x.get('finishReason')}",flush=True); show(name,t); return t
J=lambda w: subprocess.run(['java','-cp','/tmp/o','com.clipstudio.local.Lab',w],check=True)
J('plan'); p=ask1('gemini-4-hydrogen',rd('ask.txt'),'plan','low',3000)
open('lab/plan.txt','w',encoding='utf8').write(p or ''); J('told'); ask1('gemini-4-hydrogen',rd('ask.txt')+"\n\nPOR AHORA escribe solo el inicio: el primer párrafo y los tres que le siguen. El largo de arriba es para el capítulo completo.",'inicio','low',5500)
