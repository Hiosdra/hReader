import gzip
import mmap
import struct
from hashlib import sha256
from pathlib import Path

import numpy as np
import onnx
from onnx import TensorProto


COPY, LITERAL, DEQUANTIZE, STRIDE, RECIPROCAL = range(1, 6)


def records(data, graph):
    cursor = 0
    for item in (*graph.node, *graph.initializer):
        body = item.SerializeToString()
        start = data.find(body, cursor)
        if start < 0:
            raise ValueError(f"Non-canonical protobuf for {item.name}")
        cursor = start + len(body)
        yield item, start, body


def tensor_location(tensor, start, body):
    offset = body.rfind(tensor.raw_data)
    if offset < 0:
        raise ValueError(tensor.name)
    return start + offset


class GraphSource:
    def __init__(self, path: Path, expected_hash: str):
        self.blocks = {}
        self.tensors = {}
        self.parameters = {}
        self.dequantized = {}
        with path.open("rb") as file, mmap.mmap(file.fileno(), 0, access=mmap.ACCESS_READ) as data:
            self.digest = sha256(data).digest()
            if self.digest.hex() != expected_hash:
                raise ValueError(f"Unrecognized model {path}")
            graph = onnx.load(path).graph
            for item, start, body in records(data, graph):
                self.blocks[sha256(body).digest()] = start
                if isinstance(item, TensorProto) and item.raw_data:
                    self.index_tensor(item, tensor_location(item, start, body))
            for node in graph.node:
                if node.op_type == "DequantizeLinear" and all(x in self.parameters for x in node.input):
                    self.dequantized[node.output[0]] = [self.parameters[x] for x in node.input]

    def index_tensor(self, tensor, offset):
        data = tensor.raw_data
        self.parameters[tensor.name] = (offset, len(data), tensor.data_type)
        self.tensors[sha256(data).digest()] = (COPY, offset)
        if tensor.data_type != TensorProto.FLOAT or len(data) > 65536:
            return
        array = np.frombuffer(data, dtype="<f4")
        if tuple(tensor.dims) == (1090, 1, 3):
            for i in range(3):
                key = sha256(array[i::3].tobytes()).digest()
                self.tensors[key] = (STRIDE, offset + 4 * i, 12)
        if array.size > 1 and np.all(array != 0):
            self.tensors[sha256(1 / array).digest()] = (RECIPROCAL, offset)

    def convert(self, tensor):
        encoded = self.tensors.get(sha256(tensor.raw_data).digest())
        if encoded:
            return encoded
        if tensor.name in self.dequantized:
            weight, scale, zero = self.dequantized[tensor.name]
            channels = zero[1]
            assert weight[2] == zero[2] == TensorProto.INT8 and scale[2] == TensorProto.FLOAT
            assert scale[1] == channels * 4 and len(tensor.raw_data) == weight[1] * 4
            assert weight[1] % channels == 0 and weight[1] // channels <= 16384
            return DEQUANTIZE, weight[0], scale[0], zero[0], channels
        if len(tensor.raw_data) > 64:
            values = np.frombuffer(tensor.raw_data, dtype="<i8")
            assert np.array_equal(values, np.arange(191, -1, -1)), tensor.name
        return None

    def write(self, graph, destination):
        onnx.checker.check_model(graph)
        data = graph.SerializeToString()
        program = bytearray(struct.pack(">I32sI32s", 0x48525001, self.digest, len(data), sha256(data).digest()))
        position = 0

        def literal(end):
            nonlocal position
            if end > position:
                program.extend(struct.pack(">BI", LITERAL, end - position))
                program.extend(data[position:end])
                position = end

        for item, start, body in records(data, graph.graph):
            original = self.blocks.get(sha256(body).digest())
            if original is not None:
                literal(start)
                program.extend(struct.pack(">BII", COPY, len(body), original))
                position += len(body)
            elif isinstance(item, TensorProto) and item.raw_data:
                operation = self.convert(item)
                if operation:
                    literal(tensor_location(item, start, body))
                    length = len(item.raw_data)
                    program.extend(struct.pack(">B" + "I" * len(operation), operation[0], length, *operation[1:]))
                    position += length
        literal(len(data))
        if len(program) > 1024 * 1024:
            raise ValueError(f"Unexpected data in recipe {destination}")
        destination.parent.mkdir(exist_ok=True, parents=True)
        destination.write_bytes(gzip.compress(program, mtime=0))
        print(destination.name, len(data), destination.stat().st_size, sha256(data).hexdigest(), flush=True)
