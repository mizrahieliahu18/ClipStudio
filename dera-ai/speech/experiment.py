"""Random-init isolated-word acoustic experiment, synthetic Spanish voices only."""
import io, json, pathlib, subprocess, time
import numpy as np
from scipy import signal
from scipy.io import wavfile
import torch
from torch import nn
WORDS = [('shalom','shalóm','he'),('salon','salón','es'),('halaja','halajá','he'),('naranja','naranja','es'),('minian','minián','he'),('mi_nina','mi niña','es'),('kavana','kavaná','he'),('cabana','cabaña','es'),('tora','torá','he'),('toda','toda','es'),('shabat','shabát','he'),('sabado','sábado','es')]
TRAIN = [(v,s,p) for v in ('es+m1','es+f1','es-la+m2','es-la+f2') for s in (135,165,195) for p in (40,60)]
TEST = [(v,s,p) for v in ('es+m3','es-la+f3') for s in (145,180) for p in (45,55)]
def feature(text,voice,speed,pitch):
    raw=subprocess.check_output(['espeak','--stdout','-v',voice,'-s',str(speed),'-p',str(pitch),text])
    sr,audio=wavfile.read(io.BytesIO(raw))
    x=signal.resample_poly(audio.astype(np.float32)/32768,16000,sr)
    x=x/(np.max(np.abs(x))+1e-6)
    active=np.flatnonzero(np.abs(x)>.015)
    if not len(active): raise ValueError('silent audio')
    x=x[max(0,active[0]-160):active[-1]+161]
    if len(x)>24000: raise ValueError('unexpected duration')
    x=np.pad(x,(0,24000-len(x)))
    _,_,z=signal.stft(x,fs=16000,nperseg=400,noverlap=240,nfft=512,boundary=None,padded=False)
    hz=700*(10**(np.linspace(2595*np.log10(1+100/700),2595*np.log10(1+7600/700),50)/2595)-1)
    bins=np.arange(257)*16000/512
    filters=np.stack([np.maximum(0,np.minimum((bins-a)/(b-a),(c-bins)/(c-b))) for a,b,c in zip(hz,hz[1:],hz[2:])])
    y=np.log(np.maximum(filters@(np.abs(z)**2),1e-8)).astype(np.float32)
    return ((y-y.mean())/(y.std()+1e-6))[None,:,:]
def dataset(conditions):
    x=[];y=[]
    for i,(_,spoken,_) in enumerate(WORDS):
        for v,s,p in conditions:
            x.append(feature(spoken,v,s,p));y.append(i)
    return torch.tensor(np.stack(x)),torch.tensor(y)
class Acoustic(nn.Module):
    def __init__(self):
        super().__init__()
        self.net=nn.Sequential(nn.Conv2d(1,12,5,padding=2),nn.BatchNorm2d(12),nn.ReLU(),nn.MaxPool2d(2),nn.Conv2d(12,24,3,padding=1),nn.BatchNorm2d(24),nn.ReLU(),nn.MaxPool2d(2),nn.Conv2d(24,32,3,padding=1),nn.ReLU(),nn.AdaptiveAvgPool2d((4,6)),nn.Flatten(),nn.Linear(32*4*6,len(WORDS)))
    def forward(self,x): return self.net(x)
def measure(m,x,y):
    m.eval()
    with torch.no_grad(): pred=torch.cat([m(b).argmax(1) for b in x.split(32)])
    return {'correct':int((pred==y).sum()),'total':len(y),'per_word':{w[0]:{'correct':int(((pred==y)&(y==i)).sum()),'total':int((y==i).sum())} for i,w in enumerate(WORDS)}}
def main():
    torch.set_num_threads(2);torch.manual_seed(42)
    start=time.monotonic();x,y=dataset(TRAIN);xt,yt=dataset(TEST)
    model=Acoustic();before=measure(model,xt,yt)
    opt=torch.optim.AdamW(model.parameters(),lr=.002)
    for epoch in range(12):
        model.train()
        for idx in torch.randperm(len(y)).split(24):
            batch=x[idx]+torch.randn_like(x[idx])*.04
            loss=nn.functional.cross_entropy(model(batch),y[idx]);opt.zero_grad();loss.backward();opt.step()
    after=measure(model,xt,yt)
    torch.save({'state_dict':model.state_dict(),'words':WORDS},pathlib.Path(__file__).with_name('acoustic.pt'))
    report={'scope':'synthetic isolated-word recognition; Hebrew loanwords rendered by Spanish TTS; not continuous ASR','pretrained_weights':False,'parameters':sum(p.numel() for p in model.parameters()),'train':len(y),'test':len(yt),'train_conditions':TRAIN,'test_conditions':TEST,'epochs':12,'before':before,'after':after,'seconds':round(time.monotonic()-start,2),'torch':torch.__version__}
    pathlib.Path(__file__).with_name('result.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps(report,ensure_ascii=False))
if __name__=='__main__':main()
