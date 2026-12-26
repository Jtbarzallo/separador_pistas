"""Vuelve a crear modelos/vientos.onnx. Uso: pip install audio-separator torch onnx onnxruntime; python 5_vientos.py 17_HP-Wind_Inst-UVR.pth
Ventana de 160 cuadros, de los que sirven los 128 del centro: 510 MB de memoria (con 512 cuadros eran 1240)."""
import sys, torch, numpy as np, onnx
from onnx import numpy_helper as nh, helper as oh
import audio_separator.separator as A, os; sys.path.insert(0, os.path.dirname(A.__file__))
from audio_separator.separator.uvr_lib_v5.vr_network import nets_new
V, O = 160, 16
class M(torch.nn.Module):
    def __init__(s): super().__init__(); s.r = nets_new.CascadedNet(1344, 218409, nout=32, nout_lstm=128); s.r.load_state_dict(torch.load(sys.argv[1], map_location='cpu'))
    def forward(s, x): return s.r(x)[:, :, :672, O:-O]
torch.onnx.export(M().eval(), torch.rand(1, 2, 672, V), 'v32.onnx', opset_version=17, input_names=['x'], output_names=['m'], dynamo=False)
import onnxruntime as ort
o=ort.SessionOptions(); o.graph_optimization_level=ort.GraphOptimizationLevel.ORT_ENABLE_BASIC; o.optimized_model_filepath='v32b.onnx'; ort.InferenceSession('v32.onnx',o)
g=onnx.load('v32b.onnx'); G=g.graph; nuevos=[];nod=[]
for i in list(G.initializer):
    a=nh.to_array(i)
    if a.dtype!=np.float32 or a.size<4096: continue
    if a.ndim==4: e=np.abs(a).reshape(a.shape[0],-1).max(1); eje=0; f=e.reshape(-1,1,1,1)
    elif a.ndim==2: e=np.abs(a).max(0); eje=1; f=e[None]
    else: print('grande sin tocar',i.name,a.shape); continue
    e=np.maximum(e,1e-9)/127; f=np.maximum(f,1e-9)/127
    q=np.clip(np.round(a/f),-127,127).astype('i1')
    G.initializer.remove(i); n=i.name
    G.initializer.extend([nh.from_array(q,n+'_q'),nh.from_array(e.astype('f4'),n+'_s'),nh.from_array(np.zeros(len(e),'i1'),n+'_z')])
    nod.append(oh.make_node('DequantizeLinear',[n+'_q',n+'_s',n+'_z'],[n],axis=eje))
v=list(G.node); del G.node[:]; G.node.extend(nod+v); onnx.save(g,'vientos.onnx')
