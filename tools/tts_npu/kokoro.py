from math import isqrt, prod
from pathlib import Path
from tempfile import TemporaryDirectory

import numpy as np
import onnx
import onnxruntime as ort

from graph import Rewrite, attributes, shapes, value


FRAMES = 143
SPECTRUM = FRAMES * 120 + 1


def fix_sizes(model):
    for item in (*model.graph.input, *model.graph.output):
        for dim in item.type.tensor_type.shape.dim:
            sizes = {"frames": FRAMES, "double": FRAMES * 2, "spec": SPECTRUM}
            if dim.dim_param in sizes:
                dim.dim_value = sizes[dim.dim_param]


def expand_decoder(model):
    r = Rewrite(model)
    for i, node in enumerate(model.graph.node):
        if node.op_type not in ("ConvTranspose", "Resize"):
            r.nodes.append(node)
            continue
        name = f"up{i}_"
        x = node.input[0]
        if node.op_type == "ConvTranspose":
            assert attributes(node)["group"] == 1090
            weights = r.weights[node.input[1]]
            bias = r.const(name + "bias", r.weights[node.input[2]].reshape(1, -1, 1))
            coeff = [r.const(name + str(j), weights[:, :, j].reshape(1, -1, 1)) for j in range(3)]
            even = r.add(name + "even", "Add", r.add(name + "e", "Mul", x, coeff[1]), bias)
            padded = r.add(name + "pad", "Pad", x, r.const(name + "pads", [0, 0, 0, 0, 0, 1], "i8"), mode="constant")
            shifted = r.add(name + "slice", "Slice", padded, r.const("start", [1], "i8"),
                            r.const("end", [2147483647], "i8"), r.const("axis", [2], "i8"))
            right = r.add(name + "right", "Mul", x, coeff[2])
            left = r.add(name + "left", "Mul", shifted, coeff[0])
            odd = r.add(name + "odd", "Add", r.add(name + "sum", "Add", right, left), bias)
        else:
            even = odd = x
        axis = r.const("pair_axis", [3], "i8")
        a = r.add(name + "a", "Unsqueeze", even, axis)
        b = r.add(name + "b", "Unsqueeze", odd, axis)
        pair = r.add(name + "pair", "Concat", a, b, axis=3)
        r.add(name + "flat", "Reshape", pair, r.const("pair_shape", [1, 1090, -1], "i8"), out=node.output[0])
    return r.finish("upsample")


def normalize(r, node, key, mask, scale, axes):
    assert np.all(r.weights[node.input[1]] == 1) and np.all(r.weights[node.input[2]] == 0)
    x = node.input[0]
    valid = r.add(key + "masked", "Mul", x, mask)
    avg = r.add(key + "avg", "ReduceMean", valid, axes=axes, keepdims=1)
    mean = r.add(key + "mean", "Mul", avg, scale)
    delta = r.add(key + "diff", "Sub", x, mean)
    masked = r.add(key + "valid", "Mul", delta, mask)
    square = r.add(key + "square", "Mul", masked, masked)
    raw = r.add(key + "raw", "ReduceMean", square, axes=axes, keepdims=1)
    variance = r.add(key + "variance", "Mul", raw, scale)
    eps = r.const(key + "eps", attributes(node)["epsilon"])
    denom = r.add(key + "sqrt", "Sqrt", r.add(key + "offset", "Add", variance, eps))
    if len(axes) == 1:
        r.add(key + "norm", "Div", delta, denom, out=node.output[0])
    else:
        inv = r.add(key + "inv", "Reciprocal", denom)
        r.add(key + "norm", "Mul", delta, inv, out=node.output[0])


def encoder(model):
    model = expand_decoder(model)
    fix_sizes(model)
    graph = model.graph
    graph.input.extend([value("mf", 1, 1, FRAMES), value("m2", 1, 1, 2 * FRAMES)])
    dims = shapes(model)
    r = Rewrite(model)
    for name in ("mf", "m2"):
        fraction = r.add(name + "valid", "ReduceMean", name, axes=[2], keepdims=1)
        r.add(name + "inv", "Reciprocal", fraction, out=name + "scale")
    for i, node in enumerate(graph.node):
        key = f"enc{i}_"
        y = node.output[0]
        if node.op_type == "InstanceNormalization":
            mask = "mf" if dims[node.input[0]][-1] == FRAMES else "m2"
            normalize(r, node, key, mask, mask + "scale", [2])
        elif node.op_type == "LeakyRelu" or i == 268 or y == graph.output[0].name:
            mask = "mf" if dims.get(y, [2 * FRAMES])[-1] == FRAMES else "m2"
            result = r.add(key + "op", node.op_type, *node.input, **attributes(node))
            r.add(key + "valid", "Mul", result, mask, out=y)
        else:
            r.nodes.append(node)
    return r.finish("encoder")


def optimize(model):
    with TemporaryDirectory() as directory:
        path = Path(directory) / "basic.onnx"
        options = ort.SessionOptions()
        options.intra_op_num_threads = 1
        options.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_BASIC
        options.optimized_model_filepath = str(path)
        ort.InferenceSession(model.SerializeToString(), options, providers=["CPUExecutionProvider"])
        return onnx.load(path)


def rank_four(model):
    graph = model.graph
    for tensor in graph.initializer:
        if list(tensor.dims) in ([1, 128, 1], [1, 256, 1]):
            tensor.dims.insert(2, 1)
    r = Rewrite(model)
    inputs = sorted(t.name for t in graph.input if len(t.type.tensor_type.shape.dim) == 3)
    for name in inputs:
        r.add(name + "_4d", "Unsqueeze", name, r.const("expand", [2], "i8"), out=name + "_4d")
    for i, node in enumerate(graph.node):
        key = f"gen{i}_"
        x = [name + "_4d" if name in inputs else name for name in node.input]
        y = node.output[0]
        target = y + "_4d" if y == graph.output[0].name else y
        params = attributes(node)
        op = node.op_type
        if op in ("Conv", "ConvTranspose"):
            x[1] = r.const(key + "w", r.weights[x[1]][:, :, None, :])
            for attr in ("kernel_shape", "dilations", "strides"):
                params[attr] = [1] + params[attr]
            left, right = params["pads"]
            params["pads"] = [0, left, 0, right]
        elif op == "Reshape":
            shape = r.weights[x[1]].tolist()
            assert len(shape) == 3 and shape[-1] == 1
            x[1] = r.const(key + "shape", shape + [1], "i8")
        elif op == "Pow":
            assert r.weights[x[1]].item() == 2
            op, x = "Mul", [x[0], x[0]]
        elif op == "Div":
            op, x = "Mul", [x[0], r.const(key + "factor", 1 / r.weights[x[1]].item())]
        elif op == "Pad":
            assert r.weights[x[1]].tolist() == [0, 0, 1, 0, 0, 0]
            mirror = r.add(key + "mirror", "Slice", x[0], r.const("one", [1], "i8"),
                           r.const("two", [2], "i8"), r.const("three", [3], "i8"))
            r.add(key + "concat", "Concat", mirror, x[0], axis=3, out=target)
            continue
        r.add(node.name or key + op, op, *x, out=target, **params)
        if target != y:
            r.add("exit", "Squeeze", target, "expand", out=y)
    return r.finish("rank_four")


def pair(length):
    height = max(i for i in range(1, isqrt(length) + 1) if length % i == 0)
    return [height, length // height]


def fold(model):
    fix_sizes(model)
    dims = shapes(model)
    r = Rewrite(model)
    for i, node in enumerate(model.graph.node):
        x, y = node.input[0], node.output[0]
        shape = dims.get(y, [])
        key = f"fold{i}_"
        if node.op_type == "Squeeze" and y == model.graph.output[0].name:
            r.add("result", "Reshape", x, r.const("result_shape", [1, 22, SPECTRUM], "i8"), out=y)
        elif len(shape) != 4 or shape[-1] <= 1:
            r.nodes.append(node)
        elif node.op_type in ("ConvTranspose", "Conv", "Unsqueeze", "Concat"):
            target = r.const(key + "target", [1, shape[1], *pair(shape[-1])], "i8")
            if node.op_type == "Unsqueeze":
                r.add(key + "enter", "Reshape", x, target, out=y)
                continue
            if node.op_type == "Concat":
                assert node.name.endswith("concat")
                src = node.input[1]
                flat = r.add(key + "flat", "Reshape", src, r.const(key + "shape", dims[src], "i8"))
                a = r.add(key + "mirror", "Slice", flat, r.const("one", [1], "i8"),
                          r.const("two", [2], "i8"), r.const("three", [3], "i8"))
                result = r.add(key + "merge", "Concat", a, flat, axis=3)
            else:
                flat = r.add(key + "flatten", "Reshape", x, r.const(key + "shape", dims[x], "i8"))
                result = r.add(node.name, node.op_type, flat, *node.input[1:], **attributes(node))
            r.add(key + "restore", "Reshape", result, target, out=y)
        else:
            r.nodes.append(node)
    return r.finish("fold")


def generator(model):
    model = fold(rank_four(optimize(model)))
    graph = model.graph
    r = Rewrite(model)
    dims = shapes(model)
    masks = {}
    factors = {}
    for i, length in enumerate([20 * FRAMES, SPECTRUM]):
        label = f"mask{i}"
        graph.input.append(value(label, 1, 1, length))
        shape = r.const(label + "size", [1, 1, *pair(length)], "i8")
        masks[length] = r.add(label + "reshape", "Reshape", label, shape)
        fraction = r.add(label + "frac", "ReduceMean", masks[length], axes=[2, 3], keepdims=1)
        factors[length] = r.add(label + "inv", "Reciprocal", fraction)
    for i, node in enumerate(graph.node):
        key = f"out{i}_"
        x = node.input[0]
        if node.op_type == "InstanceNormalization":
            length = prod(dims[x][2:])
            normalize(r, node, key, masks[length], factors[length], [2, 3])
        elif node.op_type == "Reshape" and node.name.endswith("_flatten"):
            conv = graph.node[i + 1]
            assert conv.op_type in ("Conv", "ConvTranspose")
            if "noise_convs." in conv.name or "/ups.0/" in conv.name:
                r.nodes.append(node)
                continue
            valid = r.add(key + "crop", "Mul", x, masks[prod(dims[x][2:])])
            r.add(key + "flat", "Reshape", valid, node.input[1], out=node.output[0])
        else:
            r.nodes.append(node)
    result = r.finish("generator")
    result.graph.initializer.sort(key=lambda t: t.name)
    return result
