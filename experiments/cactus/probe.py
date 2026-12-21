"""Isolated Cactus 4.4.0 capability probe. Never changes Android sources.
Run after synthesize.py: python probe.py --assets /path/to/cactus-assets
Timings and peak RSS refer to this desktop process, never an Android phone.
"""
import os
os.environ['CACTUS_TELEMETRY'] = '0'
os.environ['DO_NOT_TRACK'] = '1'
os.environ['HF_HUB_OFFLINE'] = '1'
import argparse
import importlib.metadata
import hashlib
import json
from pathlib import Path
import platform
import resource
import time
import unicodedata
import wave
import cactus
from cactus.agent import fetch
from cactus.agent.whistle import LANGUAGES


def tokens(text):
    # Explicit normalization: casefold, strip combining accents, remove punctuation.
    normalized = unicodedata.normalize('NFD', text.casefold())
    return ''.join(c if c.isalnum() or c.isspace() else ' ' for c in normalized
                   if not unicodedata.combining(c)).split()


def wer(reference, hypothesis):
    ref, hyp = tokens(reference), tokens(hypothesis)
    previous = list(range(len(hyp) + 1))
    for i, expected in enumerate(ref, 1):
        current = [i]
        for j, actual in enumerate(hyp, 1):
            current.append(min(current[-1]+1, previous[j]+1, previous[j-1]+(expected != actual)))
        previous = current
    return {'errors': previous[-1], 'reference_words': len(ref),
            'wer': previous[-1]/len(ref) if ref else None}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--assets', type=Path, required=True)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    root = Path(__file__).resolve().parent
    output = args.output or root/'results.json'
    report = {
        'scope': 'synthetic desktop functional probe; no Android, human audio, or baseline speed comparison',
        'package_version': importlib.metadata.version('cactus-compute'),
        'engine_version': fetch.ENGINE_VERSION, 'engine_revision': fetch.ENGINE_REVISION,
        'platform': platform.system()+' '+platform.machine(),
        'whistle_languages': list(LANGUAGES),
        'model_revisions': {str(k):v for k,v in fetch.MODEL_REVISIONS.items()},
        'voice': [], 'text': [],
    }
    refs = json.loads((root/'generated/references.json').read_text())
    checksums = {}
    for name in ('whistle', 'needle3'):
        model = args.assets/(name+'.cact')
        with model.open('rb') as handle:
            actual = hashlib.file_digest(handle, 'sha256').hexdigest()
        expected = fetch.MODEL_SHA256['whistle' if name == 'whistle' else 3]
        if actual != expected:
            raise RuntimeError('Model checksum mismatch: '+name)
        checksums[name] = actual
    report['model_sha256'] = checksums
    started = time.perf_counter()
    voice = cactus.Whistle(weights=str(args.assets/'whistle.cact'))
    report['voice_load_s'] = time.perf_counter() - started
    for name in ['spanish','terms','silence']:
        path = root/'generated'/(name+'.wav')
        with wave.open(str(path)) as wav:
            duration = wav.getnframes()/wav.getframerate()
        for keywords in ([None, ['Torá','Bet Midrash','Rab','Shabat','Hashem','Moshé','Pasuk','Tehilim']] if name=='terms' else [None]):
            for trial in range(2):
                started = time.perf_counter()
                result = voice.transcribe(str(path), language='es', keywords=keywords, word_timestamps=True)
                elapsed = time.perf_counter() - started
                row = {'case':name,'trial':trial+1,'keywords':keywords,'audio_s':duration,
                       'wall_s':elapsed,'real_time_factor':elapsed/duration,'response':result}
                if name in refs:
                    row['word_error'] = wer(refs[name], result.get('text',''))
                else:
                    row['silence_empty'] = not result.get('text','').strip()
                report['voice'].append(row)
                print(name, trial+1, round(elapsed,3), repr(result.get('text')), flush=True)
    # complete() inspects proposed actions; run() would execute them, so do not use it here.
    tools = [{'type':'function','function':{'name':'open_document',
              'description':'Open an existing document by its exact title',
              'parameters':{'type':'object','properties':{'title':{'type':'string'}},'required':['title']}}}]
    with cactus.Cactus(weights=str(args.assets/'needle3.cact'), tools=tools,
                       stateless=True, auto_date=False) as agent:
        cases = {
            'action_control': 'Open the document named Clase de Shabat.',
            'editorial': 'Reescribe en español natural sin agregar ideas: Debemos ayudar a los demás sin esperar nada a cambio.',
            'translation': 'Traduce íntegramente al español: אדם צריך לעזור לחברו בלי לצפות לתמורה.',
        }
        for name, prompt in cases.items():
            started = time.perf_counter()
            result = agent.complete(prompt)
            report['text'].append({'case':name,'prompt':prompt,'wall_s':time.perf_counter()-started,'response':result})
            print(name, json.dumps(result, ensure_ascii=False), flush=True)
    # ru_maxrss is a process high-water mark, not model-only RAM or Android PSS.
    report['process_peak_rss_kib_linux'] = resource.getrusage(resource.RUSAGE_SELF).ru_maxrss
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2)+'\n')
    print(output)

if __name__ == '__main__':
    main()
