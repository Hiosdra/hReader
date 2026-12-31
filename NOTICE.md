# hReader third-party notices

Inventory ID: [`hreader-notices-2026-12-31.1`](docs/third-party-notices-inventory-2026-12-29.md)\
Snapshot date: `2026-12-31`

The hReader project code is licensed under GNU AGPL-3.0-only; the full text is
in [`LICENSE`](LICENSE). Third-party libraries, native runtimes, models,
voices, datasets and helper data retain their own terms and are not relicensed
by this file.

The complete versioned production inventory is in
[`docs/third-party-notices-inventory-2026-12-29.md`](docs/third-party-notices-inventory-2026-12-29.md).
It records selected Gradle runtime roots, exact local/native artifact hashes,
downloaded model pins and embedded archive licenses.

## Shipped in the app

License texts and notices are under `app/src/main/assets/licenses/` and can be
opened from the legal screen.

- The speech engines share ONNX Runtime 1.32.0. The ONNX Runtime QNN provider
  2.9.0 and Qualcomm QNN Runtime 2.53.0 support Snapdragon acceleration.
- The exact `THIRD_PARTY_NOTICE.txt` of LiteRT-LM is in `litert/`, and that of
  its LiteRT runtime in `litert-runtime/`.
- Notices of the supported models and their helper data are in `models/`.
- The Sherpa library contains other third-party code, listed in
  `sherpa-onnx/THIRD_PARTY_NOTICE.txt`.
- `localagents-rag` ships no notice for its native library. The third-party code found in it is
  listed in `localagents-rag/THIRD_PARTY_NOTICE.txt`.

## Downloaded by the app

- Kokoro v1.0 comes from the `tts-models-v1` release of this repository as an unmodified copy of
  the archive, because the upstream file is replaced in place. The release carries the Kokoro,
  eSpeak NG and cppjieba license texts. The app deletes the unused eSpeak NG data after unpacking.
- A 3 MB model that pronounces English words missing from the Kokoro lexicon comes from a pinned
  Hugging Face revision under Apache-2.0. Its notice is in `models/english-pronunciation/`.
- A 29 MB model that pronounces French, Italian, Portuguese and Hindi for Kokoro comes from a
  pinned Hugging Face revision of CharsiuG2P under MIT. Its notice is in
  `models/multilingual-pronunciation/`.
- The 7 MB list of Japanese readings for Kokoro comes from a pinned revision of ipa-dict. Its data
  comes from EDICT under CC BY-SA 3.0. Its notice is in `models/japanese-readings/`.
- EmbeddingGemma 300M comes from the `embedding-model-v1` release of this repository, where it is
  redistributed unmodified under the Gemma Terms of Use, not Apache-2.0. The release carries the
  required notice, a copy of the terms and the Section 3.2 use restrictions as a condition of use;
  the same texts are shipped in `models/embeddinggemma/`.

The TTS-specific notice remains at
[`app/src/main/assets/tts/NOTICE`](app/src/main/assets/tts/NOTICE) and must stay
synchronized with the versioned inventory.
