# Kokoro notice

hReader supports one Kokoro package:

- v1.0 archive SHA-256: `554078e536e7f426be00f3bda601307dbc26b3baa3607af962abe61fe167c25c`
- Model terms: Apache-2.0, as declared by the exact archive and model card

`LICENSE` is the Apache-2.0 text included by the model archive. The archive
also contains helper data which retains its own attribution:

- eSpeak NG pronunciation data: GPL-3.0-or-later. hReader does not use it and
  deletes it after unpacking the archive.
- cppjieba-derived dictionary data: MIT attribution; see
  `../helpers/cppjieba/`.
- Lexicons, FSTs and voice tables retain the provenance of the exact archive.

Sources:

- [Kokoro 82M](https://huggingface.co/hexgrad/Kokoro-82M)
- [unmodified copy downloaded by hReader](https://github.com/Hiosdra/hReader/releases/tag/tts-models-v1)
- [sherpa-onnx TTS model release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models)
