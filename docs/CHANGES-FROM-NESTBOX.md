# Changes from Nestbox

This document records how NestPilot differs from the upstream Nestbox code
base it was started from, as requested in
[BrainCluster/nestbox#35](https://github.com/BrainCluster/nestbox/issues/35).

## Upstream base

- Project: **Nestbox 0.7.0** — <https://github.com/BrainCluster/nestbox>
- Base commit: `5dc8d690a618d6a150c296583a3ff1a016429f6b`
  (`Release 0.7.0: Simplified Chinese, new builds of all seven ROMs`)
- Credit line used in the app drawer and documentation:
  **“Based on Nestbox by BrainCluster and contributors”**
- Licence: **GPL-3.0-or-later** (as agreed in issue #35)

## Kept from Nestbox

The virtual-phone engine and its supporting modules are retained: the
`runtime/`, `renderer/`, `guest/`, `guest-display/`, `guest-net/`,
`guest-net-stubs/` and `third_party/` directories and the inherited
activities/services in `app` (`VmService*`, `DisplayActivity`,
`MainActivity`, `SettingsActivity`, etc.). The upstream README is kept as
[README.nestbox.md](../README.nestbox.md). Library code such as `Library.kt`,
`VmClient.kt`, `Vm.kt`, `VmSlots.kt` and `VmStateMachine.kt` is unchanged.

## Modified inherited files

| File | Change |
| --- | --- |
| `app/build.gradle.kts` | `applicationId` is `org.nestpilot.app` (namespace stays `org.nestbox.app`); `versionCode` 1000, `versionName` `0.1.0-alpha.1`. The legacy `kotlinOptions` block was migrated to `compilerOptions` for Kotlin 2.4.0, and the official `com.google.ai.edge.litertlm:litertlm-android:0.21.0` runtime was added for local models. |
| `gradle/libs.versions.toml` | Kotlin plugin version raised from 2.2.20 to 2.4.0, required by the LiteRT-LM Kotlin metadata. |
| `app/src/main/AndroidManifest.xml` | Added `.pilot.PilotActivity` as the MAIN/LAUNCHER activity with `adjustResize`; `MainActivity` no longer has a launcher filter and is not exported. It remains an in-app compatibility screen. |
| `app/src/main/res/values/strings.xml`, `values-zh/strings.xml` | `app_name` is `NestPilot`. |
| `app/src/main/res/drawable/ic_launcher_background.xml`, `ic_launcher_foreground.xml`, `ic_launcher_monochrome.xml` | Replaced the Nestbox launcher icon with the NestPilot mark (two overlapping virtual-phone windows). |
| `app/src/main/java/org/nestbox/app/Updates.kt` | `REPO` now points at `tuke-code/nestpilot` so the inherited update check does not offer upstream Nestbox APKs as NestPilot updates. `ROM_REPO`/`ROM_URL` stay on `BrainCluster/nestbox`, so official ROM downloads keep working until NestPilot publishes its own releases. |
| `app/src/main/java/org/nestbox/app/RomCatalog.kt` | ROM download URLs use `Updates.ROM_REPO` (the upstream release page), keeping them separate from the project's own app-update repository. |
| `app/src/test/java/org/nestbox/app/UpdatesTest.kt` | The update-check test now expects the NestPilot repository URL used by `Updates.REPO`; ROM URL tests continue to expect the upstream BrainCluster/nestbox release page. |
| `app/src/main/java/org/nestbox/app/DisplayActivity.kt` | `showHome()` returns to `PilotActivity` instead of the legacy `MainActivity`, so “back to home” from a virtual phone's display lands in the NestPilot UI. The legacy manager remains reachable from the drawer. |
| `.github/workflows/ci.yml`, `.github/workflows/release.yml` | Removed the upstream release/CI workflows for this first preview. The upstream release pipeline is specific to Nestbox's signing and release process; NestPilot will add its own CI. |
| `README.md` | Replaced with the NestPilot README; the upstream README was renamed to `README.nestbox.md`. |

## New files

All new source files carry `SPDX-License-Identifier: GPL-3.0-or-later` and
say they are part of the separate NestPilot project based on Nestbox.

| File | Purpose |
| --- | --- |
| `app/src/main/java/org/nestbox/app/pilot/PilotActivity.kt` | New launcher activity; edge-to-edge light system bars; binds the inherited `VmClient`. |
| `PilotRoot.kt` | In-memory navigation, runtime state bridge (`VmClient`, `Library`), model state, drawer, first-run flag, VM picker, and the local-model trial route. |
| `PilotTheme.kt` | NestPilot light palette and typography. |
| `PilotIcons.kt` | Line icon set used by the new screens (generated from the design's SVG paths). |
| `PilotData.kt` | App state: real local-model download manager (mirror fallback, Range resume, SHA-256 verification, persistent files/default), cloud endpoints, defaults and demo messages. |
| `LocalModelCatalog.kt` | Public Hugging Face LiteRT-LM model catalogue with pinned revisions, file sizes, SHA-256 digests and licences. |
| `LocalLiteRtRunner.kt` | Official LiteRT-LM CPU trial runner for installed `.litertlm` files; single short text prompt, native engine released afterwards. |
| `PilotLocalModelRun.kt` | New on-device trial screen reachable from an installed model's play button. |
| `PilotComponents.kt` | Shared cards, pills, inputs, switches, progress bars and brand mark. |
| `PilotChatScreens.kt` | Chat home and the task-running preview, including mid-task instructions and the stop overlay. |
| `PilotOnboarding.kt` | Skippable three-page onboarding and the preparation checklist. |
| `PilotModelScreens.kt` | Local model page with real download/verify/error states and a trial entry, cloud endpoint list and add/edit cloud endpoint screen. |
| `OpenAiModelList.kt` | Real `GET {baseUrl}/models` client for OpenAI-compatible endpoints, JSON parsing and friendly error mapping. |
| `PilotVmScreens.kt` | Real virtual-phone management (list/create/start/stop/open/delete) and ROM management (list/import/download/delete), plus the chat VM picker. |
| `app/src/test/java/org/nestbox/app/pilot/OpenAiModelListTest.kt` | JVM tests for URL normalisation, JSON parsing and a one-shot local HTTP server verifying the Bearer header and error reporting. |
| `app/src/test/java/org/nestbox/app/pilot/LocalModelCatalogTest.kt` | JVM tests for catalogue uniqueness, HTTPS pinned revisions, digest/size invariants and real-byte progress. |
| `docs/LOCAL-MODELS.md` | Public model sources, pinned revisions, sizes, SHA-256 digests, licences and download/trial behaviour. |
| `licenses/Apache-2.0.txt` | Apache-2.0 licence text for the bundled LiteRT-LM runtime and public Gemma 4/Qwen2.5 models. |

## Behaviour of the new UI

### Onboarding and preparation

On first launch the app shows three onboarding pages (what NestPilot does,
preparing a virtual phone, picking a model). **跳过** goes straight to chat.
**开始准备** opens a checklist: a running virtual phone is required before
**进入对话** becomes enabled; the model step is shown with the current
default model. The flow is skippable at every point. A “新手引导” entry in
the drawer replays the onboarding.

### Virtual phones and ROMs (real Nestbox runtime)

- `PilotActivity` calls `VmClient.bind(this)`.
- Virtual-phone lists come from `Library.containers(filesDir)`; ROM lists from
  `Library.roms(filesDir)`; statuses from `VmClient.slots`; long jobs from
  `VmClient.job`.
- Creating a container calls `VmClient.createContainer`; starting calls
  `VmClient.start`; stopping calls `VmClient.stop`; deleting calls
  `VmClient.deleteContainer`; opening a display uses
  `DisplayActivity.intent`. Running VMs cannot be deleted; the UI explains
  this and asks for confirmation before deletion.
- ROM management calls `VmClient.importRom` for a file picked through the
  system document picker, `VmClient.downloadRom` for official ROM URLs from
  the BrainCluster/nestbox release page, and `VmClient.deleteRom`.
- Job progress and failure messages are shown from `VmClient.job`.
- The destination list is refreshed when a job state changes. The new app has
  its own data directory and therefore starts empty; ROMs and virtual phones
  from an existing Nestbox installation are not copied.

### Chat and task preview

- The chat target chip lists real virtual phones. When the selected VM is
  stopped, sending a task calls `VmClient.start` first. “自己操作” opens the
  real display, starting the VM first when needed.
- **The task thread itself is still demonstration data.** The progress card,
  sentences, paused/stopped states and assistant replies are seeded in the
  UI; no AI model is invoked and no taps are performed inside the guest yet.

### Models

- Local models are downloaded as single `.litertlm` files from the public
  Hugging Face repositories listed in `docs/LOCAL-MODELS.md`. Each entry is
  pinned to a revision, byte size and SHA-256 digest. Directories are the
  app-private `files/models`. A `.part` file is kept on pause or process death
  and resumed with an HTTP Range request.
- A file becomes an installed model only after its size and SHA-256 digest
  match the catalogue. Installed files, the selected local default, the
  Wi-Fi-only setting and the local-only setting persist across restarts.
- The local-only switch cannot be enabled before at least one local model is
  installed. The UI explains why if the user tries.
- The **试运行** button opens `PilotLocalModelRun` and uses the unmodified
  official LiteRT-LM 0.21.0 Android runtime on the CPU backend to send one
  short text prompt and show the returned text. The trial screen is separate
  from chat/task execution, reloads the model per run, and closes the engine
  after generation or cancellation.
- Cloud endpoints added through the “+” screen are real:
  `OpenAiModelList.fetch` calls the user's base URL + `/models` with its API
  key, and the returned IDs populate an inline searchable selector. Saving
  re-fetches the list, verifies the chosen model is still present, and stores
  the endpoint in memory.
- API keys are held in memory only. They are not written to disk or logs.
- Capability probing for tool calling / image understanding is not
  implemented; the UI says so on the configuration screen.
- Anthropic and Gemini template rows remain placeholders ("即将支持").

## Known limitations of the preview

- No real assistant task execution, and no model call for acting on the
  virtual phone yet. The local-model trial is a separate text smoke test, not
  the chat/task executor.
- Local downloads are in-process (no WorkManager/foreground service), so a
  download pauses if the app process is killed and resumes from its `.part`
  file when restarted. The trial uses only the CPU backend and text input;
  image/audio input, tool calling and tool/vision capability probing are not
  exposed yet.
- Local model files/default/Wi-Fi/local-only settings persist; cloud
  endpoints, cloud API keys, tasks and onboarding checklist state remain in
  memory only (the onboarding-seen flag and upstream settings use
  preferences).
- No encrypted API-key persistence yet.
- Signed official ROM downloads/imports are supported in the new UI; the
  unsigned-ROM confirmation flow exists only in the inherited manager.
- When a ROM import is unsigned, the new ROM screen reports the job's pending
  confirmation state but does not offer a “continue unsigned” button yet.
- The inherited Nestbox manager is available through “Nestbox 兼容管理” in
  the drawer; its own “Check for updates” now checks this repository. There
  are no NestPilot releases yet, so that check may report nothing to update;
  use the new ROM management for official ROM downloads.
