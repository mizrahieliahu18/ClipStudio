set -e
cd prueba
git clone -q --depth 1 https://github.com/ggml-org/llama.cpp l
cmake -S l -B l/b -DCMAKE_BUILD_TYPE=Release -DLLAMA_CURL=OFF >/dev/null && cmake --build l/b -j4 --target llama-server >/dev/null
srv=l/b/bin/llama-server
pip install -q huggingface_hub
python -c "from huggingface_hub import hf_hub_download as d;print(d('unsloth/gemma-4-E4B-it-GGUF','gemma-4-E4B-it-Q4_K_M.gguf',local_dir='.'))"
LD_LIBRARY_PATH=$(dirname $srv) $srv -m gemma-4-E4B-it-Q4_K_M.gguf -c 8192 -t 4 --port 8080 > srv.log 2>&1 &
for i in $(seq 1 120); do curl -s localhost:8080/health | grep -q ok && break; sleep 5; done
python - <<'P'
import json,time,urllib.request
sys_=open("sys.txt").read(); he=open("he.txt").read()
body={"messages":[{"role":"system","content":sys_},{"role":"user","content":"Escribe en español este texto de Torá en hebreo, como autor (no palabra por palabra). Las citas en hebreo se traducen al español entre comillas. Subtítulos con ## delante.\n\n"+he}],"temperature":0.4,"max_tokens":3000}
t=time.time()
r=json.load(urllib.request.urlopen(urllib.request.Request("http://localhost:8080/v1/chat/completions",json.dumps(body).encode(),{"Content-Type":"application/json"}),timeout=3600))
out=r["choices"][0]["message"]["content"]
open("es.txt","w").write(out+"\n\n[tiempo: %d s, %s]"%(time.time()-t,r.get("usage")))
print(out)
P
