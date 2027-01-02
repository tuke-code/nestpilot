# 机巧 · Jiqiao

[![CI](https://github.com/tuke-code/nestpilot/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/tuke-code/nestpilot/actions/workflows/ci.yml)
[![Release](https://github.com/tuke-code/nestpilot/actions/workflows/release.yml/badge.svg)](https://github.com/tuke-code/nestpilot/actions/workflows/release.yml)
[![GitHub release](https://img.shields.io/github/v/release/tuke-code/nestpilot)](https://github.com/tuke-code/nestpilot/releases/latest)

<p align="center"><img src="docs/assets/jiqiao/icon.png" width="128" height="128" alt="Jiqiao icon: a capybara with a yuzu fruit on a violet tile"></p>

**An AI operator for Android virtual phones.** Give it a goal in natural language; a local or cloud model with tool calling opens apps, reads the screen, taps, types, swipes and checks the result inside a virtual phone running on your Android device.

Jiqiao (机巧, “clever/ingenious”) is a **separate project** built on the [Nestbox](https://github.com/BrainCluster/nestbox) codebase. It is not a feature of Nestbox itself. The split and credit terms were discussed with the Nestbox maintainer in [BrainCluster/nestbox#35](https://github.com/BrainCluster/nestbox/issues/35). It can run Nestbox's official Android virtual phones from Android 4.4 through Android 14, including the new Android 14 ROM.

**Status: 1.0.1** — first public release series, usable, but still early. See [Known limitations](#known-limitations).

[中文说明](README.zh-CN.md) · [Download the latest APK](https://github.com/tuke-code/nestpilot/releases/latest) · [Release notes](docs/releases/1.0.1.md)

## Demo: play a song on the virtual phone

The prompt used in this recording:

> Open NetEase Cloud Music com.netease.cloudmusic on the virtual phone and play Shape of You by Ed Sheeran.

[![Demo video: Jiqiao operates NetEase Cloud Music on a virtual phone](docs/assets/jiqiao/demo.gif)](docs/assets/jiqiao/demo.mp4)

The agent opened NetEase Cloud Music (网易云音乐) inside the Android 13 virtual phone, searched for “Shape of You”, started playback and confirmed that the playback timer was advancing. A three-step plan and live progress were shown in the task card while the phone was being controlled.

**Full video:** [docs/assets/jiqiao/demo.mp4](docs/assets/jiqiao/demo.mp4) — 29.8 s, 720×1280, no audio, sped up 1.5×. The song audio itself is not recorded.

## Screenshots — English UI

| Chat home | Task in progress | Models |
|---|---|---|
| <img src="docs/assets/jiqiao/home-en.png" width="240" alt="Chat home in English"> | <img src="docs/assets/jiqiao/task-en.png" width="240" alt="Phone task card and live virtual-phone preview"> | <img src="docs/assets/jiqiao/models-en.png" width="240" alt="Local and cloud model settings"> |
| **Virtual phones** | **Language chooser** | **Onboarding** |
| <img src="docs/assets/jiqiao/phones-en.png" width="240" alt="Virtual phones list in English"> | <img src="docs/assets/jiqiao/language-en.png" width="240" alt="Follow system, 简体中文 and English language chooser"> | <img src="docs/assets/jiqiao/onboarding-en.png" width="240" alt="First-run onboarding in English"> |

| Cloud provider picker | Preparation checklist |
|---|---|
| <img src="docs/assets/jiqiao/providers-en.png" width="240" alt="Cloud provider picker in English"> | <img src="docs/assets/jiqiao/setup-en.png" width="240" alt="Preparation checklist in English"> |

## Features

- **Real phone operation.** Supported local and cloud models can call phone tools: `open_app`, `close_app`, `read_screen`, `tap_text`, `tap`, `swipe`, `input_text`, `press`, `open_settings`, `set_task_plan` and `vm_power`. Screens are read through the virtual phone’s accessibility hierarchy; when it has no usable text or fails, or when a visual read is requested, a guest screenshot is recognized on-device with bundled ML Kit OCR. `tap_text` also falls back to OCR for labels missing from the accessibility tree, under the same risk checks. Screenshots stay on the host phone and are never sent to a cloud model by this fallback.
- **Visible plan and progress.** While a task runs, an inline task card shows the model’s steps, the current action and a progress bar. The card is part of the conversation and scrolls with it.
- **Pause, cancel and continue.** Tapping **Take over** pauses the agent while you use the phone; returning resumes it. Tasks can be cancelled and later continued from their last completed step. Stopping the target virtual phone also cancels its task.
- **Task guardrails.** Phone actions compare the accessibility screen before and after; repeated identical calls, repeated failures and actions that leave the screen unchanged pause the task instead of running forever. A paused checkpoint card shows the saved plan and completed-action count with a one-tap **Continue task** button. Empty replies from the selected model are retried once automatically; a second empty reply pauses with a clear error.
- **Action log.** The **Action log** button under a reply opens every phone action with its tool, outcome, verification state and short before/after screen previews. The log is saved with the conversation and included in Markdown exports (text only, not screenshots).
- **Run history and failure screenshots.** The drawer's **Run history** page keeps up to 100 recent phone-task runs with status, time, virtual phone, action count, summary or error. A failed phone action or an erroring run takes a local guest screenshot into app-private storage; open an entry to see its thumbnail and tap it for a full-screen preview. Deleting an entry or clearing history also deletes its screenshots. Runs still marked running at the next app launch are shown as interrupted. Only runs with a selected virtual phone are recorded, and screenshots are never included in chat exports.
- **Recorded action workflows.** The drawer's **Action workflows** page records single-finger taps, long presses, drags and supported system keys on the selected virtual phone, starting from its home screen. Saved workflows keep the gesture timing and recorded screen size; replay sends the same gestures through the phone-tool layer and risk confirmations, scales coordinates when the target display differs, creates a run-history entry and captures a failure screenshot when a step fails. Workflows can be renamed or deleted. Screen-keyboard typing is recorded as screen taps; text typed on a physical keyboard is not captured yet.
- **Persistent conversations and recovery.** Conversations, branches, the selected virtual phone and the last phone-task checkpoint are saved in app-private storage. After the app process ends, the thread and checkpoint return; an unfinished reply is marked interrupted and the app does not replay actions by itself. Sending **继续** or **Continue** makes the model read the screen first and resume from the saved step and completed-action record. Image attachments referenced by saved messages are kept.
- **Conversation management.** Delete one conversation, clear all conversations, or export all saved conversations as a Markdown file through the system document picker. Deleting or clearing removes the owned task checkpoint, branch records and unreferenced image attachments; unsent draft attachments are kept. Markdown exports include message text, attachment names, included text files, reply metrics and an unfinished checkpoint, but not image files themselves.
- **Conversation search, rename and full backup.** The conversation sheet can search titles and message text and rename any saved thread. **Backup ZIP** writes all conversations, action logs, metrics, a pending checkpoint and referenced image files into one ZIP; **Import backup** validates it and lets you merge it as new conversations or replace the current history. Imported images get fresh file names and are never overwritten.
- **Task templates and scheduled runs.** Save a reusable prompt from the composer or the **Task templates** page, insert it into chat, or schedule it on a chosen virtual phone once or daily. At the scheduled minute Android starts Jiqiao with an AlarmManager PendingIntent; the app switches to chat, starts the phone if needed and sends the prompt as a new conversation. A reply already in progress is allowed to finish first. Daily tasks are re-armed after boot, clock/time-zone changes and app updates.
- **System picture-in-picture.** The full virtual-phone display and its **Picture-in-picture** menu action can put it into Android's system PiP window when you leave it; the guest keeps running and the menu/FPS overlays are hidden in the small window. The chat's draggable live preview remains an in-app view.
- **Live installed-app state in the phone panel.** The floating panel over a virtual phone lists this phone's launcher apps and installs them into the running guest. Its Apps tab rescans the guest's installed packages whenever the tab is opened and from its **Refresh** button, so uninstalling an app inside the virtual phone makes it installable from the panel again without restarting the virtual phone. While the guest is being checked, buttons show **Checking…** and stay disabled; scans and installs never overlap.
- **Device identity profiles.** Virtual-phone settings can make the guest report a Samsung Galaxy Note20, Xiaomi 12X or OnePlus 8 identity (or Nestbox's original identity). The manifest is rebuilt from a saved base, and the Android 13 image's text property files are rewritten for build descriptions and dates, partition product and build labels, debug flags and sensor vendor labels, with originals retained for **Nestbox default**, so switching profiles does not leak fields from the previous one. A selected profile also sets `ro.boot.qemu=0`, `ro.kernel.qemu=0`, `ro.hardware=qcom` and `ro.hardware.egl=adreno`; the Android 13 image keeps booting and rendering by using copies of its ranchu init/HWC/EGL modules under the spoofed names and the runtime's harmless fstab. CPU ABI and kernel internals remain virtual, SELinux stays `permissive` (the runtime refuses to let a profile set `ro.boot.selinux`), and the Goldfish HAL services and `ro.hardware.vulkan=ranchu` remain. On Android 12+ a small init-started helper briefly makes `ro.boot.qemu=1` only while system_server creates `ClipboardService`'s host clipboard bridge, then restores `0` and restarts the camera provider; clipboard sync keeps working with the spoofed `ro.boot.qemu=0`, apps still see `Build.IS_EMULATOR=false`, and the Android 13 camera and fingerprint providers were verified. This is identity spoofing, not a Play Integrity or anti-cheat bypass, and some apps still refuse to run in the virtual phone. A **Show effective identity** button in those settings reads the running guest's actual model, brand, build description, debug flags, fingerprint and related properties so you can verify that the change took effect. On the Android 13 guest the selected profile also replaces sensor vendor labels: sensor HAL vendors become the full manufacturer string, and SensorService's fused-sensor vendor uses a short label (`SEC`, `MI` or `1+`) because its slot is four characters. Sensor names and capabilities remain unchanged.
- **Release check.** **Check for updates** in the drawer reads the latest GitHub release and reports newer versions and available ROM builds. It downloads nothing automatically and falls back to the public releases feed when GitHub's anonymous API rate limit is reached.
- **Live phone preview.** When the chat has messages and the target virtual phone is running, a draggable live preview appears in the upper-left. Tapping it opens the full phone display.
- **Local and cloud models.** Download public LiteRT-LM models for on-device inference with GPU or CPU and model-dependent performance settings, or configure DeepSeek, Qwen, Kimi, GLM, Doubao, SiliconFlow, OpenAI, Anthropic, Gemini, OpenRouter, xAI or a custom endpoint. API keys are encrypted with Android Keystore on the phone.
- **Cloud and local tool calling.** Tool-capable models operate the phone through function calling. A relay that rejects tools falls back to plain text and explicitly says no phone action was taken.
- **Virtual phone and ROM management.** Create, start, stop, open and delete virtual phones, and import or download official Nestbox ROMs, including the new Android 14 ROM. New virtual phones inherit this phone’s full display resolution and density when the guest supports it; the create sheet shows the exact screen. The Nestbox runtime is bundled; no separate Nestbox app is required. Official ROMs are downloaded from the [upstream releases](https://github.com/BrainCluster/nestbox/releases) until Jiqiao publishes its own ROM builds.
- **Nestbox 0.7.4 runtime.** The merged upstream runtime and guest changes add Android 14 (a 64-bit-only Android 14 ROM, 489 MB, which also runs 64-bit apps built for versions before Android 6) and make translated 32-bit guests start and open apps faster. Host-side fixes reach existing phones after updating the app and restarting them once. The other ROM builds are the same as in 0.7.3; install the new Android 14 ROM from ROM management. Nestbox’s in-app self-updater and check-on-open features remain intentionally excluded; Jiqiao keeps its own explicit release check and release channel.
- **Safety confirmation.** Payment, delete/clear/uninstall, send/publish, call/dial, account, permission and password/security actions pause for an explicit in-app confirmation; confirm-or-save buttons and raw taps on sensitive pages inherit the page risk. Cancel, back, outside tap, app backgrounding and a 90-second timeout all deny the action. This is a heuristic prompt, not a general safety system.
- **Attachments.** Camera photos, gallery images and UTF-8 text files can be added to chat messages (up to four per message when the model accepts them). Text attachments up to 256 KiB are supported.
- **Streaming and stop.** Local LiteRT-LM replies stream text as it is generated; OpenAI-compatible Chat Completions providers stream plain and phone-agent replies. The send button becomes **Stop generating** while any reply is in flight, preserving partial text. Other cloud protocols and relays that ignore `stream` stay on complete responses. Metrics show measured elapsed time, provider/executor output tokens when reported, and first-token time for replies that actually streamed chunks. The inherited phone check offers fixes for background-process limits with wireless debugging, root or Shizuku.
- **App language.** The UI can follow the system or use Simplified Chinese or English. Change it in the drawer, onboarding or preparation header. Switching is immediate.
- **Original icon.** A close-up capybara mascot with a yuzu fruit on a violet tile. No separate icon, branding or asset from another app is used.

## Download and install

1. Download the latest APK from the [Releases page](https://github.com/tuke-code/nestpilot/releases/latest). The 1.0.13 asset is `jiqiao-1.0.13.apk`.
2. The APK targets Android 10+ (API 29, arm64-v8a). The first-run phone check tells you whether this device can run Nestbox virtual phones. Local models need additional free storage and RAM.
3. Official ROMs are not bundled. Use **Virtual phones → ROM management** to download an official Nestbox ROM or import a `.nbrom` file, then create a virtual phone. Entering chat starts the prepared virtual phone automatically if it is stopped.

The package ID is `org.nestpilot.app`, so Jiqiao can be installed beside Nestbox (`org.nestbox.app`). Jiqiao releases are signed with the Jiqiao release key, SHA-256 fingerprint `7b46213d0ba586ea7459519186a29a7b2cd9c394dda1c4023b635c34d1031be2`. Earlier local builds signed with a debug key must be uninstalled once before installing a release; uninstalling removes app data. Future Jiqiao releases will use the same release key so updates keep data.

APK checksums are published beside each release. See [docs/RELEASE.md](docs/RELEASE.md) for signing and release details.

## Language

**Follow system / 简体中文 / English** are available in the drawer and from the globe button on the onboarding and preparation screens. Android 13+ stores the choice through per-app `LocaleManager`; Android 10–12 use a saved preference and wrapped contexts. The inherited screens use Android string resources, and the newer assistant screens have an English copy layer for labels, dialogs, errors, toasts, accessibility descriptions and phone-action progress. User text and model replies are not rewritten. With a Chinese system locale, Follow system uses Simplified Chinese; other system locales fall back to English.

## Build and test

Requirements are the same as Nestbox: JDK 17, Android SDK 36, NDK 29.0.14206865, CMake 3.31.6, Python 3, Rust 1.100.0 with the Android targets, and `cargo-ndk` 4.1.2. On Linux, ANGLE is built from source with Chromium’s depot_tools; the GitHub Actions workflows install and pin these tools.

```powershell
python tools/nb.py build
# app/build/outputs/apk/debug/app-debug.apk

./gradlew :app:testDebugUnitTest
```

A plain `./gradlew :app:assembleDebug` is only a quick UI build: without the native runtime programs packaged by `tools/nb.py build`, virtual phones cannot start. See the [upstream Nestbox README](README.nestbox.md) and [docs/specs/release.md](docs/specs/release.md) for the native build details.

## CI and releases

Every push to `main` and every pull request runs [.github/workflows/ci.yml](.github/workflows/ci.yml) with two jobs:

- **CI / rust** — `cargo fmt --check`, `cargo clippy` and `cargo test` for the runtime workspace.
- **CI / apk** — the native runtime and debug APK build with the pinned toolchain.

Pushing a `v*` tag runs [.github/workflows/release.yml](.github/workflows/release.yml) (`Release / apk`). It builds the unsigned release APK, signs it with the Jiqiao release key stored in repository secrets, writes `SHA256SUMS` and publishes the GitHub Release. No manual upload is needed when the signing secrets are configured. See [docs/RELEASE.md](docs/RELEASE.md).

## Known limitations

- Chat history and ZIP backups are stored in app-private storage and are not separately encrypted. Markdown exports include text and attachment names but not image files; use a ZIP backup to include images. Only a valid Jiqiao ZIP backup can be imported, and replacing all conversations cannot be undone.
- Phone control depends on a model and provider that support tool calling. Local models can be slow or choose the wrong control; local context windows are limited (the currently bundled models use up to 4096 tokens).
- The confirmation gate is heuristic and covers common risky labels/pages; custom-drawn controls, unusual wording and actions outside the tool layer can be missed. It is not a security boundary.
- Local chat is text-only for attachments; cloud image input requires a vision-capable model. The local trial screen is for text inference only and has no tools.
- Streaming is implemented for local LiteRT-LM and OpenAI-compatible Chat Completions; OpenAI Responses, Anthropic Messages and Gemini keep complete responses. There is no agent memory between unrelated tasks.
- The chat's draggable live preview is an in-app view. The full virtual-phone display can enter Android's system picture-in-picture mode when you leave it, if the device/system allows PiP.
- Scheduled tasks rely on Android's AlarmManager. Without exact-alarm access the system can run them a few minutes late; force-stopping the app, vendor battery restrictions or revoked permissions can delay or skip a run. A missed one-time task is not replayed automatically. When a task fires, Jiqiao opens to the foreground, waits for any reply in progress, and uses the configured default model and target virtual phone; if the phone or model is missing it reports that the task could not run.
- Device identity profiles are limited to three Android 13 identities and rewrite model, brand, manufacturer, device/product names, serial, build/fingerprint, SoC, partition build/product labels, build description/date, some debug flags and sensor vendor names. They also set `ro.boot.qemu=0`, `ro.kernel.qemu=0`, `ro.hardware=qcom` and `ro.hardware.egl=adreno`, backed on this image by aliased copies of its ranchu init/HWC/EGL modules and the harmless fstab so the guest still boots and draws. CPU ABI and kernel internals stay virtual, `ro.bootloader` remains `unknown`, SELinux remains `permissive` (setting `ro.boot.selinux` is refused by the runtime), and Goldfish HAL services and `ro.hardware.vulkan=ranchu` remain. The Android 12+ clipboard helper briefly sets `ro.boot.qemu=1` only while system_server initializes ClipboardService's clipboard bridge, then restores `0` and restarts the camera provider; clipboard sync was verified in both directions and apps still see `Build.IS_EMULATOR=false`. No aliases are added for other generic `ro.hardware` lookups. Apps can still detect the virtual environment and this cannot satisfy Play Integrity or anti-cheat checks; Soda Music still showed its version/risk block in testing after these changes. Profiles apply at the next virtual-phone start, and **Nestbox default** restores the original identity and files.
- The upstream Android 14 ROM image does not include the camera HAL libraries, so its camera service reports 0 cameras; this is an image limitation, not caused by the hardware-name aliases. Fingerprint provider runs. The Android 13 image with a spoofed profile enumerates 3 cameras.
- Sensor vendor spoofing edits only vendor-label strings inside the guest's sensor HAL and `libsensorservice.so`, keeping originals for **Nestbox default**. It does not rename sensors (`Goldfish …` names remain) or change ranges and capabilities; the fused-sensor vendor slot fits only four characters and uses short brand labels. The current patch is verified against the Android 13 ROM layout; other ROM layouts are patched only when the same files and vendor strings are found.
- A virtual phone keeps the ROM build it was created from. Upstream 0.7.4 adds the Android 14 ROM (64-bit only); the Android 9, 12 and 13 builds from 0.7.3 and the unchanged Android 11 build remain current. Host-side fixes apply to existing phones after updating the app and restarting them once, but guest-side changes generally require creating a new virtual phone from the newer ROM. Existing phone data is not migrated automatically.
- The release check reads GitHub only and never downloads an APK. When the anonymous API is rate-limited it reads the public releases feed, which has the latest version but no ROM asset list, so ROM updates are not checked in that fallback.
- The inherited Nestbox manager is hidden from the normal flow. The app still uses the bundled Nestbox runtime, and updates rely on the compatibility rules described in [docs/CHANGES-FROM-NESTBOX.md](docs/CHANGES-FROM-NESTBOX.md).

## Credits and licence

Jiqiao is based on **Nestbox by BrainCluster and contributors**. The upstream runtime, ROM signing references, licence obligations and attribution remain in place. The upstream README is preserved in [README.nestbox.md](README.nestbox.md).

- New Jiqiao code: **GPL-3.0-or-later**. See [LICENSE](LICENSE) and [CREDITS.md](CREDITS.md).
- Local inference uses the Apache-2.0 LiteRT-LM runtime; model sources, pinned revisions and licences are in [docs/LOCAL-MODELS.md](docs/LOCAL-MODELS.md).
- On-device OCR uses the proprietary Google ML Kit Text Recognition v2 bundled with the app; it runs locally and its terms are noted in [CREDITS.md](CREDITS.md).
- Cloud provider request shapes and key storage are in [docs/CLOUD-PROVIDERS.md](docs/CLOUD-PROVIDERS.md).
- The list of modifications from upstream Nestbox is in [docs/CHANGES-FROM-NESTBOX.md](docs/CHANGES-FROM-NESTBOX.md).
- Upstream project: [BrainCluster/nestbox](https://github.com/BrainCluster/nestbox).
