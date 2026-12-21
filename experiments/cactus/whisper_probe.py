"""Run the app's pinned Whisper.cpp and exact Turbo model on the same fixtures.
Quality comparison only: each CLI invocation reloads the model, unlike the Cactus probe.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import time
from probe import wer

parser = argparse.ArgumentParser()
parser.add_argument('--cli', type=Path, required=True)
parser.add_argument('--model', type=Path, required=True)
args = parser.parse_args()
root = Path(__file__).resolve().parent
expected = '394221709cd5ad1f40c46e6031ca61bce88931e6e088c188294c6d5a55ffa7e2'
with args.model.open('rb') as source:
    actual = hashlib.file_digest(source, 'sha256').hexdigest()
if actual != expected:
    raise RuntimeError('Model checksum differs from Derashtudio')
java = (root/'../../app/src/main/java/com/clipstudio/local/ClassLanguage.java').read_text()
expression = java.split('default: return', 1)[1].split(';',1)[0]
prompt = ''.join(json.loads('"'+part+'"') for part in re.findall(r'"((?:\\.|[^"\\])*)"',expression))
refs = json.loads((root/'generated/references.json').read_text())
report = {'scope':'desktop synthetic quality comparison; no Android performance conclusion',
          'runtime':'whisper.cpp v1.7.6', 'runtime_commit':'a8d002cfd879315632a579e73f0148d06959de36',
          'model':args.model.name,'model_sha256':actual, 'threads':4,
          'hints_source':'ClassLanguage.whisperPrompt(es), no personal dictionary',
          'voice':[]}
for name in ['spanish','terms','silence']:
    for hint in ([False,True] if name=='terms' else [False]):
        stem = root/'generated'/('whisper-'+name+('-hint' if hint else ''))
        cmd = [str(args.cli.resolve()),'-m',str(args.model.resolve()),'-f',str(root/'generated'/(name+'.wav')),
               '-l','es','-t','4','-bs','1','-sns','-ojf','-otxt','-of',str(stem)]
        if hint:
            cmd += ['--prompt',prompt]
        started = time.perf_counter()
        result = subprocess.run(cmd, capture_output=True, text=True, check=True, timeout=180)
        wall = time.perf_counter()-started
        text = stem.with_suffix('.txt').read_text().strip()
        row = {'case':name,'hint':hint,'transcript':text,'wall_s_including_model_load':wall}
        if name in refs:
            row['word_error'] = wer(refs[name],text)
        else:
            row['silence_empty'] = not text
        report['voice'].append(row)
        stem.with_suffix('.log').write_text(result.stderr)
        print(name, 'hint',hint, repr(text), row.get('word_error'), flush=True)
report['hint_used'] = prompt
(root/'whisper-results.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
