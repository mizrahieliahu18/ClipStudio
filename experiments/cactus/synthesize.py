"""Spanish synthetic fixtures, not recordings or a quality benchmark."""
import ctypes as C
import json
from pathlib import Path
import subprocess
import wave
import espeakng_loader

root = Path(__file__).resolve().parent
out = root / 'generated'
out.mkdir(exist_ok=True)
lib = espeakng_loader.load_library()
lib.espeak_Initialize.argtypes = [C.c_int, C.c_int, C.c_char_p, C.c_int]
rate = lib.espeak_Initialize(1, 0, str(Path(espeakng_loader.get_data_path()).parent).encode(), 0)
if rate <= 0:
    raise RuntimeError('eSpeak initialization failed')
lib.espeak_SetVoiceByName.argtypes = [C.c_char_p]
if lib.espeak_SetVoiceByName(b'es') != 0:
    raise RuntimeError('Spanish voice unavailable')
lib.espeak_Synth.argtypes = [C.c_void_p, C.c_size_t, C.c_uint, C.c_int, C.c_uint, C.c_uint, C.c_void_p, C.c_void_p]
CALLBACK = C.CFUNCTYPE(C.c_int, C.POINTER(C.c_short), C.c_int, C.c_void_p)
frames = []
@CALLBACK
def collect(samples, count, events):
    if samples and count:
        frames.append(C.string_at(samples, count * 2))
    return 0
lib.espeak_SetSynthCallback(collect)
cases = {
    'spanish': 'Esta es una enseñanza importante. Debemos ayudar a los demás sin esperar nada a cambio.',
    'terms': 'Hoy estudiamos Torá en el Bet Midrash. El Rab habló de Shabat, de Hashem y de Moshé. Después leímos un Pasuk y un capítulo de Tehilim.',
}
for name, text in cases.items():
    frames.clear()
    raw = text.encode('utf-8') + b'\0'
    if lib.espeak_Synth(raw, len(raw), 0, 1, 0, 1, None, None) != 0:
        raise RuntimeError('eSpeak synthesis failed')
    lib.espeak_Synchronize()
    source = out / (name + '-source.wav')
    with wave.open(str(source), 'wb') as wav:
        wav.setnchannels(1); wav.setsampwidth(2); wav.setframerate(rate)
        wav.writeframes(b''.join(frames))
    subprocess.run(['ffmpeg','-hide_banner','-loglevel','error','-y','-i',str(source),'-ar','16000','-ac','1',str(out/(name+'.wav'))],check=True)
    source.unlink()
(out/'references.json').write_text(json.dumps(cases, ensure_ascii=False, indent=2)+'\n')
with wave.open(str(out/'silence.wav'), 'wb') as wav:
    wav.setnchannels(1); wav.setsampwidth(2); wav.setframerate(16000)
    wav.writeframes(bytes(16000 * 2 * 3))
lib.espeak_Terminate()
print('Generated Spanish fixtures and silence')
