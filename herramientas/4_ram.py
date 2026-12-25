# El motor "reutiliza" memoria de tamaños conocidos y así llega a 2 GB; sin conocerlos de antemano la suelta enseguida (0,7 GB).
import onnx
m=onnx.load('f2c.onnx');g=m.graph;I={i.name:i for i in g.initializer};u={n.input[1] for n in g.node if n.op_type=='Reshape'}|{x for n in g.node if n.op_type=='Slice' for x in n.input[1:3]}|{n.input[1] for n in g.node if n.op_type=='Split' and len(n.input)>1}
for k in sorted(u&set(I)): g.input.append(onnx.helper.make_tensor_value_info(k,I[k].data_type,list(I[k].dims)))
onnx.save(m,'f5.onnx')
import numpy as np
from onnx import numpy_helper as H,helper as h
g.initializer.append(H.from_array(np.array([1,2,343980],'i8'),'jat_forma'));g.input.append(h.make_tensor_value_info('jat_forma',7,[3]))
for n in g.node:
    for i,x in enumerate(n.input):
        if x=='mix': n.input[i]='jat_mix'
g.node.insert(0,h.make_node('Reshape',['mix','jat_forma'],['jat_mix'],name='jat_mix'));onnx.save(m,'f4x.onnx')
