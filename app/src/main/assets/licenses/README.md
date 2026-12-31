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

## LiteRT 2.5.0

LiteRT-LM 0.21.0 loads its native runtime from `litert-api`, `litert-gpu` and
`litert-ynnpack` in `com.google.ai.edge.litert`, version 2.5.0.
`litert-runtime/LICENSE` and `litert-runtime/THIRD_PARTY_NOTICE.txt` are copied
verbatim from those AARs, which carry identical copies of both files. The
notice SHA-256 is
`388f3d211ac43d7dc4b61f0b95b372d59764a213d6ff04ff90825b5fe766a271`.

## Google AI Edge RAG 0.3.0

`localagents-rag/LICENSE` is the Apache-2.0 license of
`com.google.ai.edge.localagents:localagents-rag:0.3.0`, which runs EmbeddingGemma on the device.
Only its `libgemma_embedding_model_jni.so` is packaged; the AAR ships no license or third-party
notice of its own. `localagents-rag/THIRD_PARTY_NOTICE.txt` lists the code found in that library.

## protobuf-javalite 4.37.1

`protobuf/LICENSE` is the upstream BSD-3-Clause license of `com.google.protobuf:protobuf-javalite`,
which serializes requests for the Google AI Edge RAG embedding model.

## sherpa-onnx 1.13.8

`sherpa-onnx/LICENSE` is the upstream Apache-2.0 license for the local AAR.
`tools/build_sherpa_onnx.sh` builds its JNI library from the unmodified upstream
tag, because the published one needs another ONNX Runtime version.
The AAR SHA-256 is
`6929d1fe06fcfb9f26a278a3374965add29f75b9b7cd2c90c7bcde141332a857`.

The JNI library contains eSpeak NG, licensed under GPL-3.0-or-later, and other third-party code.
`sherpa-onnx/THIRD_PARTY_NOTICE.txt` lists it with versions, licenses and the eSpeak NG source.

The APK uses the Sherpa Java classes and JNI library with the shared
ONNX Runtime Android 1.32.0. The MIT license and upstream notices are in
`sherpa-onnx/onnxruntime/`.

## Qualcomm acceleration

The MIT license and third-party notices for ONNX Runtime QNN 2.9.0 are in
`onnxruntime-qnn/`. The Qualcomm AI Stack License and third-party notices for
QNN Runtime 2.53.0 are in `qnn-runtime/`. The license text was extracted from
the runtime AAR's `LICENSE.pdf`.

## Libraries under the MIT License

- `sentry/LICENSE`: Sentry for Android 8.69.1
- `sentry/LICENSE-native`: Sentry Native 0.17.8
- `epitaph/LICENSE`: Epitaph 0.2.0, used by Sentry
- `jsoup/LICENSE`: jsoup 1.24.1

## Libraries under the Apache License 2.0

The full license text is in `localagents-rag/LICENSE`.

- AndroidX and Jetpack Compose: The Android Open Source Project
- Compose Multiplatform, Kotlin, kotlinx libraries and JetBrains annotations: JetBrains and contributors
- OkHttp, Okio, Retrofit and Moshi: Square, Inc.
- Coil: Coil Contributors
- Koin: InsertKoinIO and contributors
- Stately: Touchlab
- Accompanist, Guava, Gson, Error Prone annotations and J2ObjC annotations: Google LLC
- Apache Commons Compress, Codec, IO and Lang: The Apache Software Foundation
- JSpecify annotations: The JSpecify Authors

DataStore also contains Protocol Buffers under the BSD 3-Clause License in
`protobuf/LICENSE`.
