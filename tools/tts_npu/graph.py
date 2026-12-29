import numpy as np
import onnx
from onnx import TensorProto, helper, numpy_helper


def value(name, *shape):
    return helper.make_tensor_value_info(name, TensorProto.FLOAT, shape)


def attributes(node):
    return {item.name: helper.get_attribute_value(item) for item in node.attribute}


def uses(node):
    names = set(filter(None, node.input))
    for attr in node.attribute:
        if attr.type == onnx.AttributeProto.GRAPH:
            graph = attr.g
            free = {name for child in graph.node for name in uses(child)}
            free.difference_update(name for child in graph.node for name in child.output)
            free.difference_update(t.name for t in (*graph.input, *graph.initializer))
            names.update(free)
    return names


def subgraph(model, name, inputs, outputs):
    required = {t.name for t in outputs}
    boundary = {t.name for t in inputs}
    nodes = []
    for node in reversed(model.graph.node):
        if (required - boundary).intersection(node.output):
            nodes.append(node)
            required.difference_update(node.output)
            required.update(uses(node))
    weights = [t for t in model.graph.initializer if t.name in required]
    inputs = [t for t in inputs if t.name in required]
    assert not required.difference(t.name for t in (*inputs, *weights))
    return helper.make_model(
        helper.make_graph(nodes[::-1], name, inputs, outputs, weights),
        opset_imports=model.opset_import,
        ir_version=model.ir_version,
    )


def tokenizer(model):
    tokens = model.graph.input[0].name
    cast = helper.make_node("Cast", [tokens], ["ids"], to=TensorProto.FLOAT)
    frontend = helper.make_model(
        helper.make_graph([cast], "tokens", model.graph.input, [value("ids", 1, "sequence")]),
        opset_imports=model.opset_import,
        ir_version=model.ir_version,
    )
    frontend.metadata_props.extend(model.metadata_props)
    return frontend


def shapes(model):
    inferred = onnx.shape_inference.infer_shapes(model).graph
    return {
        item.name: [dim.dim_value for dim in item.type.tensor_type.shape.dim]
        for item in (*inferred.value_info, *inferred.input, *inferred.output)
    }


class Rewrite:
    def __init__(self, model):
        self.model = model
        self.nodes = []
        self.weights = {t.name: numpy_helper.to_array(t) for t in model.graph.initializer}
        for node in model.graph.node:
            if node.op_type == "Identity" and node.input[0] in self.weights:
                self.weights[node.output[0]] = self.weights[node.input[0]]
            if node.op_type == "Constant" and node.attribute[0].name == "value":
                self.weights[node.output[0]] = numpy_helper.to_array(node.attribute[0].t)

    def const(self, name, data, dtype="f4"):
        if name not in self.weights:
            self.weights[name] = np.asarray(data, dtype=dtype)
            self.model.graph.initializer.append(numpy_helper.from_array(self.weights[name], name))
        return name

    def add(self, name, op, *inputs, out=None, **options):
        output = out or name + "__out"
        self.nodes.append(helper.make_node(op, list(inputs), [output], name=name, **options))
        return output

    def finish(self, name):
        graph = self.model.graph
        del graph.node[:]
        graph.node.extend(self.nodes)
        return subgraph(self.model, name, graph.input, graph.output)
