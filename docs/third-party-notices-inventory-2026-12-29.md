# hReader production third-party notices inventory

Inventory ID: `hreader-notices-2026-12-31.2`\
Snapshot date: `2026-12-31`  
Source tree anchor: `100980836246c9ac2869477864e70dda78a7154c` plus the
changes committed with this file. Earlier inventories are in the Git history.

This is the versioned inventory for the production Android runtime. It is a
release input, not a claim that every model is cleared for redistribution. A
new release must create a new inventory ID when a dependency, native binary,
model URL, revision, archive or license changes.

## Scope and evidence

Included:

- `:app:releaseRuntimeClasspath` resolved on `2026-12-31`;
- the local `sherpa-onnx` AAR and the ONNX Runtime and Qualcomm AARs resolved by `speechLibraries`
- the LiteRT-LM and LiteRT Android AARs and their embedded third-party notices;
- model and helper-data downloads referenced by
  `TtsModelPackageCatalog.kt` and the Gemma model source;
- test-only and build-only dependencies are excluded from this runtime
  inventory.

The Gradle evidence command was:

```text
./gradlew :app:writeReleaseRuntimeDependencyReport --console=plain --quiet
```

The sorted resolved graph is recorded in
[`release-runtime-dependencies.lock`](release-runtime-dependencies.lock) and
checked by CI. Release CI checks the native speech libraries and compares the
files under `app/src/main/assets/licenses/` and `app/src/main/assets/npu/`
byte-for-byte with the built App Bundle. The snapshot records the resolved
versions and hashes the local AAR, model catalogs, graph recipes, licenses
and notices so changes to those inputs fail CI until reviewed.

The dependency report contains requested and selected versions. The tables
below record the selected production roots; transitive components are grouped
by their resolved family where they share the same upstream notice.

## Project code

| Component | Version or scope | License | Notice action |
| --- | --- | --- | --- |
| hReader source code | This repository | GNU AGPL-3.0-only | Keep the full text in [`LICENSE`](../LICENSE) and identify the project code separately from third-party material |

The AGPL applies to hReader-owned code only. It does not relicense libraries,
native runtimes, model weights, voices, datasets or helper data.

## Resolved production libraries

| Family and selected roots | License | Copyright/source | Notice action |
| --- | --- | --- | --- |
| AndroidX and Jetpack: `androidx.activity:activity-compose:1.13.1`, `androidx.browser:browser:1.10.0`, `androidx.core:core-ktx:1.20.0`, `androidx.datastore:datastore-preferences:1.3.0`, `androidx.lifecycle:lifecycle-runtime-ktx:2.11.1`, `androidx.lifecycle:lifecycle-runtime-compose:2.11.1`, `androidx.lifecycle:lifecycle-process:2.11.1`, `androidx.navigation:navigation-compose:2.10.2`, `androidx.work:work-runtime-ktx:2.12.0`, `androidx.paging:paging-runtime-ktx:3.5.3`, `androidx.paging:paging-compose:3.5.3`, `androidx.room:room-paging:2.8.5`, `androidx.room:room-ktx:2.8.5`, `androidx.room:room-runtime:2.8.5`, `androidx.profileinstaller:profileinstaller:1.4.1` | Apache-2.0 | Android Open Source Project / Google | Include the Apache-2.0 notice and AOSP attribution in the shipped open-source notice |
| Compose: BOM `androidx.compose:compose-bom:2026.12.00`; resolved `foundation:1.13.1`, `material3:1.5.0`, `material-icons-core:1.7.8`, `ui:1.13.1`, `ui-graphics:1.13.1`, `ui-tooling-preview:1.13.1` | Apache-2.0 | Android Open Source Project / Google | Include the Compose/AOSP attribution; the BOM itself is not a runtime class library |
| Kotlin: `org.jetbrains.kotlin:kotlin-stdlib:2.5.0`; resolved `kotlin-reflect:2.4.0` | Apache-2.0 | JetBrains and Kotlin contributors | Include the Kotlin notice |
| Kotlin coroutines: `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0`, `kotlinx-coroutines-core-jvm:1.11.0` | Apache-2.0 | Kotlin Foundation and contributors | Include the coroutines notice |
| OkHttp: `com.squareup.okhttp3:okhttp:5.5.1`, `logging-interceptor:5.5.1`; Okio `com.squareup.okio:okio:3.18.2` | Apache-2.0 | Square, Inc. and contributors | Include the Square/OkHttp/Okio notices |
| Retrofit: `com.squareup.retrofit2:retrofit:3.0.0`, `converter-moshi:3.0.0`; Moshi `com.squareup.moshi:moshi-kotlin:1.15.2`, `moshi:1.15.2` | Apache-2.0 | Square, Inc. and contributors | Include the Retrofit/Moshi notices |
| Koin: BOM `io.insert-koin:koin-bom:4.2.2`; `koin-android`, `koin-androidx-compose-navigation`, `koin-androidx-workmanager` resolved at `4.2.2` | Apache-2.0 | InsertKoinIO and contributors | Include the Koin notice |
| Coil: `io.coil-kt.coil3:coil-compose:3.7.0`, `coil-network-okhttp:3.7.0` and resolved Coil Android/core modules | Apache-2.0 | Coil contributors | Include the Coil notice |
| Jsoup: `org.jsoup:jsoup:1.24.1` | MIT | Jonathan Hedley and contributors | Shipped at `assets/licenses/jsoup/LICENSE` |
| Apache Commons: `org.apache.commons:commons-compress:1.28.0`; resolved `commons-codec:1.19.0`, `commons-io:2.20.0`, `commons-lang3:3.18.0` | Apache-2.0 | Apache Software Foundation | Include the Apache Commons notices |
| Sentry JVM/Android: `io.sentry:sentry-android-core:8.69.1`, `sentry-android-ndk:8.69.1`; resolved `sentry:8.69.1`, `sentry-native-ndk:0.17.8` | MIT | Sentry and contributors | Shipped at `assets/licenses/sentry/` |
| Google AI Edge RAG: `com.google.ai.edge.localagents:localagents-rag:0.3.0`; resolved `com.google.guava:guava:33.5.0-android`, `failureaccess:1.0.3`, `com.google.j2objc:j2objc-annotations:3.1`; `org.json` and `tasks-genai` excluded | Apache-2.0 | Google AI Edge authors | `assets/licenses/localagents-rag/LICENSE`; only `libgemma_embedding_model_jni.so` is packaged. Its embedded components were read from source paths and symbols in the library and are listed in `assets/licenses/localagents-rag/THIRD_PARTY_NOTICE.txt` |
| LiteRT-LM: `com.google.ai.edge.litertlm:litertlm-android:0.21.0`; resolved `com.google.code.gson:gson:2.14.0` and Kotlin/coroutines dependencies | Apache-2.0 for LiteRT-LM and Gson | Google AI Edge / ODML authors; Gson contributors | Preserve the exact AAR `LICENSE` and `THIRD_PARTY_NOTICE.txt`; see native section |
| LiteRT: `com.google.ai.edge.litert:litert-api:2.5.0`, `litert-gpu:2.5.0`, `litert-ynnpack:2.5.0` | Apache-2.0 | Google AI Edge / ODML authors | Shipped at `assets/licenses/litert-runtime/`; see native section |
| Protocol Buffers: `com.google.protobuf:protobuf-javalite:4.37.1`, `androidx.datastore:datastore-preferences-external-protobuf:1.3.0` | BSD-3-Clause | Google LLC | Shipped at `assets/licenses/protobuf/LICENSE` |
| Epitaph: `com.abovevacant:epitaph:0.2.0` | MIT | Above Vacant | Shipped at `assets/licenses/epitaph/LICENSE` |

Transitive libraries such as Accompanist `0.37.3`, Touchlab Stately `2.1.0`,
Compose Multiplatform `1.13.0`, Kotlin serialization `1.7.3`, JSpecify `1.0.0`,
Error Prone annotations `2.48.0` and JetBrains annotations `23.0.0` are under
Apache-2.0 and are named in `assets/licenses/README.md`. The license of every
resolved component was read from its published POM or parent POM for this snapshot.

Upstream license references:

- [AndroidX source license](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE)
- [Kotlin license](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt)
- [Kotlin coroutines license](https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt)
- [OkHttp license](https://github.com/square/okhttp/blob/master/LICENSE.txt)
- [Retrofit license](https://github.com/square/retrofit/blob/master/LICENSE)
- [Moshi license](https://github.com/square/moshi/blob/master/LICENSE)
- [Koin license](https://github.com/InsertKoinIO/koin/blob/main/LICENSE)
- [Coil license](https://github.com/coil-kt/coil/blob/main/LICENSE.txt)
- [Jsoup license](https://jsoup.org/license)
- [Apache Commons Compress license](https://github.com/apache/commons-compress/blob/master/LICENSE.txt)
- [Sentry JVM license](https://raw.githubusercontent.com/getsentry/sentry-java/main/LICENSE)
- [Sentry native license](https://raw.githubusercontent.com/getsentry/sentry-native/master/LICENSE)
- [LiteRT-LM repository](https://github.com/google-ai-edge/LiteRT-LM)

## Native runtimes

### Speech synthesis libraries

| Artifact | Evidence | License and action |
| --- | --- | --- |
| `app/libs/sherpa-onnx-2.0.4-arm64.aar` | 3,063,409 bytes; SHA-256 `b808db3dd3cc373f11732c8f4b1eed32a62410c2150fe6a770985c9eb2f1d026` | sherpa-onnx source is Apache-2.0. The AAR itself contains no `LICENSE`, `NOTICE` or `COPYING` file; hReader now ships the upstream license at `assets/licenses/sherpa-onnx/LICENSE` |
| `libsherpa-onnx-jni.so` | Same AAR and hash. Built by `tools/build_sherpa_onnx.sh` from upstream commit `4d40f91e0ddedf4bc7937aee5a2ca5862785a745` with NDK 29.0.14206865; the Java classes come from the published AAR | Apache-2.0 sherpa-onnx code with other libraries compiled in. All are listed in `assets/licenses/sherpa-onnx/THIRD_PARTY_NOTICE.txt`. The app uses the JNI entry point and Java classes. |
| ONNX Runtime Android 1.32.0 | `com.microsoft.onnxruntime:onnxruntime-android` | MIT. Sherpa JNI and the QNN provider share one copy from Microsoft's full Android AAR. The license and notices are in `licenses/sherpa-onnx/onnxruntime/`. |
| ONNX Runtime QNN 2.9.0 | `com.qualcomm.qti:onnxruntime-android-qnn` | MIT. Provider license and notices in `licenses/onnxruntime-qnn/`. |
| QNN Runtime 2.53.0 | `com.qualcomm.qti:qnn-runtime` | Proprietary AI Stack License. The V68, V69, V73, V75, V79, V81 and V85 stub and skeleton pairs, HTP backend, preparation and system libraries retain their own terms. See `licenses/qnn-runtime/`. |

The build verifies all four AAR hashes before selecting the arm64 libraries.
The runtime notices refer to the packaged versions.
See [sherpa-onnx v2.0.4](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v2.0.4)
and [ONNX Runtime QNN v2.9.0](https://github.com/onnxruntime/onnxruntime-qnn/tree/v2.9.0).

### LiteRT-LM Android AAR

| Artifact | Evidence | License and action |
| --- | --- | --- |
| `litertlm-android:0.21.0` | AAR size 9,777,517 bytes; SHA-256 `d1a875b6087d9eacbc9bc08a8e516f3a4165184ab65b0a31cb4dfc22f086650b` | The AAR contains Apache-2.0 `LICENSE` (SHA-256 `ec40a2da15ab0e8b44a9f787ab210203d3cad32572f5f99744a88eb90ff9ba4e`) |
| `THIRD_PARTY_NOTICE.txt` inside the same AAR | 38,757 lines, 2,071,813 bytes; SHA-256 `4f80053d5cf256a9bd1093372f2a61fbbae1ac5a496ca800c916848a893b83f4` | Exact notice copied to `assets/licenses/litert/THIRD_PARTY_NOTICE.txt` |
| `litert-api:2.5.0` | 632,117 bytes; SHA-256 `ffcd81fae1229d5d5f71be3922b645bd4d38d3489bef32a009eae6e5338208a0` | See the shared notice below |
| `litert-gpu:2.5.0` | 6,236,364 bytes; SHA-256 `9556fb717c5b250be58ec49ddfc7f8e50b987ebc085ccaa11ee0a05b57a77cd6` | See the shared notice below |
| `litert-ynnpack:2.5.0` | 12,255,923 bytes; SHA-256 `65caeba494f78e7e7181a708eb670a4cd8ac7366b4e136e5f0ffbe1f0ce9aff4` | See the shared notice below |
| `LICENSE` and `THIRD_PARTY_NOTICE.txt`, identical in the three LiteRT AARs | SHA-256 `71c6915d04265772a0339bed47276942c678b45cc01534210ebe6984fd1aec65` and `388f3d211ac43d7dc4b61f0b95b372d59764a213d6ff04ff90825b5fe766a271` | Exact copies at `assets/licenses/litert-runtime/` |

The AAR's embedded third-party file contains AndroidX and other Apache-2.0
attributions. Its SHA is recorded here so a future cache refresh cannot silently
change the notice set.

## Downloaded models and helper data

The hashes and sizes below are the pins currently present in
`TtsModelPackageCatalog.kt`. Model licenses do not become hReader-owned just
because hReader downloads or converts the files.

| Artifact | Exact pin | Verified finding | Release status |
| --- | --- | --- | --- |
| Gemma 4 E2B LiteRT-LM | `https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/6b78abd019e61a1ca4cbe3b212d2c9ce8ff38a94/gemma-4-E2B-it.litertlm`; SHA-256 `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c` | The official Gemma 4 model card and Gemma 4 Apache page identify this family as Apache-2.0. The selected model revision is pinned in the app source; attribution is bundled in `assets/licenses/models/gemma-4/`. | Yellow pending final APK/AAB asset and UI scan |
| EmbeddingGemma 300M LiteRT (downloaded by the app from the `embedding-model-v1` release) | `https://huggingface.co/litert-community/embeddinggemma-300m/resolve/459f1d37fec9635eb1730ebdbc219bfc3226c8e7/`: `embeddinggemma-300M_seq256_mixed-precision.tflite` SHA-256 `37115ef7bff76cd37dd86abe503ff511b1032bf85fc624a85c49c84899e92bc5` (179,131,736 bytes); `sentencepiece.model` SHA-256 `d6daa52d93d7aad10e8388bd526c4e501d914b47177398d1d9621f1fe48438c7` (4,683,319 bytes) | Gemma Terms of Use, not Apache-2.0. The source repository is gated, so the pinned files are redistributed unmodified in the `embedding-model-v1` release of this repository. The required notice, a copy of the terms and the Section 3.2 use restrictions accompany that release and are bundled under `assets/licenses/models/embeddinggemma/`. | Yellow: the release makes the Section 3.2 use restrictions a condition of use; pending final APK/AAB asset and UI scan |
| Supertonic 3 int8 | `supertonic-3-int8-2026-05-11.tar.bz2`; SHA-256 `2b9f11979b0b0f85a2653e63ea567bc819994822e0ff3b7b5ee1b06068fc5c78`; 128,784,503 bytes; HF LICENSE SHA-256 `0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f` at revision `724fb5abbf5502583fb520898d45929e62f02c0b` | OpenRAIL-M terms are downloaded with the model and the complete pinned license is bundled under `assets/licenses/models/supertonic-3/`. | Yellow pending final APK/AAB asset and UI scan |
| Coqui Polish VITS `mai_female` | HF revision `19e9a1a8e697491e5b9849f8f904584792d60fb8`; `model.onnx` SHA-256 `74bd98e84c42961d58b3523ec2a9a98549480b23c3d9e8e1dd52e2f03eb00575` (71,024,119 bytes); `tokens.txt` SHA-256 `4b4ba3385bf661b87735835de24365e25623d250be0621bc184dff050df4c2fb` (1,410 bytes) | Coqui metadata identifies the model as BSD-3-Clause. The metadata provenance and full BSD-3-Clause text are bundled under `assets/licenses/models/coqui-pl-mai-female/`. | Yellow pending final APK/AAB asset and UI scan |
| Kokoro v1.0 multilingual | `kokoro-multi-lang-v1_0-2026-12-26.tar.bz2` from the `tts-models-v1` release of this repository; SHA-256 `554078e536e7f426be00f3bda601307dbc26b3baa3607af962abe61fe167c25c`; 349,894,751 bytes | Archive contains the same Apache-2.0 `LICENSE` (SHA-256 `cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30`) and a README that attributes the voices to the official Kokoro-82M source. Model and helper-data notices are bundled under `assets/licenses/models/kokoro/` and `assets/licenses/models/helpers/`. It is an unmodified copy of the file sherpa-onnx published on 2026-12-26, which differs from the previous one only in `lexicon-zh.txt`. | Yellow pending final APK/AAB asset and UI scan |
| English pronunciation model for Kokoro | `https://huggingface.co/PeterReid/graphemes_to_phonemes_en_us/resolve/a5631b285d18d59483c32c0c3379cb9fac924f4b/model.safetensors`; SHA-256 `dc4a02e62d4fcb4bb4097ecf00db89b8e1a12a549a52ab6adfbba220b80a55c5`; 3,011,692 bytes | The model card declares Apache-2.0. It was trained on the Misaki dictionaries, also Apache-2.0. The license and attribution are bundled under `assets/licenses/models/english-pronunciation/`. | Yellow pending final APK/AAB asset and UI scan |
| Multilingual pronunciation model for Kokoro | `https://huggingface.co/charsiu/g2p_multilingual_byT5_tiny_8_layers_100/resolve/dce2650e2dbb40518fbc6da92f3c0a78bc5e3ab5/pytorch_model.bin`; SHA-256 `f99c71101b772bdb4d5e93c4033f0b7c878bbbdb9b95c41f97aa42140963b389`; 29,149,085 bytes | The CharsiuG2P repository that publishes the model is MIT; the model page states no license. The license and attribution are bundled under `assets/licenses/models/multilingual-pronunciation/`. | Yellow pending final APK/AAB asset and UI scan |
| Japanese readings for Kokoro | `https://raw.githubusercontent.com/open-dict-data/ipa-dict/972cd67dd5f96bc5660e28070cde26e3928abcd7/data/ja.txt`; SHA-256 `66fc9b2187be77627d155269288df0ed45ca8c8fbf465341f8a70b4f758c82b6`; 6,795,765 bytes | ipa-dict is MIT and names EDICT, CC BY-SA 3.0, as the source of its Japanese data. The file is downloaded unmodified. Both licenses and the attribution are bundled under `assets/licenses/models/japanese-readings/`. | Yellow pending final APK/AAB asset and UI scan |

Helper-data rules:

- `espeak-ng-data` in the Kokoro archive is not used and is deleted after
  unpacking. eSpeak NG identifies itself as GPL-3.0-or-later; the
  `tts-models-v1` release that hosts the archive keeps its license text.
- `dict` in the Kokoro archives comes from cppjieba-related data. CppJieba is
  MIT; retain that attribution separately from the sherpa and Kokoro notices.
- `tokens.txt`, lexicons, FSTs and voice tables are not automatically covered
  by the acoustic-model license. Keep their provenance with the exact archive.

## Release gate represented by this inventory

The inventory work closes the missing versioned record and bundles the current
model/helper notices, but it does not make the release legally complete. Before
a public/commercial release:

1. let CI confirm that every notice is in the release APK and App Bundle; a unit
   test confirms that the legal screen lists each of them;
2. let CI compare the resolved release dependency graph and the hashes of
   model/native/license inputs against the reviewed snapshot; and
3. inspect any CI snapshot mismatch, review the corresponding license or
   provenance changes, then update the inventory and snapshot together.

To refresh the snapshot after that review, run
`./gradlew :app:writeReleaseRuntimeDependencyReport`, then
`python3 tools/verify_release_notices.py --update`. Do not update it merely to
silence a CI failure.

## Primary evidence

- [sherpa-onnx source and Apache-2.0 license](https://github.com/k2-fsa/sherpa-onnx)
- [Gemma 4 model card](https://ai.google.dev/gemma/docs/core/model_card_4)
- [Gemma 4 Apache-2.0 terms](https://ai.google.dev/gemma/apache_2)
- [Kokoro v1.0 model card](https://huggingface.co/hexgrad/Kokoro-82M)
- [English pronunciation model card](https://huggingface.co/PeterReid/graphemes_to_phonemes_en_us)
- [Misaki](https://github.com/hexgrad/misaki)
- [CharsiuG2P](https://github.com/lingjzhu/CharsiuG2P)
- [ipa-dict credits](https://github.com/open-dict-data/ipa-dict#credits)
- [EDICT](https://www.edrdg.org/jmdict/edict.html)
- [LJ Speech public-domain statement](https://keithito.com/LJ-Speech-Dataset/)
- [eSpeak NG GPL-3.0-or-later statement](https://github.com/espeak-ng/espeak-ng)
- [CppJieba MIT license](https://github.com/yanyiwu/cppjieba/blob/master/LICENSE)
- [ONNX Runtime 1.32.0 MIT license](https://raw.githubusercontent.com/microsoft/onnxruntime/v1.32.0/LICENSE)
- [ONNX Runtime 1.32.0 third-party notices](https://raw.githubusercontent.com/microsoft/onnxruntime/v1.32.0/ThirdPartyNotices.txt)
