# Credits and attribution

**NestPilot is based on Nestbox by BrainCluster and contributors.**

- Upstream project: [BrainCluster/nestbox](https://github.com/BrainCluster/nestbox)
- Base used for this repository: **Nestbox 0.7.1** (upstream tag `v0.7.1`),
  upstream commit `ecde4c09891976db539dd98f9cc45b49f4053cc0`
- Separate-project discussion and approval: [BrainCluster/nestbox#35](https://github.com/BrainCluster/nestbox/issues/35).
  The maintainer approved building this separate project on Nestbox and asked for the
  credit line above.
- Nestbox is licensed under **GPL-3.0-or-later**. NestPilot is a separate
  project and is also released under **GPL-3.0-or-later**. The GPL v3
  licence text is in [LICENSE](LICENSE).
- Original copyright notices, licence headers and attribution in the
  inherited source files are kept. The upstream README is preserved as
  [README.nestbox.md](README.nestbox.md).
- Nestbox's virtual-phone runtime, ROMs, guest display/network apps and the
  inherited manager UI are the work of BrainCluster and the Nestbox
  contributors. NestPilot added the assistant UI, onboarding, model settings
  and the NestPilot-specific integration described in
  [docs/CHANGES-FROM-NESTBOX.md](docs/CHANGES-FROM-NESTBOX.md).
- New NestPilot source files carry
  `SPDX-License-Identifier: GPL-3.0-or-later` and are copyright
  `tuke-code and NestPilot contributors`.

## Third-party components added by NestPilot

- **LiteRT-LM** — Google, licensed under **Apache-2.0**.
  [Project](https://github.com/google-ai-edge/LiteRT-LM) ·
  [licence text](licenses/Apache-2.0.txt). NestPilot uses the unmodified
  Android runtime artifact `com.google.ai.edge.litertlm:litertlm-android:0.21.0`
  from Google Maven for the local-model trial screen, together with its
  transitive LiteRT dependencies.
- **ML Kit Text Recognition v2 (Chinese bundled model)** — Google; proprietary,
  subject to the [ML Kit Terms of Service](https://developers.google.com/ml-kit/terms)
  and [Google APIs Terms of Service](https://developers.google.com/terms).
  NestPilot bundles `com.google.mlkit:text-recognition-chinese:16.0.1` and its
  transitive ML Kit / Google Play Services Tasks libraries as an on-device OCR
  fallback. Screenshots are passed to the bundled recognizer on the host phone
  and are not sent by NestPilot to a cloud OCR service.
- **Local model weights** are downloaded by the user at runtime, never
  bundled in this repository or the APK. The first catalogue pins these public
  Hugging Face LiteRT-LM repositories:
  [Gemma 4 E2B](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm)
  and [Gemma 4 E4B](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm)
  (Apache-2.0),
  [Qwen2.5 1.5B Instruct](https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct)
  (Apache-2.0), and
  [DeepSeek-R1 Distill Qwen 1.5B](https://huggingface.co/litert-community/DeepSeek-R1-Distill-Qwen-1.5B)
  (MIT). Exact files, revisions, sizes and SHA-256 digests are recorded in
  [docs/LOCAL-MODELS.md](docs/LOCAL-MODELS.md).
- **Device identity reference values** — a few factory property values (model,
  brand, build fingerprint and related fields) were adapted from public
  `getprop` dumps in
  [getActivity/AndroidSystemPropertyCollect](https://github.com/getActivity/AndroidSystemPropertyCollect)
  (Apache-2.0; licence text at [licenses/Apache-2.0.txt](licenses/Apache-2.0.txt)).
  No files, code or assets from that project are bundled. The values are
  used only as references inside `DeviceProfiles.kt` and were adjusted to
  satisfy the runtime's property validation.
- No code, UI assets or model files from other third-party Android assistant
  apps are included in NestPilot. The local-model catalogue was assembled from
  public Hugging Face metadata and verified against the published files.
- Cloud service names, model names and APIs referenced by the provider presets
  (DeepSeek, Qwen, Kimi, GLM, Doubao, SiliconFlow, OpenAI, Anthropic, Gemini,
  OpenRouter and xAI) remain the property of their respective owners. NestPilot
  implements its own HTTP clients against their public API protocols; it does
  not bundle their SDKs or copy code from another Android app.

The project names, logos and third-party components mentioned in the
upstream README remain the property of their respective authors.
