# La atención se calcula de a 2 cabezas y no las 8 juntas: mismo resultado y mucha menos memoria.
import onnx,numpy as np
from onnx import numpy_helper as H,helper as h
m=onnx.load('f2.onnx');g=m.graph;P={o:n for n in g.node for o in n.output};U={}
for n in g.node:
    for x in n.input: U.setdefault(x,[]).append(n)
g.initializer.append(H.from_array(np.array([2]*4,'i8'),'jat_cab'));quita=set();pon={};k=0
for s in [n for n in g.node if n.op_type=='Softmax']:
    a=P[s.input[0]];b=U[s.output[0]];assert a.op_type=='MatMul' and len(b)==1 and b[0].op_type=='MatMul' and b[0].input[0]==s.output[0],(a.op_type,[x.op_type for x in b]);b=b[0];k+=1;l=[];p=f'cab{k}_'
    for q,x in zip('qkv',(a.input[0],a.input[1],b.input[1])): l.append(h.make_node('Split',[x,'jat_cab'],[f'{p}{q}{j}' for j in range(4)],name=p+q,axis=0))
    for j in range(4):
        l+=[h.make_node('MatMul',[f'{p}q{j}',f'{p}k{j}'],[f'{p}a{j}'],name=f'{p}a{j}'),h.make_node('Softmax',[f'{p}a{j}'],[f'{p}s{j}'],name=f'{p}s{j}',axis=-1),h.make_node('MatMul',[f'{p}s{j}',f'{p}v{j}'],[f'{p}o{j}'],name=f'{p}o{j}')]
    l.append(h.make_node('Concat',[f'{p}o{j}' for j in range(4)],[b.output[0]],name=p+'c',axis=0));quita|={a.name,s.name};pon[b.name]=l
nue=[]
for n in g.node:
    if n.name in quita: continue
    nue+=pon.get(n.name,[n])
del g.node[:];g.node.extend(nue);onnx.save(m,'f2c.onnx');print(k)
