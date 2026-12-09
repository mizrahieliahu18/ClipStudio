"""Independent random-init acoustic encoder: contextual BiGRU CTC, no language forcing."""
import torch
from torch import nn
from torch.nn.utils.rnn import pack_padded_sequence, pad_packed_sequence

class AcousticV2(nn.Module):
    def __init__(self, classes):
        super().__init__()
        self.front=nn.Conv1d(64,96,5,stride=2,padding=2)
        self.norm=nn.LayerNorm(96)
        self.context=nn.GRU(96,64,batch_first=True,bidirectional=True)
        self.outnorm=nn.LayerNorm(128)
        self.head=nn.Linear(128,classes)
    def forward(self,x,l):
        # Ignore padding both before convolution and in recurrent context.
        x=x.masked_fill(torch.arange(x.shape[1],device=x.device)[None,:,None]>=l[:,None,None],0)
        x=self.norm(torch.nn.functional.gelu(self.front(x.transpose(1,2)).transpose(1,2)))
        l=(l+1)//2
        p=pack_padded_sequence(x,l.cpu(),batch_first=True,enforce_sorted=False)
        y,_=self.context(p)
        y,_=pad_packed_sequence(y,batch_first=True,total_length=x.shape[1])
        return self.head(self.outnorm(y)).log_softmax(-1).transpose(0,1),l

def smoke():
    torch.manual_seed(42);torch.set_num_threads(2)
    m=AcousticV2(9)
    x=torch.randn(2,41,64);l=torch.tensor([41,23]);m.eval()
    with torch.no_grad():
        z,n=m(x,l);z1,n1=m(x[1:2,:23],l[1:2]);assert torch.allclose(z[:12,1],z1[:,0],atol=2e-5)
        assert z.shape==(21,2,9) and n.tolist()==[21,12]
    m.train();opt=torch.optim.AdamW(m.parameters(),lr=.003);lossfn=nn.CTCLoss(blank=0)
    targets=torch.tensor([1,2,3,4,5,6]);sizes=torch.tensor([3,3]);history=[]
    for step in range(60):
        z,n=m(x,l);loss=lossfn(z,targets,n,sizes);assert torch.isfinite(loss)
        opt.zero_grad();loss.backward();opt.step();history.append(loss.item())
    assert history[-1]<.2*history[0],history
    print({'parameters_test':sum(p.numel() for p in m.parameters()),'initial_loss':history[0],'final_loss':history[-1],'padding_invariance':True,'scope':'two synthetic tensors; not speech'})
if __name__=='__main__':smoke()
