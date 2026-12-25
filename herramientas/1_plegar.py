# Deja fijo todo lo que no depende de la canción (tamaños, índices, ventanas): mismo resultado, menos trabajo.
import onnx,numpy as np,onnxruntime as o,sys
from onnx import numpy_helper as H,helper as h,TensorProto as T
def corre(m,sal):
    s=o.SessionOptions();s.graph_optimization_level=o.GraphOptimizationLevel.ORT_DISABLE_ALL;s.enable_cpu_mem_arena=False;s.enable_mem_pattern=False
    g=m.graph;n=len(g.output);g.output.extend([h.ValueInfoProto() if False else onnx.ValueInfoProto(name=x) for x in sal])
    onnx.save(m,'tmp.onnx');del g.output[n:]
    e=o.InferenceSession('tmp.onnx',s);r=e.run(sal,{'mix':np.random.RandomState(0).randn(1,2,343980).astype('f')*.1});return dict(zip(sal,r))
m=onnx.load('m.onnx');g=m.graph
sh=[n.output[0] for n in g.node if n.op_type=='Shape'];v=corre(m,sh)
nue=[n if n.op_type!='Shape' else h.make_node('Constant',[],[n.output[0]],value=H.from_array(v[n.output[0]])) for n in g.node]
del g.node[:];g.node.extend(nue)
ini={i.name for i in g.initializer};F16={i.name for i in g.initializer if i.data_type==T.FLOAT16}
c=set(ini);cn=[];vivos=[]
for n in g.node:
    if all(i in c or i=='' for i in n.input) and not any(i in F16 for i in n.input) and 'Random' not in n.op_type: c.update(n.output);cn.append(n)
    else: vivos.append(n)
usa=sorted({i for n in vivos for i in n.input if i in c and i not in ini and i});print('vivos',len(vivos),'fijos',len(usa))
v=corre(m,usa);tot=sum(a.nbytes for a in v.values());print('MB fijos',tot/1e6,sorted([(a.nbytes,a.shape,k) for k,a in v.items()],key=lambda z:-z[0])[:6])
del g.node[:];g.node.extend(vivos);g.initializer.extend([H.from_array(a,k) for k,a in v.items()])
u={i for n in vivos for i in n.input};k=[i for i in g.initializer if i.name in u];del g.initializer[:];g.initializer.extend(k);del g.value_info[:]
onnx.save(m,'f1.onnx')
