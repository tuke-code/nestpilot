# NestPilot

> **Based on Nestbox by BrainCluster and contributors**
>
> An AI assistant app for controlling virtual phones running on the Nestbox runtime.

NestPilot is a **separate project** built on the [Nestbox](https://github.com/BrainCluster/nestbox) codebase. It is not a feature of Nestbox itself. The split and its licence/credit terms were discussed in [BrainCluster/nestbox#35](https://github.com/BrainCluster/nestbox/issues/35), where the Nestbox maintainer approved this separate project and asked for this credit line.

NestPilot is an early **alpha** (`0.1.0-alpha.1`). The assistant UI, virtual-phone/ROM management, local/cloud model settings and real model chat are being built here; the inherited Nestbox runtime remains the engine that creates, boots and displays virtual phones.

## What is in this first preview

- **First-run onboarding and mandatory preparation** — a short, skippable introduction carousel (what NestPilot does → prepare a virtual phone → pick a model), followed by a preparation page that cannot be skipped. It has three steps: a compact device-check progress card, a virtual phone and a model. The **进入对话** button unlocks only after **all five device checks are normal**, a virtual phone has been created (it may still be stopped) and a default local or cloud model is configured; setup completion is then remembered. A stopped target virtual phone is started automatically in the background when chat opens. System back on the setup root closes the app, and other routes cannot jump to chat early. On entering preparation the app requests notification permission once (Android 13+), because wireless-debugging pairing enters the 6-digit code through a notification reply field. Tapping the device-check card opens the full **手机检查** page where every check can be handled: battery-optimization exemption opens the system dialog, the background-process limit can be repaired with wireless debugging, root or Shizuku, and other failed checks show their details and adb commands. Root, Shizuku and battery-exemption approval are controlled by Android/root managers and always require the user's confirmation.
- **Virtual phones** — a NestPilot screen wired to the real Nestbox runtime: list created virtual phones, create one from an installed ROM, start, stop, open its display, delete (when stopped), show which ones are running against the 3-slot limit, and show Nestbox job progress.
- **ROM management** — list installed ROMs, import a `.nbrom` file from the phone, download official Nestbox ROMs from the upstream release page, delete installed ROMs, and show import/download progress.
- **Real model chat** — the chat home shows an empty greeting and then a message thread. A model chip in the composer lets the user pick any installed local model or configured cloud endpoint; the selection is persisted as the default model. Messages are sent directly to that model and replies are shown in the thread. Assistant replies are direct text without a per-message name or avatar; below each reply is a compact action row for **复制 / 朗读 / 重新生成 / 删除本轮 / 创建分支 / 查看统计** plus the measured elapsed time and token speed when the engine/provider reports output tokens. **创建分支** keeps the original conversation and opens a new branch through the selected reply; the **对话分支** button in the top bar lists conversations and switches between them. The statistics sheet shows reply and session timing and explicitly marks first-token latency as not measured while replies are non-streaming. The composer expands up to five lines so long messages wrap above the bottom row of attachments/model/send controls. The target virtual phone can still be picked in chat, and “自己操作” starts a stopped phone and opens the real Nestbox display.
- **Local phone operation** — when the selected installed local model's LiteRT-LM metadata advertises function calling and a target virtual phone exists, chat adds seven real phone tools (`open_app`, `read_screen`, `tap_text`, `tap`, `swipe`, `input_text`, `press`). LiteRT-LM runs the tool loop inside the same message call and returns each JSON result to the model. `open_app` resolves known app names or a package; `read_screen` reads the guest UI hierarchy through `uiautomator dump --compressed` and returns visible labels with centers; `tap_text` resolves a label to its guest coordinates; the remaining tools send guest input events. If an app raises a system permission dialog on launch, `open_app` reports `needs_user_action=permission_prompt` and the model is told to explain that the app has not reached the foreground; permission requests are not granted or denied automatically. Everything happens inside the selected virtual phone via the app's root guest shell, never on the host phone's UI. The model picker marks installed files that support phone operation. In the installed files, Gemma 4 E4B and Qwen2.5 1.5B advertise function calling; DeepSeek-R1 Distill does not (Gemma 4 E2B was not installed during that probe). Models with function calling get the phone tools; the others are instructed to say they cannot operate the phone. Only local models are wired.
- **Attachments** — the composer’s **+** opens a sheet with **拍照**, **相册** and **文件**. Camera images and picked image files are scaled to at most 1280 px and stored as JPEG in app-private storage; downloaded camera bitmaps come from the system camera. Text files (up to 256 KiB, UTF-8) are read into the current session. A message can carry up to four attachments; images are sent to cloud models with vision support, text files are embedded in the prompt, and the local model path accepts text only. Drafts can be removed before sending.
- **Model settings** — local / cloud tabs:
  - Local model page with a **real downloadable catalogue** of public Hugging Face LiteRT-LM models (Gemma 4 E2B/E4B, Qwen2.5 1.5B, DeepSeek-R1 Distill Qwen 1.5B), pinned revisions, byte progress, pause/resume, Wi-Fi-only toggle, storage display, persistent files and SHA-256 verification. Installed models get a **试运行** play action for a single text prompt and a **删除** action with confirmation. The **性能调节** sheet selects GPU or CPU inference and, where the model metadata supports them, deep-thinking budget, context length, top-k, top-p, temperature and speculative decoding; a failed GPU start falls back to CPU with a visible notice. Model files are real `.litertlm` files and are used by both chat and the trial screen.
  - Cloud model page supporting the provider list requested for this preview: DeepSeek, Qwen, Kimi, GLM, Doubao, SiliconFlow, OpenAI, Anthropic, Gemini, OpenRouter and xAI, plus three custom protocol types (OpenAI-compatible, OpenAI Responses and Anthropic-compatible). A provider picker opens a per-provider form with API Key, optional display name, advanced base URL and a “连接” action. The model selector is populated automatically: once the API Key and interface address are present, NestPilot fetches the provider's model list so the user can search and choose a model instead of typing its name; a refresh control retries the fetch. Keys and endpoint records persist encrypted. Visible delete controls exist on the list and in the edit form.
  - Cloud chat supports OpenAI-compatible Chat Completions, OpenAI Responses, Anthropic Messages and Gemini native requests directly from the phone. The connection action fetches the provider's model list again and verifies that the selected model is still listed; a successful check saves the endpoint as **已连接**. If the check fails, **仅保存，不测试连接** is still available to store it as **已保存**, but a new endpoint must already have a model chosen from a fetched list. Gateways without a usable model-list endpoint are not supported. See [docs/CLOUD-PROVIDERS.md](docs/CLOUD-PROVIDERS.md).
- **Hidden legacy manager** — the original Nestbox manager is no longer shown in the drawer. Its activities/source remain for compatibility and future reuse, but the normal NestPilot UI routes virtual-phone home actions and notifications back to `PilotActivity`.

## Not wired yet (important)

This is an early alpha, so several things are deliberately still incomplete:

- **Phone operation is local-only and has no confirmation or stop control yet.** Supported local models can use the phone tools above, while cloud endpoints still answer in text even when their providers support tool calling. There is no dangerous-action confirmation, generation stop button, agent memory, screen-pixel/vision observation or task picture-in-picture; the old seeded task-preview screen remains unreachable. System permission dialogs are reported to the model and left to the user. The tool loop runs on small local models and can be slow, choose the wrong control or hit the runtime's tool-call limit. It executes inside the selected guest as root and can change that virtual phone's data.
- **Local chat uses text input and reloads the model per reply.** Text chat and the trial screen use the official LiteRT-LM runtime on-device with a selectable GPU or CPU backend; a failed GPU start falls back to CPU with a notice. Inline chain-of-thought that local reasoning models emit (for example DeepSeek-R1 Distill's reasoning followed by `</think>`) is removed before display, leaving only the final answer; a reply with no final answer after reasoning is reported as an error instead of showing the reasoning. Image attachments are rejected when the selected model is local (the state check explains that a cloud vision model is needed); text attachments and 48k-character transcripts are supported. Local image/audio input and NPU backends are not wired; the trial screen has no tools. The local phone tools require printable-ASCII text in `input_text` and are not available to cloud endpoints yet. Thinking-budget and speculative-decoding controls apply only when the model file advertises them; the pinned files checked so far have at most a 4096-token context.
- **Chat history and branches are in memory only.** Setup completion, endpoints, encrypted keys, selected default, local model files, local inference performance settings and local-only/Wi-Fi-only settings persist, but messages, conversations/branches and draft attachments disappear on process death; copied image files under `chat_attachments` are cleared at the next startup. Deleting a round/regenerating does not immediately delete shared image files while branches may still reference them. Downloads run only while the NestPilot process is alive (no WorkManager/foreground-service download; paused `.part` files resume on restart).
- **Timing is measured, first-token latency is not.** Replies are fetched as one complete response. The action-row speed uses reported output tokens divided by total call time; local chat includes model loading, and providers that omit token usage show only elapsed time. True streaming, first-token latency and per-token arrival speed are not implemented yet.
- **Cloud credentials are encrypted at rest, but no live provider account was used for verification.** Android Keystore AES-256-GCM protects keys; network tests in this repository use a local mock endpoint, and the built-in provider request shapes are covered by unit tests. Real keys should be exercised by the user before relying on a provider. Cloud-side tool calling and vision-capability probing are not implemented. Model names cannot be typed by hand: a model must be chosen from the list fetched from the provider, so a gateway without a usable model-list endpoint cannot be configured in the current preview. Custom endpoints may use `http://` only with an explicit warning; built-in providers require HTTPS.
- The new chat home no longer launches the old demo task screen, and the old **Nestbox 兼容管理** drawer item is hidden. The upstream unsigned-ROM confirmation flow exists only in the inherited manager, which is not exposed in the new UI (official signed ROMs only).

See [docs/CHANGES-FROM-NESTBOX.md](docs/CHANGES-FROM-NESTBOX.md) for the exact list of modifications from upstream Nestbox.

## Build

Requirements are the same as Nestbox (see [README.nestbox.md](README.nestbox.md)): JDK 17, Android SDK 36, NDK 29, Rust with the Android targets, `cargo-ndk`, Python 3, and the Android Gradle toolchain. The full build first compiles the Nestbox native runtime (`libnb_run.so`, `libnb_loader.so`, the 32-bit translator, renderer libraries, etc.), packages them into `app/src/main/jniLibs/arm64-v8a`, and then builds the APK:

```powershell
python tools/nb.py build
# APK: app/build/outputs/apk/debug/app-debug.apk
```

A plain `./gradlew :app:assembleDebug` is only a quick UI build: without the native runtime programs packaged by `tools/nb.py build`, virtual phones cannot start. Both commands assume the Android SDK/NDK and Rust toolchain are installed; on this machine the SDK is under `%LOCALAPPDATA%\Android\Sdk`. If you supply prebuilt `app/src/main/jniLibs` for a quick build instead of running `tools/nb.py build`, use the Nestbox **0.7.1** runtime libraries: the loader from 0.7.0 or earlier lacks the graphics-pipe busy-wait fix and the smoother display behaviour on Android 11–13.

To run the unit tests (including the cloud protocol, mock-HTTP provider, encrypted-store codec, OpenAI model-list and local catalogue tests):

```powershell
./gradlew :app:testDebugUnitTest
```

The new application id is `org.nestpilot.app`, so a debug build can be installed alongside Nestbox (`org.nestbox.app`). Install the full APK on a connected test phone with:

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n org.nestpilot.app/org.nestbox.app.pilot.PilotActivity
```

A newly installed app starts with no virtual phones and no ROMs. Use **虚拟手机 → ROM 管理** to download an official ROM or import a `.nbrom` file, then create a virtual phone. Entering chat starts the selected prepared virtual phone automatically if it is stopped.

## Project status and contributing

This is an early alpha. The most useful next steps are extending the phone tools to cloud endpoints, adding confirmation before consequential phone actions and a stop control, persisting chat history/attachments safely, streaming replies, local image/audio input, live verification of the built-in cloud providers, and a screenshot/vision fallback for interfaces whose UI hierarchy is sparse. Issues and pull requests are welcome.

The local-model integration uses the unmodified Apache-2.0
[LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) runtime
(`litertlm-android:0.21.0`) and public `litert-community` models. Sources,
pinned revisions, checksums and licences are recorded in
[docs/LOCAL-MODELS.md](docs/LOCAL-MODELS.md) and [CREDITS.md](CREDITS.md).

Cloud provider protocols, endpoints, key storage and the request flow are documented in
[docs/CLOUD-PROVIDERS.md](docs/CLOUD-PROVIDERS.md).

New NestPilot code is licensed under **GPL-3.0-or-later**. Nestbox code and assets remain under their original licences; see [CREDITS.md](CREDITS.md) and [LICENSE](LICENSE). The upstream Nestbox README is kept verbatim in [README.nestbox.md](README.nestbox.md).
