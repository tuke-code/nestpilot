# Local model sources and licences

NestPilot downloads the model weights directly from public LiteRT-LM
repositories on Hugging Face. The weights are **not** bundled in this
repository or the APK. The catalogue metadata below was checked against the
public Hugging Face API on 2026-12-30 and is hard-coded in
`LocalModelCatalog.kt`, pinned to an immutable repository revision, file size
and SHA-256 digest.

No code, assets, model files or branding from another assistant app are
included. The runtime is Google's official LiteRT-LM package and the models
come from the public `litert-community` organisation.

## Catalogue

### Gemma 4 E2B it

- Source: [litert-community/gemma-4-E2B-it-litert-lm](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm)
- Pinned revision: `c6a1202a829ddd234650c1adaebfa7215c935c8b`
- File: `gemma-4-E2B-it.litertlm`
- Size: 2,481,831,936 bytes (shown as approximately 2.4 GB)
- SHA-256: `3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415`
- Licence: **Apache-2.0** (repository metadata)
- Inputs described by the model card: text, image and audio. The NestPilot
  trial screen currently sends text input only.

### Gemma 4 E4B it

- Source: [litert-community/gemma-4-E4B-it-litert-lm](https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm)
- Pinned revision: `b36a48015f01c40eb6f973fc4dd3b7e67d1f734e`
- File: `gemma-4-E4B-it.litertlm`
- Size: 3,486,040,064 bytes (shown as approximately 3.4 GB)
- SHA-256: `5fe10535721076d52470ace26f54952b1648fbbaf5e56f707e5432a74dc5bd1d`
- Licence: **Apache-2.0** (repository metadata)
- Inputs described by the model card: text, image and audio. The NestPilot
  trial screen currently sends text input only.

### Qwen2.5 1.5B Instruct

- Source: [litert-community/Qwen2.5-1.5B-Instruct](https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct)
- Pinned revision: `60257f9f1d00ca1f24cc5ce3b829b4139be1ca2b`
- File: `Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm`
- Size: 1,597,922,856 bytes (shown as approximately 1.5 GB)
- SHA-256: `c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e`
- Licence: **Apache-2.0** (repository metadata)
- Text-only instruction model.

### DeepSeek-R1 Distill Qwen 1.5B

- Source: [litert-community/DeepSeek-R1-Distill-Qwen-1.5B](https://huggingface.co/litert-community/DeepSeek-R1-Distill-Qwen-1.5B)
- Pinned revision: `1e4af2ff557cbb7b7ff12ff4b0a7a1fac1f126a5`
- File: `DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm`
- Size: 1,833,451,520 bytes (shown as approximately 1.8 GB)
- SHA-256: `69b35f01759eed765641ab4af589bbe98131fd2825662a086d9037409b8c1295`
- Licence: **MIT** (repository metadata)
- Text-only reasoning-distilled model.

Gemma 3n repositories are gated and carry separate Gemma licence terms, so
they are deliberately not part of the first automatic catalogue. They can be
revisited later with an explicit licence-acceptance flow.

## Download and verification behaviour

- The model list is `app/src/main/java/org/nestbox/app/pilot/LocalModelCatalog.kt`.
- A download requests the pinned file from `hf-mirror.com` first, then retries
  from `huggingface.co` if the mirror fails. The SHA-256 digest is the trust
  anchor; the revision, byte size and digest do not change under a moving
  branch.
- The file is stored under the app's private data directory:
  `files/models/<filename>`. The download runs while NestPilot's process is
  alive; it is not a background WorkManager/foreground-service download.
- Pause and app restart keep the `.part` file. Resume sends an HTTP `Range`
  request from the current byte offset.
- A model appears under **本机模型** only after the download size matches and
  the SHA-256 digest matches the pinned value. A mismatch deletes the
  temporary file.
- The Wi-Fi-only switch, local-only switch, installed model files and selected
  local default survive an app restart. The clearing of app data removes them.

## Backends and performance settings

Both local chat and the trial screen use the same runtime helpers in
`LocalRuntime.kt`. LiteRT-LM 0.21.0 brings in the GPU accelerator libraries and
the required native-library declarations. NestPilot requests `Backend.GPU()`
or `Backend.CPU()` according to the persisted setting, which defaults to GPU.
If GPU initialization fails, the engine retries on CPU and reports the fallback
to the UI; it never silently switches to a cloud model. A failed speculative
drafter initialization likewise retries plain decoding.

The **性能调节** card on the local model page and the slider button on the
trial screen open the same sheet. These settings are global for local models
and persist in `pilot_model_prefs`:

- **运行方式** — GPU or CPU.
- **思考预算** — passed as `ThinkingConfig` only when the model supports
  thinking; 0 disables it. The budget counts within the reply's output limit
  and is capped by the usable context.
- **记忆长度** — passed as `EngineConfig.maxNumTokens` only for a
  dynamic-context model, clamped to its advertised maximum. Fixed-context
  models show their fixed limit instead of applying the slider.
- **候选词数量** — top-k.
- **候选词范围** — top-p.
- **随机性** — temperature.
- **推测解码加速** — requests speculative decoding with the model's MTP
  drafter when supported; otherwise the option is disabled and plain decoding
  is used.

Caps come from each `.litertlm` file through `ModelInfo.from()` at runtime. The
three model files installed on the test device reported:

| Installed file | Text backends | Context | Thinking | Speculative (MTP) | Function calling |
| --- | --- | --- | --- | --- | --- |
| Gemma 4 E4B it | CPU, GPU | dynamic, maximum 4096 tokens | yes | yes | yes |
| Qwen2.5 1.5B Instruct | CPU, GPU | fixed 4096 tokens | no | no | yes |
| DeepSeek-R1 Distill Qwen 1.5B | CPU, GPU | fixed 4096 tokens | no | no | no |

Gemma 4 E2B was not installed during that check and was not probed. Other
catalogue entries may report other capabilities; the sheet and runtime always
follow the installed file's metadata rather than the filename. DeepSeek-R1 can
still emit reasoning as ordinary text even though its metadata exposes no
thinking mode.

## On-device trial

`LocalLiteRtRunner.kt` uses the official LiteRT-LM Android runtime
(`com.google.ai.edge.litertlm:litertlm-android:0.21.0`, Google, Apache-2.0)
with the selected GPU or CPU backend and performance settings. The **试运行**
button loads the selected installed file, sends one short text prompt with a
160-token base output cap (plus an enabled thinking budget), and closes the
native engine afterwards. The badge shows the backend actually used after the
run, and a fallback notice appears in the result card. The prompt and output
stay on the device.

Only the text path is exposed on the trial screen so far. Image/audio input,
tool use on the trial screen, the NPU backend and task execution from that
screen are not implemented. Phone tools are available only in chat when the
selected model's metadata supports function calling (see below). The first
load can take tens of seconds and needs several GB of free RAM. If the process
is killed or the screen is left during generation, the trial is cancelled and
the engine is released.

## Local chat and deletion

Installed local models can be selected in the chat composer. `LocalChat.kt`
loads the `.litertlm` file with the same official runtime, GPU/CPU backend and
performance settings, sends a compact text transcript (up to 48,000 characters,
with each text attachment clipped to 12,000 characters) and uses a 512-token
base reply cap plus any enabled thinking budget. The engine is released after
each reply, so the next message reloads the model. Images are rejected for
local chat with a message asking for a cloud vision model; text attachments and
ordinary messages work. The chat statistics sheet records the backend actually
used and any fallback notice for local replies.

When the installed file advertises function calling and a target virtual phone
exists, local chat gives the model nine phone-action LiteRT-LM tools
(`open_app`, `close_app`, `read_screen`, `tap_text`, `tap`, `swipe`, `input_text`,
`press`, `open_settings`) plus the `set_task_plan` progress tool and the
`vm_power` virtual-machine power tool.
`LocalChat` runs the loop itself in manual tool-calling mode: it turns off
LiteRT-LM's automatic tool loop, executes each returned `Message.toolCalls`
entry, returns the JSON result as `Content.ToolResponse`, and repeats until a
final text answer. This bypasses LiteRT-LM's hard-coded 25-round automatic cap;
the installed models' 4096-token context is the practical limit. `VirtualPhone.kt` performs each action
through the app's root guest shell inside the selected virtual phone.
`vm_power` does not use the guest shell: it starts or stops the whole virtual
phone through `AndroidVirtualMachinePower`/`VmClient`.
`LocalChat` also awaits the shared `PhoneTaskPauseGate` between model and tool
steps, and accepts a `PhoneTaskResume` checkpoint so the same **继续** resume
suffix is added to its system instruction when a plan is resumed.
`open_app` resolves built-in aliases, package names, or Chinese/English labels
read from installed third-party APKs, resolves the launcher component and
verifies the foreground package. `close_app` force-stops the current or named
non-critical app and refuses launchers, SystemUI and other critical system
components. `read_screen` returns the active accessibility window as text
labels, content descriptions and tap centers using a bundled no-idle
UIAutomator helper, with stock `uiautomator dump` as fallback. The stock
command waits for the UI to go idle and fails on continuously animated screens
(including NetEase Cloud Music); the helper reads the root directly and
briefly retries a temporarily null root during transitions. When the
accessibility tree has no text elements or fails, or when `visual=true` is
passed, `read_screen` captures a guest screenshot with `/system/bin/screencap`
and runs bundled, on-device ML Kit OCR (Chinese plus mixed Latin text). It
returns up to 20 OCR lines with tap centers: `visual_elements` alongside
accessibility elements for a visual read, or `elements` with `ocr=true` when
accessibility is empty or failed. The temporary PNG is deleted after OCR and
is never sent to a cloud model. `tap_text` also retries against a fresh OCR
read when accessibility has no match, keeping the same risk confirmation
path. `tap_text` ranks exact, clickable, enabled and then
text-versus-description matches before tapping, so clickable containers win
over their child labels; text and coordinate taps accept an optional
long-press flag.
`input_text` requires a focused EditText, replaces its content by default
(`append=true` appends), types short printable ASCII directly and pastes longer,
multiline or non-ASCII text (Chinese, other scripts, emoji) through the guest
clipboard. It accepts up to 8000 characters per call including line breaks;
other control characters are rejected. `press` handles back/home/recents,
enter, delete, wake/sleep, volume up/down/mute and media
play/pause/next/previous; volume up/down uses `cmd media_session volume` to
read and set the media stream's index because a single injected volume-up key
was not always applied. `open_settings` opens common stock Settings sections by
Chinese or English name (Wi-Fi, Bluetooth, sound, display, notifications, apps,
storage, battery, location, security, privacy, accessibility, language, date,
about-phone, default apps, home, accounts, VPN, cast, print, NFC, input method
and developer options). Models whose metadata lacks
function calling (DeepSeek-R1 Distill in the checked files) receive no tools
and are told to explain that they cannot operate the phone. When an app
launches into a system permission dialog, the tool reports
`needs_user_action=permission_prompt` and does not grant or deny the permission
itself. Pay/buy/order/checkout/transfer/subscribe taps, confirm-like taps on
checkout-like pages, raw taps on such pages and Enter on such pages pause for a
blocking in-app confirmation; only an explicit 确认执行 releases the tool, and
cancel/back/backgrounding/timeout deny it. This detector is best-effort and
cannot see unlabeled custom-drawn controls. Cloud endpoints use the same tools
through `CloudAgent` and native function calling (see
[CLOUD-PROVIDERS.md](CLOUD-PROVIDERS.md)); a cloud relay that rejects tools
falls back to plain text chat with a notice. There is no general confirmation
for other destructive actions. Screenshot pixels are never sent to a cloud
model by the OCR fallback: OCR runs locally and only text is returned to the
agent. Other app-level behaviour is listed in the README and the change log.

Each assistant reply records total elapsed time (including the model load for
that turn). When LiteRT-LM reports `plain_steps` / `mtp_emitted_tokens` in its
executor stats, those counts are also shown as an estimated average `tok/s`
over the call. The chat statistics sheet explains this; true streaming
first-token latency is not yet available.

The installed-model row has a trash button with a confirmation dialog.
Deleting removes the app-private model file and returns ~GB of storage; the
model reappears under **可下载到手机**. If the deleted model was the default,
NestPilot falls back to another installed local model, then to a configured
cloud endpoint. Deleting the last installed local model also turns off the
local-only switch so the app does not remain stuck without a usable model.

The model weights remain governed by their own upstream licences. NestPilot's
GPL-3.0-or-later licence applies to NestPilot's source, not to the downloaded
model files.

## Verification record

Checked on the Samsung SM-F926N test device on 2026-12-30:

- Gemma 4 E2B it was downloaded by the NestPilot UI from the real model
  source. The download was paused at about 1.2 GB, resumed from the `.part`
  file, and completed. The final file was 2,481,831,936 bytes and the
  device-side `sha256sum` matched the pinned digest in the catalogue.
- The model was selected as the local default automatically and that
  selection plus the installed file survived reinstalling and restarting the
  app.
- The **试运行** screen loaded the installed model with LiteRT-LM Android
  0.21.0 on the CPU backend, answered `请用一句中文介绍你自己。`, and showed
  `我是一个大型语言模型，由 Google DeepMind 开发。` in about 12 seconds
  (load plus generation). The app process RSS dropped from about 772 MB
  during loading to about 197 MB after the engine was released.
- Local chat sent an English prompt to the same installed Gemma 4 E2B model
  and showed the real Chinese reply `我是一个乐于助人的AI助手，致力于为您提供信息和帮助。`.
- The temporary Qwen2.5 1.5B model was downloaded through the app for a
  deletion test, then removed with the trash button; the file disappeared and
  the installed count went from 3 back to 2. The pre-existing Gemma 4 E2B and
  DeepSeek local models were kept.
- Only Gemma 4 E2B, the CPU backend and text input were exercised on the
  device in this check. The other catalogue entries and the GPU/NPU backends
  have not yet been run on this device.

Additional check on the Samsung SM-F926N test device on 2026-12-31:

- `ModelInfo` reported CPU and GPU for all three installed files, with the
  capabilities in the table above. Gemma 4 E4B reported a dynamic context
  maximum of 4096, thinking support and an MTP drafter; Qwen2.5 and
  DeepSeek-R1 reported a fixed 4096-token context and neither of the two.
- Real generation through `LocalChat.complete` succeeded with the GPU backend
  and no fallback notice for all three: Qwen2.5 1.5B (13.7 seconds, 2 output
  tokens), Gemma 4 E4B with a 1024-token thinking budget and speculative
  decoding on (36.1 seconds, 190 output tokens; answer `OK`), and DeepSeek-R1
  Distill 1.5B (17.2 seconds, 35 output tokens). These timings include the
  per-reply model load and are approximate.
- A separate run of `LocalLiteRtRunner` on Gemma 4 E4B with the same GPU,
  thinking and speculative settings completed with status `DONE`, backend `GPU`
  and output `OK` (about 16.9 seconds in that run). The trial badge had shown
  `LiteRT-LM · GPU` before the run.
- The performance sheet displayed all seven control groups, enabled
  thinking/speculative choices for Gemma 4 E4B and showed them as unsupported
  for DeepSeek-R1. Saving persisted `local_inference_backend=gpu`,
  `local_inference_temperature=1.0`, `local_inference_top_k=64`,
  `local_inference_top_p=0.95`, `local_inference_context_tokens=4096`,
  `local_inference_thinking_budget=1024` and
  `local_inference_speculative_decoding=true` in `pilot_model_prefs`.
- The GPU-initialization fallback path, Gemma 4 E2B, NPU backends and
  non-text local input were not exercised by this check.

- The phone-tool suite opened Settings and then tested the no-idle reader
  against the installed NetEase Cloud Music app. The stock UI dump timed out
  waiting for idle; the helper returned the home, search and player windows in
  about 0.6–1.2 s. Tool calls tapped the search control, pasted `知我`, pressed
  Enter and tapped the first song result. NetEase began a VIP trial and showed
  its own login prompt; full playback requires the app's login/VIP entitlement.

- A temporary real-agent run with Gemma 4 E4B completed the same NetEase task
  through `LocalChat.complete` in about 212 seconds including model load. Its
  progress sequence was open app, read, tap, read, input, read, tap, read and it
  reported the VIP trial login requirement. The final VIP prompt named a
  different song, so the local model's last-screen reading remains imperfect;
  local inference itself is still slow.

- After switching `LocalChat` to the manual tool loop (no automatic 25-round
  cap), Qwen2.5 1.5B and Gemma 4 E4B each selected and ran `open_settings` and
  opened Settings on the Android 13 guest. Gemma's run took about 35 seconds
  including model load. The inline task card's four Compose tests pass. The
  plan tool is optional: these simple one-step runs did not need it, and the
  card falls back to action counts when no plan is reported.
- `vm_power` is supplied to tool-capable local models through the same
  `AgentToolExecutor` and `AndroidVirtualMachinePower` path; a live local-model
  power run was not repeated (the real stop/start run used the cloud relay).
- The pause/cancel/resume checks were run with the cloud relay. The local loop
  shares `PhoneTaskPauseGate`, `PhoneTaskResume` and the resume instruction
  suffix, but Qwen/Gemma were not re-run for these new flows.
