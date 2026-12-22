# hReader bundled third-party licenses

These files are bundled with hReader because the release includes the
corresponding binary or downloaded runtime.

The active model and helper-data notices are under `models/`. The in-app legal
screen lists those documents together with the native/runtime notices below.

## LiteRT-LM 0.21.0

`litert/LICENSE` and `litert/THIRD_PARTY_NOTICE.txt` are copied verbatim from
the resolved `com.google.ai.edge.litertlm:litertlm-android:0.21.0` AAR.

The AAR SHA-256 is
`d1a875b6087d9eacbc9bc08a8e516f3a4165184ab65b0a31cb4dfc22f086650b`.
The embedded notice SHA-256 is
`4f80053d5cf256a9bd1093372f2a61fbbae1ac5a496ca800c916848a893b83f4`.

## Google AI Edge RAG 0.3.0

`localagents-rag/LICENSE` is the Apache-2.0 license of
`com.google.ai.edge.localagents:localagents-rag:0.3.0`, which runs EmbeddingGemma on the device.
Only its `libgemma_embedding_model_jni.so` is packaged; the AAR ships no license or third-party
notice of its own.

## protobuf-javalite 4.37.1

`protobuf/LICENSE` is the upstream BSD-3-Clause license of `com.google.protobuf:protobuf-javalite`,
which serializes requests for the Google AI Edge RAG embedding model.

## sherpa-onnx 1.13.4

`sherpa-onnx/LICENSE` is the upstream Apache-2.0 license for the local AAR.
The AAR SHA-256 is
`eaf71494b5246b5338091683868cfeed00b3a6325a893380f9c72f01224e6748`.

The AAR contains ONNX Runtime in `libonnxruntime.so`. The binary exports
`VERS_1.27.0`, matching the ONNX Runtime version recorded by the sherpa-onnx
v1.13.4 release. The corresponding MIT license and complete upstream
third-party notice are in `sherpa-onnx/onnxruntime/`.
