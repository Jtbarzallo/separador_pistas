# Cambia las dos transformadas de Fourier del modelo (hechas "a la fuerza") por una rápida: 4096 = 64 x 64, y dos señales reales por cada compleja.
import onnx,numpy as np,sys
from onnx import numpy_helper as H,helper as h
m=onnx.load('f1.onnx');g=m.graph;I={i.name:i for i in g.initializer};A=lambda k:H.to_array(I[k])
N=4096;n=np.arange(N);k=np.arange(2049)
def forma(B,nom):
    B=B[:,0,:].astype('d');ang=2*np.pi*np.outer(k,n)/N;C=np.cos(ang) if 'c' in nom else np.sin(ang)
    # B = a_k * w_n * C
    w=B[0] if 'c' in nom else None
    return B,C
sc,ss=A('/real_stft/Constant_14_output_0')[:,0],A('/real_stft/Constant_15_output_0')[:,0]
ic,is_=A('/real_istft/Constant_7_output_0')[:,0],A('/real_istft/Constant_8_output_0')[:,0]
ang=2*np.pi*np.outer(k,n)/N;C=np.cos(ang);S=np.sin(ang)
ws=sc[0].astype('d');sg=np.sign((ss*S*ws).sum());print('stft error',abs(sc-ws*C).max(),abs(ss-sg*ws*S).max(),'signo',sg)
wi=ic[0].astype('d');hn=np.hanning(N+1)[:N];a=((ic*C*hn).sum(1)/((C*hn)**2).sum(1));b=(is_*S*hn).sum(1)/np.maximum(((S*hn)**2).sum(1),1e-9);b[[0,2048]]=0
print('istft error',abs(ic-a[:,None]*hn*C).max(),abs(is_-b[:,None]*hn*S).max(),abs(is_).max(),'a',a[[0,1,2,2047,2048]]*N,'b',b[[0,1,2,2047,2048]]*N)
nod=[];
def c(nom,v): g.initializer.append(H.from_array(np.asarray(v),nom));return nom
cnt=[0]
def op(t,*e,**a): cnt[0]+=1;s=f'jat_{t}_{cnt[0]}';nod.append(h.make_node(t,list(e),[s],name=s,**a));return s
def partes(s,trozos,eje): r=[f'{s}_p{q}' for q in range(len(trozos))];nod.append(h.make_node('Split',[s,c(s+'_t',np.array(trozos,'i8'))],r,name=s+'_split',axis=eje));return r
i8=lambda *v:np.array(v,'i8')
def M128(sig): W=np.exp(sig*2j*np.pi*np.outer(np.arange(64),np.arange(64))/64);return np.block([[W.real,W.imag],[-W.imag,W.real]]).astype('f')      # [re|im] @ M
def fft64(re,im,F,sig,p):
    """re, im: [F,4096] -> [F,4096]; exp(sig 2 pi i k n / N)"""
    mm=c(p+'M',M128(sig)) if p+'M' not in I else p+'M'
    f=lambda x: op('Transpose',op('Reshape',x,c(p+f'r{cnt[0]}',i8(F,64,64))),perm=[0,2,1])      # [F,kb,ka]
    y=op('MatMul',op('Concat',f(re),f(im),axis=2),mm);r,i=partes(y,[64,64],2)                 # [F,kb,na]
    W=np.exp(sig*2j*np.pi*np.outer(np.arange(64),np.arange(64))/N);tc,ts=c(p+'tc',W.real.astype('f')),c(p+'ts',W.imag.astype('f'))
    r2=op('Sub',op('Mul',r,tc),op('Mul',i,ts));i2=op('Add',op('Mul',r,ts),op('Mul',i,tc))
    t=lambda x: op('Transpose',x,perm=[0,2,1])
    y=op('MatMul',op('Concat',t(r2),t(i2),axis=2),mm);r,i=partes(y,[64,64],2)                 # [F,na,nb]
    z=lambda x,q: op('Reshape',t(x),c(p+q,i8(F,4096)))
    return z(r,'zr'),z(i,'zi')
espejo=(-np.arange(2049))%N
# ---- STFT: entrada [2,1,351232]; salidas conv [2,2049,340]
e='/real_stft/Pad_output_0'
idx=(np.arange(340)[:,None]*1024+n[None]).astype('i8')
x=op('Reshape',e,c('jx',i8(2,343,1024)));cu=[op('Slice',x,c(f'js{j}',i8(j)),c(f'je{j}',i8(j+340)),c(f'ja{j}',i8(1))) for j in range(4)]
fr=op('Mul',op('Concat',*cu,axis=2),c('jw',ws.astype('f')))                                    # [2,340,4096]
q=partes(fr,[1,1],0);re=op('Reshape',q[0],c('jq0',i8(340,4096)));im=op('Reshape',q[1],c('jq1',i8(340,4096)))
zr,zi=fft64(re,im,340,-1,'jf')
ga=lambda x,nom,ix: op('Gather',x,c(nom,ix.astype('i8')),axis=1)
ar,ai,br,bi=ga(zr,'g1',k),ga(zi,'g2',k),ga(zr,'g3',espejo),ga(zi,'g4',espejo);med=c('jm',np.float32(.5));men=c('jmn',np.float32(-.5))
Lr=op('Mul',op('Add',ar,br),med);Li=op('Mul',op('Sub',ai,bi),med);Rr=op('Mul',op('Add',ai,bi),med);Ri=op('Mul',op('Sub',ar,br),men)
def junta(a_,b_,nom,sal):
    y=op('Concat',op('Unsqueeze',a_,c(nom+'a',i8(0))),op('Unsqueeze',b_,c(nom+'b',i8(0))),axis=0);nod.append(h.make_node('Transpose',[y],[sal],name=nom,perm=[0,2,1]))
if sg>0: Li=op('Neg',Li);Ri=op('Neg',Ri)
junta(Lr,Rr,'jsr','/real_stft/Conv_output_0');junta(Li,Ri,'jsi','/real_stft/Conv_1_output_0')
stft=nod[:];nod.clear()
# ---- ISTFT: re, im [12,2049,340] -> suma [12,1,351232]
# y = w * sum_k ( a_k Re cos + b_k Im sin );  a = media real de 2 lados
P=lambda x,nom,co: op('Transpose',op('Mul',op('Reshape',x,c(nom,i8(6,2,2049,340))),c(nom+'k',co.astype('f').reshape(2049,1))),perm=[1,0,3,2])   # [2,6,340,2049]
co=a.copy()/2;co[[0,2048]]*=2;cb=-b.copy()/2                                                    # Re(X e^{i}) = Xr cos - Xi sin
def lr(x,nom): q=partes(x,[1,1],0);return [op('Reshape',y,c(f'{nom}{j}',i8(2040,2049))) for j,y in enumerate(q)]
Lr,Rr=lr(P('/real_istft/Gather_5_output_0','p1',co),'l1');Li,Ri=lr(P('/real_istft/Gather_6_output_0','p2',cb),'l2')
dp=lambda x,nom: ga(x,nom,np.arange(2047,0,-1))
zr=op('Concat',op('Sub',Lr,Ri),dp(op('Add',Lr,Ri),'d1'),axis=1);zi=op('Concat',op('Add',Li,Rr),dp(op('Sub',Rr,Li),'d2'),axis=1)
yr,yi=fft64(zr,zi,2040,1,'ji')
y=op('Concat',op('Unsqueeze',yr,c('u1',i8(0))),op('Unsqueeze',yi,c('u2',i8(0))),axis=0)          # [2,2040,4096]
y=op('Mul',op('Reshape',y,c('o1',i8(2,6,340,4,1024))),c('o2',hn.astype('f').reshape(4,1024)));q=partes(y,[1]*4,3);s=None
for j,x in enumerate(q):
    x=op('Pad',op('Reshape',x,c(f'o3{j}',i8(12,340,1024))),c(f'o4{j}',i8(0,j,0,0,3-j,0)));s=x if s is None else op('Add',s,x)
s=op('Transpose',op('Reshape',s,c('o5',i8(2,6,351232))),perm=[1,0,2]);nod.append(h.make_node('Reshape',[s,c('o6',i8(12,1,351232))],['/real_istft/Add_output_0'],name='jat_fin'))
nue=[]
for x in g.node:
    if x.name=='/real_stft/Conv': nue+=stft;continue
    if x.name=='/real_stft/Conv_1' or x.name.startswith('/real_istft/ConvTranspose'): continue
    if x.name=='/real_istft/Add': nue+=nod;continue
    nue.append(x)
del g.node[:];g.node.extend(nue);u={i for x in nue for i in x.input};ke={}
for i in g.initializer:
    if i.name in u: ke[i.name]=i
ke=list(ke.values());del g.initializer[:];g.initializer.extend(ke);onnx.save(m,'f2.onnx')
