import argparse
import gc
from pathlib import Path

import numpy as np
import onnx

from graph import Rewrite, subgraph, tokenizer, value
from kokoro import encoder, generator
from recipe import GraphSource


ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets/npu"


def htp_probe():
    graph = onnx.helper.make_graph(
        [
            onnx.helper.make_node("Mul", ["x", "x"], ["square"]),
            onnx.helper.make_node("Add", ["square", "x"], ["y"]),
        ],
        "htp_probe", [value("x", 1, 32)], [value("y", 1, 32)],
    )
    model = onnx.helper.make_model(graph, ir_version=8, opset_imports=[onnx.helper.make_opsetid("", 17)])
    onnx.checker.check_model(model)
    return model.SerializeToString()


def supertonic(model, estimator):
    graph = model.graph
    rewrite = Rewrite(model)
    producers = {name: n for n in graph.node for name in n.output}
    expand = set()
    for node in graph.node:
        if node.op_type != "Conv" or estimator and "dwconv" not in node.name:
            continue
        parent = producers.get(node.input[0])
        if not parent or parent.op_type != "DequantizeLinear":
            expand.update(node.input[1:])

    def index(name, i):
        return rewrite.const(name, [i], "i8")

    op = rewrite.add
    for node in graph.node:
        y = node.output[0]
        if node.op_type == "DequantizeLinear" and y in expand:
            w, scale, zero = [rewrite.weights[i] for i in node.input]
            assert all(a.i == 0 for a in node.attribute if a.name == "axis")
            shape = (-1,) + (1,) * (w.ndim - 1)
            rewrite.const(y, (w.astype("f4") - zero.reshape(shape)) * scale.reshape(shape))
        elif estimator and node.op_type == "Pad":
            assert node.attribute[0].s == b"edge"
            x, padding = node.input
            before, after = rewrite.weights[padding][[2, 5]]
            name = node.name + "_edge"
            axis = index("axis", 2)
            left = op(name + "_L", "Slice", x, index("first", 0), index("second", 1), axis)
            right = op(name + "_R", "Slice", x, index("last", -1), index("end", 2147483647), axis)
            op(name, "Concat", *([left] * before + [x] + [right] * after), axis=2, out=y)
        elif estimator and node.name.endswith("/act/Mul_1"):
            prev = producers[node.input[0]]
            x = prev.input[0]
            erf = producers[producers[prev.input[1]].input[0]]
            assert erf.op_type == "Erf" and producers[erf.input[0]].input[0] == x
            name = node.name + "_gelu_"
            square = op(name + "square", "Mul", x, x)
            scaled = op(name + "scaled", "Mul", square, rewrite.const("cubic", np.sqrt(8 / np.pi) * 0.044715))
            factor = op(name + "factor", "Add", scaled, rewrite.const("factor", np.sqrt(8 / np.pi)))
            gate = op(name + "gate", "Sigmoid", op(name + "poly", "Mul", factor, x))
            op(name, "Mul", x, gate, out=y)
        else:
            rewrite.nodes.append(node)
    return rewrite.finish("estimator" if estimator else "vocoder")


def coqui(model):
    graph = model.graph
    at = lambda i, *shape: value(graph.node[i].output[0], *shape)
    assert graph.node[6360].name == "/waveform_decoder/conv_pre/Conv"
    pre = [value("/Add_output_0", 1, 192, "frames"), at(6, 1, 256, 1), value("/Unsqueeze_4_output_0", 1, 1, "frames")]
    latent = [at(6359, 1, 192, "frames"), pre[1]]
    yield "text", subgraph(model, "text", graph.input, pre)
    flow = subgraph(model, "flow", pre, latent)
    rewrite = Rewrite(flow)
    for node in flow.graph.node:
        if node.op_type == "Slice" and node.name.startswith("/flow/Slice"):
            assert rewrite.weights[node.input[-1]].item() == -1
            reverse = rewrite.const("reverse", np.arange(191, -1, -1), "i8")
            rewrite.add(node.name, "Gather", node.input[0], reverse, axis=1, out=node.output[0])
        else:
            rewrite.nodes.append(node)
    yield "flow", rewrite.finish("flow")
    yield "wave", subgraph(model, "wave", latent, [value("output", 1, 1, "wave")])


def kokoro(model):
    graph = model.graph
    at = lambda i, *shape: value(graph.node[i].output[0], *shape)
    assert graph.node[4779].name == "/decoder/generator/conv_post/Conv"
    pre = [
        at(2776, 1, 512, "frames"), at(2572, 1, "double"), at(2578, 1, "double"),
        at(2781, 1, 128), at(3281, 1, 22, "spec"),
    ]
    encoded = [at(3056, 1, 512, "double")]
    spectrum = [at(4779, 1, 22, "spec")]
    yield "text", subgraph(model, "text", graph.input, pre)
    yield "encoder", encoder(subgraph(model, "encoder", pre, encoded))
    yield "generator", generator(subgraph(model, "generator", encoded + pre, spectrum))
    yield "wave", subgraph(model, "wave", spectrum, [value("audio", "wave")])


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("models", type=Path)
    parser.add_argument("--out", type=Path, default=ASSETS)
    parser.add_argument("--engine", choices=["coqui", "kokoro", "supertonic"])
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    (args.out / "htp.probe").write_bytes(htp_probe())
    if args.engine in (None, "supertonic"):
        for name, file, digest in [
            ("vector", "vector_estimator", "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd"),
            ("vocoder", "vocoder", "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152"),
        ]:
            path = args.models / "supertonic" / (file + ".int8.onnx")
            source = GraphSource(path, digest)
            source.write(supertonic(onnx.load(path), name == "vector"), args.out / (name + ".recipe"))
    for split, folder, digest in [
        (coqui, "vits-coqui-pl-mai_female", "74bd98e84c42961d58b3523ec2a9a98549480b23c3d9e8e1dd52e2f03eb00575"),
        (kokoro, "kokoro-v1_0", "b40f62b166ac8164b0627ef48a0b358eda0985e272fb03ef5252e7206305da11"),
    ]:
        name = split.__name__
        if args.engine not in (None, name):
            continue
        path = args.models / folder / "model.onnx"
        source = GraphSource(path, digest)
        model = onnx.load(path)
        source.write(tokenizer(model), args.out / f"{name}_tokens.recipe")
        for stage, graph in split(model):
            source.write(graph, args.out / f"{name}_{stage}.recipe")
            del graph
            gc.collect()
        del model


if __name__ == "__main__":
    main()
