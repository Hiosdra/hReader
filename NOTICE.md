# hReader third-party notices

Inventory ID: [`hreader-notices-2026-12-29.1`](docs/third-party-notices-inventory-2026-12-29.md)  
Snapshot date: `2026-12-29`

The hReader project code is licensed under GNU AGPL-3.0-only; the full text is
in [`LICENSE`](LICENSE). Third-party libraries, native runtimes, models,
voices, datasets and helper data retain their own terms and are not relicensed
by this file.

The complete versioned production inventory is in
[`docs/third-party-notices-inventory-2026-12-29.md`](docs/third-party-notices-inventory-2026-12-29.md).
It records selected Gradle runtime roots, exact local/native artifact hashes,
downloaded model pins, embedded archive licenses and remaining release gates.

## Current release blockers

- Matcha, Piper Lessac and Vocos are not supported or distributed by hReader.
- The local sherpa AAR embeds ONNX Runtime 1.27.0. Its MIT license and full
  third-party notice are shipped under `app/src/main/assets/licenses/`.
- The exact `THIRD_PARTY_NOTICE.txt` of LiteRT-LM is shipped under
  `app/src/main/assets/licenses/litert/`, and that of its LiteRT runtime under
  `app/src/main/assets/licenses/litert-runtime/`.
- The app downloads an unmodified copy of the Kokoro v1.0 archive from the `tts-models-v1`
  release of this repository, because the upstream file is replaced in place. The release
  carries the Kokoro, eSpeak NG and cppjieba license texts.
- EmbeddingGemma 300M is not in the APK. The app downloads it from the `embedding-model-v1` release
  of this repository, where it is redistributed unmodified under the Gemma Terms of Use, not
  Apache-2.0. The release carries the required notice, a copy of the terms and the Section 3.2 use
  restrictions as a condition of use; the same texts are shipped under
  `app/src/main/assets/licenses/models/embeddinggemma/`.
- `localagents-rag` 0.3.0 ships no third-party notice for the native libraries in its AAR; the
  packaged `libgemma_embedding_model_jni.so` still needs a notice review before release.
- Active-model and helper-data notices are shipped under
  `app/src/main/assets/licenses/models/` and are wired into the user-visible
  legal surface.
- The remaining release work is a final UI/APK/AAB artifact check.

The TTS-specific notice remains at
[`app/src/main/assets/tts/NOTICE`](app/src/main/assets/tts/NOTICE) and must stay
synchronized with the versioned inventory.
