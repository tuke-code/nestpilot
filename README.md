# NestPilot

> **Based on Nestbox by BrainCluster and contributors**
>
> An AI assistant app for controlling virtual phones running on the Nestbox runtime.

NestPilot is a **separate project** built on the [Nestbox](https://github.com/BrainCluster/nestbox) codebase. It is not a feature of Nestbox itself. The split and its licence/credit terms were discussed in [BrainCluster/nestbox#35](https://github.com/BrainCluster/nestbox/issues/35), where the Nestbox maintainer approved this separate project and asked for this credit line.

NestPilot is an early **UI preview** (`0.1.0-alpha.1`). The assistant UI, virtual-phone/ROM management and model settings are being built here; the inherited Nestbox runtime remains the engine that creates, boots and displays virtual phones.

## What is in this first preview

- **First-run onboarding** — a short, skippable carousel (what NestPilot does → prepare a virtual phone → pick a model), followed by a preparation checklist before entering chat.
- **Virtual phones** — a NestPilot screen wired to the real Nestbox runtime: list created virtual phones, create one from an installed ROM, start, stop, open its display, delete (when stopped), show which ones are running against the 3-slot limit, and show Nestbox job progress.
- **ROM management** — list installed ROMs, import a `.nbrom` file from the phone, download official Nestbox ROMs from the upstream release page, delete installed ROMs, and show import/download progress.
- **Chat home + task preview** — a single-column chat design. The target virtual phone can be picked in chat; sending a task starts a stopped virtual phone through Nestbox before showing the task preview. “Open myself” starts the phone if needed and opens the real Nestbox display.
- **Model settings** — local / cloud tabs:
  - Local model page with a **real downloadable catalogue** of public Hugging Face LiteRT-LM models (Gemma 4 E2B/E4B, Qwen2.5 1.5B, DeepSeek-R1 Distill Qwen 1.5B), pinned revisions, byte progress, pause/resume, Wi-Fi-only toggle, storage display, persistent files and SHA-256 verification. Installed models get a **试运行** button that sends one short text prompt through Google's official LiteRT-LM CPU runtime and shows the reply locally.
  - Cloud model page with multiple custom-named endpoints (e.g. “中转 A · 主力”, “中转 B · 备用”), masked keys, default selection and a local-only switch.
  - Add/edit cloud endpoint page: custom name, base URL, API key, and an **automatically fetched, searchable model dropdown**. Filling the base URL and key calls the OpenAI-compatible `GET {baseUrl}/models` directly; there is no NestPilot server in between.
- **Compatibility entry** — the original Nestbox manager is still inside the app under **Nestbox 兼容管理** in the drawer, so every existing Nestbox capability (settings, ROMs, etc.) stays reachable while the new UI is under construction.

## Not wired yet (important)

This is a UI-first alpha, so several things are deliberately still mock data or incomplete:

- **AI tasks are a preview.** The chat thread, progress card, mini virtual-phone window, pause/stop and mid-task instruction flow use seeded demo data. No model is called to operate the phone yet and no automatic UI actions are executed. The target-selection and start/stop/open parts are real.
- **Local models are downloadable and can be tried on-device, but are not yet the assistant executor.** Files are fetched from public Hugging Face/LiteRT-LM sources (with a mirror fallback), checked against pinned SHA-256 digests and kept in app-private storage. The official LiteRT-LM runtime is included and runs a single short text prompt on the CPU backend; image/audio input, tool calling, GPU/NPU backends and chat/task integration are not wired yet. Downloads run only while the NestPilot process is alive (no WorkManager/foreground download service), and each trial reloads the model. Details and licences are in [docs/LOCAL-MODELS.md](docs/LOCAL-MODELS.md).
- **Cloud endpoint key storage is in memory only.** Keys are not written to disk yet, so encrypted persistence still needs to be implemented before this is safe for daily use. Fetched model lists and the selected model are real network results, but tool-calling / vision capability probing is not implemented; “Save and test” currently re-checks the endpoint and that the selected model is in its model list.
- Anthropic and Gemini template rows are visible but not configurable yet; current cloud configuration targets OpenAI-compatible endpoints. The upstream ROM download and import flows for unsigned ROMs are not exposed in the new UI (official signed ROMs only).
- The legacy Nestbox manager is still present for compatibility and is reachable from the drawer. Its update check now points at this repository; it may show “no release” until NestPilot publishes its own releases.

See [docs/CHANGES-FROM-NESTBOX.md](docs/CHANGES-FROM-NESTBOX.md) for the exact list of modifications from upstream Nestbox.

## Build

Requirements are the same as Nestbox (see [README.nestbox.md](README.nestbox.md)): JDK 17, Android SDK 36, NDK 29, Rust with the Android targets, `cargo-ndk`, Python 3, and the Android Gradle toolchain. The full build first compiles the Nestbox native runtime (`libnb_run.so`, `libnb_loader.so`, the 32-bit translator, renderer libraries, etc.), packages them into `app/src/main/jniLibs/arm64-v8a`, and then builds the APK:

```powershell
python tools/nb.py build
# APK: app/build/outputs/apk/debug/app-debug.apk
```

A plain `./gradlew :app:assembleDebug` is only a quick UI build: without the native runtime programs packaged by `tools/nb.py build`, virtual phones cannot start. Both commands assume the Android SDK/NDK and Rust toolchain are installed; on this machine the SDK is under `%LOCALAPPDATA%\Android\Sdk`.

To run the unit tests for the cloud model-list client and the local-model catalogue:

```powershell
./gradlew :app:testDebugUnitTest --tests "org.nestbox.app.pilot.OpenAiModelListTest" --tests "org.nestbox.app.pilot.LocalModelCatalogTest"
```

The new application id is `org.nestpilot.app`, so a debug build can be installed alongside Nestbox (`org.nestbox.app`). Install the full APK on a connected test phone with:

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n org.nestpilot.app/org.nestbox.app.pilot.PilotActivity
```

A newly installed app starts with no virtual phones and no ROMs. Use **虚拟手机 → ROM 管理** to download an official ROM or import a `.nbrom` file, then create and start a virtual phone.

## Project status and contributing

This is an early alpha. The most useful next steps are wiring a real task executor to an existing cloud or local model, encrypted API-key persistence, connecting the downloaded local models to the assistant loop, multimodal/tool-calling support, and capability tests for tool calling and vision. Issues and pull requests are welcome.

The local-model integration uses the unmodified Apache-2.0
[LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) runtime
(`litertlm-android:0.21.0`) and public `litert-community` models. Sources,
pinned revisions, checksums and licences are recorded in
[docs/LOCAL-MODELS.md](docs/LOCAL-MODELS.md) and [CREDITS.md](CREDITS.md).

New NestPilot code is licensed under **GPL-3.0-or-later**. Nestbox code and assets remain under their original licences; see [CREDITS.md](CREDITS.md) and [LICENSE](LICENSE). The upstream Nestbox README is kept verbatim in [README.nestbox.md](README.nestbox.md).
