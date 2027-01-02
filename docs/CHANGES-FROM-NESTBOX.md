# Changes from Nestbox

This document records how NestPilot differs from the upstream Nestbox code
base it was started from, as requested in
[BrainCluster/nestbox#35](https://github.com/BrainCluster/nestbox/issues/35).

## Upstream base

- Project: **Nestbox 0.7.1** — <https://github.com/BrainCluster/nestbox>
- Base commit: `ecde4c09891976db539dd98f9cc45b49f4053cc0`
  (`Release 0.7.1: smoother Android 9 to 13`, tag `v0.7.1`)
- Credit line used in the app drawer and documentation:
  **“Based on Nestbox by BrainCluster and contributors”**
- Licence: **GPL-3.0-or-later** (as agreed in issue #35)
- Merged into NestPilot main by merge commit
  `1a34242a053c5362f35a4b7c2a8abec01fb61a4f` (parents: NestPilot
  `8546ae7…` and upstream `ecde4c0…`). The only conflict was the release
  version block in `app/build.gradle.kts`; NestPilot keeps its own
  NestPilot identity (now `versionCode = 10001` / `versionName = "1.0.1"`).
- Latest upstream sync: merge commit `bd0e258` merges upstream main through
  `fe42e1c` (tag `v0.7.3`: `Release 0.7.3: new Android 11 to 13 phones start
  again`, including the v0.7.2 runtime/guest changes). It brings the runtime,
  renderer, guest and `guest-location` changes from 0.7.2/0.7.3. It deliberately
  does **not** take upstream's in-app self-updater (`AppUpdate.kt`), the
  check-on-open setting/UI in the legacy `HomeScreen`/`MainActivity`/`Updates`,
  the APK-install permission/file-provider manifest additions, their strings or
  their tests. Jiqiao keeps its own explicit release check, fallback feed,
  package name and release channel. The previous upstream sync was merge
  commit `671775f` through `b17097e`; Jiqiao's notification home entry in
  `VmService.kt` remains preserved.

### What Nestbox 0.7.1 adds

- `runtime/nb-shim/src/gfpipe.rs`: the graphics pipe ignores `O_NONBLOCK`.
  Android 11–13 guests no longer spin waiting for the renderer, removing the
  roughly once-per-second stalls. This is an app-runtime fix (it applies after
  restarting an existing virtual phone) and ships in the updated native
  runtime libraries.
- Android 9, 11, 12 and 13 composer frame-time fixes
  (`guest/patches/device_goldfish/hwcvsync.py`,
  `guest/patches/frameworks_native/keeplistening.py`,
  `guest/patches/frameworks_native/vsync.py`, guest `build.sh` and the
  Android 9 `BoardConfig.mk`). Together with the pipe fix, late frames in the
  animation test drop from about one a second to none.
- Upstream publishes rebuilt Android 9, 11, 12 and 13 ROMs in the `v0.7.1`
  release; Android 4.4, 5.1 and 7.1 ROMs are unchanged from 0.7.0. NestPilot's
  ROM screen downloads from `BrainCluster/nestbox` `releases/latest/download`,
  so newly downloaded ROMs pick up these builds. Existing virtual phones keep
  their original ROM build and must be recreated to receive the guest-side
  composer fix.
- Upstream docs (`docs/releases/0.7.1.md` and the display/ROM/release specs)
  and the upstream version bump were merged unchanged apart from the version
  conflict resolution above.
- `app/src/main/jniLibs/` is ignored by Git. Local quick-build runtime
  libraries were refreshed from the official `v0.7.1` APK (SHA-256 verified);
  a full `python tools/nb.py build` from this merged source produces the same
  0.7.1 native runtime. Source-only `./gradlew` builds with stale 0.7.0
  libraries do not include the pipe fix.

### Upstream sync after 0.7.1 (through `b17097e`)

Upstream main gained three commits on 2026-12-31 that are not yet part of an
upstream release tag:

- **`5c24895` — graphics memory leaks, ES 3 calls on ES 2, and app fixes for
  Android 9 to 13.** Renderer color-buffer references, window/context and
  file-descriptor leaks, uniform-block/vertex-array handling on ES 2, and
  guest-process diagnostics; runtime fixes for `sigaltstack`, and
  `/proc/net/xt_qtaguid` on Android 6–9, plus stopping leftover guest
  processes at boot;
  Android 9 context cleanup (`deadcontext.py`); split-APK permission support
  in `gametest.py`.
- **`32d64e3` — OpenGL ES 3 for Android 9 to 13; Android 11 redraws, shared
  folders.** The renderer exposes ES 3 calls from API 28 when the host driver
  can make an ES 3 context (no program binaries); Android 11 partial software
  redraw, 16-bit readback, vertex-array and related fixes; `/storage/emulated/<n>`
  paths for shared storage; cleanup of folders left by uninstalled apps;
  netlink dump fixes; `hostmap.py` for Android 12/13 buffer copies.
- **`b17097e` — stopping apps for real, idle CPU use on Android 11, ES 3 buffer
  copies.** Process-group stopping via `cgroup.procs` (all processes end and
  folders are removed); Android 11 camera/radio/JDWP and idle-CPU fixes;
  Android 12/13 sensor first readings and logcat service restarts; buffer
  copies and partial reads; Android 11 32-bit partial redraws; tests for
  cgroups, ES 3 and camera emulation.

The existing official ROMs remain the `v0.7.1` builds. Some guest-side fixes
in this sync (`deadcontext.py`, `hostmap.py`, and rebuilt `guest/` changes)
only take effect once upstream publishes rebuilt ROMs; the app keeps
downloading the latest official ROMs from `BrainCluster/nestbox`. Host
renderer/runtime changes are part of the merged source and CI-built native
libraries.

### Jiqiao 1.0.2 (phone update, no GitHub release)

`main` bumps the app to `versionName = "1.0.2"` / `versionCode = 10002` for a
debug APK installed on the test phone. It packages the merged native runtime
from CI run `53092950780` built from merge commit `671775f`: the Rust
programs, `nb-a32`, tinyalsa, SwiftShader and ANGLE libraries come from that
run, while the Gradle-built LiteRT, conscrypt, spake2, AndroidX and renderer
libraries are compiled locally from the same merged source. The official
GitHub release remains `v1.0.1`; no `v1.0.2` tag or release is created.

### Jiqiao 1.0.3 (conversation and task persistence)

`main` bumps the app to `versionName = "1.0.3"` / `versionCode = 10003` for
the phone build. The official GitHub release remains `v1.0.1`; no `v1.0.3` tag
or release is created.

- `ChatHistoryStore.kt` saves a versioned JSON document in the app's private
  files directory after every chat change and task-progress change. Writes go
  to a temporary sibling and are renamed atomically. A file that cannot be
  parsed is archived as `pilot_chat.unreadable-*.json` instead of overwritten.
- Conversations, branches, messages, reply metrics, text attachments, image
  attachment file names, the active conversation, the selected phone target
  and the resumable task checkpoint are persisted. When the history loads
  cleanly, images no longer referenced by any saved message are removed from
  the private attachment directory.
- An in-flight reply is recovered as an interrupted reply with an error notice;
  it is never left spinning. If a phone task was running, its last persisted
  plan, step, completed-action count and last completed action become the
  checkpoint. The app does not execute or replay any phone action on startup.
  The checkpoint is reusable only in the same conversation with the same
  target after an exact “继续”/“Continue” command.
- The resume instruction now includes how many phone actions finished and the
  most recent completed action, and tells the model to call `read_screen`
  before deciding what remains. The app itself never replays an action; the
  completed-action record gives the model evidence to avoid repeating work
  when the virtual phone is still where it left it.
- Deleting or regenerating the reply that owns a checkpoint clears that
  checkpoint. Branches copy messages and attachments by reference without
  moving the checkpoint into the branch.
- Verification on the SM-F926N: a real Gemma 4 E4B reply and its metrics
  survived `am force-stop` and relaunch. A three-step task was force-stopped
  after `打开设置` returned: the restored thread showed the interrupted notice,
  the checkpoint held the plan and `completedActions = 1` with last action
  `正在操作虚拟手机：打开设置栏目`. After `continue`, the resumed run called
  `read_screen`, updated the plan to step 2 and reopened Settings; the local
  model then returned an empty final reply, which
  was shown as an error and kept the checkpoint at step 2. The checkpoint was
  not lost. `ChatHistoryStoreTest` passed on the device; the JVM suite has
  224 passing tests.

### Jiqiao 1.0.4 (conversation management)

`main` bumps the app to `versionName = "1.0.4"` / `versionCode = 10004` for the
phone build. The official GitHub release remains `v1.0.1`; no `v1.0.4` tag or
release is created.

- The conversation branch sheet now has a delete control on every saved
  conversation, plus **导出全部对话** (export all) and **清空全部对话** (clear
  all). Delete and clear are behind explicit confirmation dialogs.
- `PilotAppState.deleteConversation` removes one archived conversation without
  touching the active thread, or turns an active delete into a fresh empty
  thread. `clearAllConversations` removes every conversation and branch. Both
  drop the stored task checkpoint only when it belongs to removed history, save
  atomically, and then prune image files no longer referenced by any remaining
  conversation. Unsent composer attachment paths are passed in and kept.
  If the save fails, image pruning is skipped.
- Export is `ChatHistoryExport.markdown`: all conversations in newest-first
  order, the active marker, message text, attachment names and text-file
  contents as fenced blocks, reply metrics, translated system/error copy, and
  the unfinished checkpoint. It never writes absolute private paths or image
  bytes. Labels follow the app language. The UI generates a timestamped
  `jiqiao-chats-YYYYMMDD-HHmmss.md` through
  `ActivityResultContracts.CreateDocument("text/markdown")`; cancelling the
  picker leaves history untouched.
- Branch-sheet mutations are also covered by the new device test
  `ConversationManagementTest`: deleting an archived thread removes only its
  checkpoint and image, deleting the active thread clears the view and starts
  empty, clearing all removes both threads/checkpoint/images, and a draft
  image survives every operation. JVM export tests cover Chinese/English
  labels, code fences, metrics, checkpoints and absence of private paths.
- Verification on the SM-F926N: the branch sheet showed both saved test
  conversations with delete controls and the export/clear footer. Exporting
  created `Download/jiqiao-chats-20270101-172723.md`; its content contained
  both conversations and the unfinished checkpoint. Deleting the inactive
  thread left one active conversation and its checkpoint; clearing all left
  `conversations = 0`, no checkpoint and the welcome screen. The JVM suite has
  228 passing tests and `ConversationManagementTest` (2 tests) plus the
  existing `ChatHistoryStoreTest`, language and task-card device tests passed.

### Jiqiao 1.0.5 (task reliability, safety log and streaming)

`main` bumps the app to `versionName = "1.0.5"` / `versionCode = 10005` for the
phone build. The official GitHub release remains `v1.0.1`; no `v1.0.5` tag or
release is created.

- **Task guard** (`PhoneTaskGuard.kt`): each UI-changing phone action is
  bracketed by best-effort accessibility screen snapshots. The result carries
  `verified` and `screen_changed`; a successful but unchanged screen adds a
  warning note. Three successful UI actions with no visible change, three
  failures of the same call, or a fifth identical tracked call pause the task
  with a deterministic `PhoneTaskGuardException` instead of looping. The guard
  is shared by both local and cloud agents through `AgentToolExecutor`.
- **Paused checkpoint card**: after a reply ends with a checkpoint, the chat
  shows `PausedPhoneTaskCard` with the saved plan, current step, completed
  action count and last completed action. The direct `continuePhoneTask`
  button sends the same “继续” through the existing resume path and requires
  the same conversation and virtual phone target. The card is not shown while
  a reply is still running.
- **Empty replies** from `LocalChat` or the cloud agent are retried once
  automatically, resetting the message bubble and first-token metric. A second
  empty result becomes a clear error and keeps any task checkpoint.
- **Action log**: `PhoneActionJournal` records every phone tool (including
  failures and budget refusals) with tool name, human label, argument summary
  (input text is masked), outcome, verification state and short before/after
  screen previews. Entries are attached to the assistant message, persisted
  in `pilot_chat.json`, exported as text in Markdown and shown in the
  `手机操作记录` bottom sheet via the reply’s **操作记录** button.
- **Broader confirmations** (`PhoneActionRisk.kt`): in addition to payment
  detection, risky labels/pages cover delete/clear/uninstall, send/publish,
  call/dial, login/register/bind, allow/grant permission and
  password/two-factor/app-lock/developer-option actions. Confirm/save buttons
  and raw coordinate taps on those pages inherit the page risk. Confirmation
  requests carry a category code; the dialog shows a localized risk tag and
  payment wording stays compatible. `VirtualPhone.tapText`, `tap` and Enter on
  sensitive pages use the gate; denial returns before any tap/key injection.
- **Streaming replies**: LiteRT-LM `sendMessageStream` produces partial local
  replies; OpenAI-compatible Chat Completions uses SSE with synthetic
  non-streaming JSON accumulation for existing response/tool-call parsers,
  including tool-call delta assembly. The phone agent and plain OpenAI chat
  pass `onDelta` up to `PilotAppState`; pending bubbles show partial text and
  the first visible chunk timestamp is recorded. Other cloud protocols and
  relays without an event-stream content type fall back to complete replies.
  The composer’s send button becomes **停止生成** for every in-flight reply:
  local uses LiteRT `cancelProcess`, cloud HTTP connections are disconnected
  on coroutine cancellation, and a partial local reply is kept with the
  `（已停止生成）` marker. `cancelChatTask()` now serves plain text, not only
  phone tasks.
- **Verification on the SM-F926N (1.0.5 debug build)**: real Gemma 4 E4B text
  streamed (`1`…`40` in a single response), the Stop button interrupted a
  second run (partial 1…35 retained and persisted), and a three-step task
  paused after three unchanged swipes with seven action-log entries. The log
  sheet showed tool names, outcomes and before/after screen previews; the
  paused card showed step/plan/completed counts and a working **继续执行**.
  `PilotTaskResilienceUiTest` (3 tests), `VirtualPhoneRiskGateTest` (2 tests)
  and the OpenAI SSE cloud agent test passed on the device; the JVM suite has
  246 passing tests. The real-provider Anthropic/Gemini/OpenAI Responses
  streaming paths remain complete-response only and should be tested with
  credentials separately.

### Jiqiao 1.0.6 (templates, schedules, backup, system PiP and device identities)

`main` bumps the app to `versionName = "1.0.6"` / `versionCode = 10006` for the
phone build. The official GitHub release remains `v1.0.1`; no `v1.0.6` tag or
release is created.

- **Task templates and scheduled runs** (`PilotAutomation.kt`,
  `PilotAutomationScreens.kt`): prompts can be saved as named templates from
  the composer sheet or the **任务模板 / Task templates** page, inserted into
  the composer, or copied into a one-time/daily schedule for a chosen virtual
  phone. Templates and schedule records are JSON in a dedicated
  SharedPreferences file. AlarmManager schedules enabled tasks; an exact alarm
  is used when the user has allowed exact alarms, otherwise an inexact
  `setAndAllowWhileIdle` fallback is used and the UI warns that the run may be
  delayed. Alarms target `PilotActivity` through a
  `getActivity` PendingIntent (manifest `singleTop`). On launch, the pending
  schedule id makes `PilotRoot` switch to chat, start the target VM if needed,
  wait for any in-flight reply, create a new conversation and send the saved
  prompt with phone tools enabled. A one-time task is disabled after the
  attempt; a daily task gets its next occurrence. `ScheduleAlarmReceiver`
  re-arms enabled tasks after boot, time/zone changes and package updates.
  `syncScheduledTasks()` runs when the assistant resumes, picking up newly
  granted exact-alarm access. The app does not replay a missed one-time task.
- **Android system picture-in-picture** (`DisplayActivity`, `DisplayMenu`,
  `InPhonePanel`, manifest): the full virtual-phone display is resizeable and
  supports PiP. Leaving it for Home enters PiP with an aspect ratio matching
  the guest screen/rotation; the in-phone panel's **画中画 /
  Picture-in-picture** row calls the same path. The system menu/scrim,
  install-failure dialog and FPS overlay are hidden in PiP, while the guest
  keeps rendering and receiving no new overlay. Expanding returns to
  immersive fullscreen. The chat's separate draggable preview is unchanged.
- **Conversation search, rename and ZIP backup** (`ChatBackup.kt`,
  `PilotChatHome`, `PilotData`): the conversation sheet has a title/message
  search field and per-thread rename. `backup.json` in a ZIP contains the full
  versioned chat snapshot (messages, metrics, action logs, attachments, target
  and a paused checkpoint) and `images/<file>` entries for referenced images.
  Import validates the archive with bounded entry counts/sizes, rejects path
  traversal/unknown entries, unpacks into a private cache staging directory,
  and copies images under fresh `imported_<uuid>.jpg` names before touching
  live state. **合并导入 / Merge** renumbers imported conversations/messages
  and makes titles unique; **覆盖恢复 / Replace all** replaces conversations
  and checkpoints. Markdown transcripts are still not importable; Markdown
  export is still text-only.
- **Release check** (`Updates.kt`, `PilotUpdateDialog.kt`): the drawer asks
  GitHub for the latest release and shows current/latest versions, ROM build
  updates when available, and a link to the release page; it never downloads
  automatically. Requests now send a `Jiqiao/<version>` User-Agent. When the
  unauthenticated GitHub API answers 403/429, the public
  `releases.atom` feed supplies the newest tag and release page and the result
  is marked `romsChecked = false`, so the Pilot dialog says ROM updates were
  not checked.
- **Device identity profiles** (`DeviceProfiles.kt`, `Library.Settings`,
  `VmService`, `SettingsScreen`, VM card): Nestbox's original manifest plus
  one of three Android 13 identities (Samsung Galaxy Note20 / One UI 5.1,
  Xiaomi 12X / HyperOS 1.0.10.0, OnePlus 8 / ColorOS 13.1) can be selected in
  each virtual phone's settings. The first spoof selection saves the untouched
  `rom.json` as `rom.base.json`; every start rebuilds `rom.json` from that base
  with only the selected profile added to `boot_props`, so switching profiles
  cannot leave properties from the previous one. **Nestbox default** restores
  the base. Library settings persist `deviceProfile` in `container.json` and
  the VM card shows the selected label; a settings icon on each VM card opens
  the settings activity. Reference values are adapted from public property
  dumps in [getActivity/AndroidSystemPropertyCollect](https://github.com/getActivity/AndroidSystemPropertyCollect)
  (Apache-2.0; credited in `CREDITS.md`). The runtime only accepts ASCII
  graphic property values up to 91 bytes, so source values containing spaces
  (`ro.build.description`, `ro.build.date`, some Xiaomi fields) were omitted
  or shortened. Only model/brand/device/product/build/fingerprint/serial/SoC
  properties are changed; hardware, CPU ABI, bootloader, qemu/kernel and
  emulator properties are not, and no Play Integrity or anti-cheat bypass is
  claimed.
- **Verification**: the JVM suite has 257 passing tests, including new
  `DeviceProfilesTest`, `AutomationCodecTest`, `ChatBackupTest` and update
  fallback tests. The SM-F926N was tested with the installed 1.0.6 debug build:
  Samsung and Xiaomi profiles produced the expected guest `getprop` values and
  **Nestbox default** restored the original model/fingerprint; a one-time
  template scheduled for 21:55 launched the app from the background at
  exactly 21:55:00, started a fresh conversation and began the phone task; a
  real conversation was renamed, searched, exported to a ZIP, merged and then
  restored over the current history; the full display entered Android system
  PiP on Home and expanded back; and the update check succeeded after the
  public Atom fallback was added (the unauthenticated API separately returned
  HTTP 403 rate-limit on the development network, and the fallback unit test
  covers that path). Device checks `ChatBackupStateTest`,
  `ConversationManagementTest`, `ChatHistoryStoreTest`,
  `PilotTaskResilienceUiTest`, `VirtualPhoneRiskGateTest`,
  `PilotLanguageUiTest`, `BrandingIdentityTest`, `AppLanguageTest`,
  `ScreenHostTest`, `PilotVmPickerPowerTest`, `PilotAgentTaskHudTest`,
  `PilotChatVmPowerTest`, `UpdatesCheckTest` and the streaming cloud-agent
  E2E check passed. `SettingsTest` (run in English) passes after adding the
  missing scroll to its clipboard step; `DisplayMenuTest` passes in English.

### Jiqiao 1.0.7 (Nestbox 0.7.3 runtime/guest sync)

`main` bumps the app to `versionName = "1.0.7"` / `versionCode = 10007` for the
phone build. The official GitHub release remains `v1.0.1`; no `v1.0.7` tag or
release is created.

- **Upstream merge** (`bd0e258`) brings the runtime, renderer, guest and build
  changes from upstream `v0.7.2` and `v0.7.3` (`fe42e1c`):
  - OpenGL ES 3 on Android 9–13 when the phone driver supports it; graphics
    memory is returned when apps stop or the screen turns off; background
    processes of a stopped app are actually killed.
  - Android 11 idle-CPU fixes and partial-redraw fixes; Android 9 screen-off
    EGL leak and pending-surface fixes; misaligned 32-bit access handling;
    an idle `adbd` stub so the image's first-boot setup does not crash
    system_server on Android 11–13; USB debugging off.
  - A `guest-location` network provider and stub classes, packaged as
    `NestboxLocation.apk`, and the host GPS bridge changes for network
    positions, speed, bearing and satellites.
  - Guest build patches (`pendingsurface.py`, `satellites.py`), updated
    upstream specs (`gps.md`, `syscalls.md`, `release.md`), upstream release
    notes for 0.7.2/0.7.3, and the updated `VmJobsTest` first-boot check.
- **Deliberately not merged:** upstream's in-app self-updater
  (`AppUpdate.kt` and its tests), the check-on-open setting/UI
  (`HomeScreen`, `MainActivity`, `Updates` changes), and the APK install
  manifest permission/FileProvider and update strings. Jiqiao keeps its own
  package, release channel, explicit check-updates UI and Atom fallback.
  `git grep` finds no `AppUpdate`/`REQUEST_INSTALL_PACKAGES`/`app_update`
  references in the app source or APK, and the merged runtime/guest source
  matches upstream v0.7.3 (only Jiqiao's uiautomator helper remains different).
- **Android images:** upstream v0.7.3 publishes rebuilt Android 9, 12 and 13
  ROMs (`2026.12.31.1545`, `2026.12.31.1838`, `2026.12.31.1940`); the Android
  11 ROM stays at `2026.12.30.1613` and 4.4/5.1/7.1 are unchanged. Existing
  virtual phones keep their original build; host fixes apply after updating
  the app and restarting them, while guest-side fixes need a new virtual
  phone from a newer ROM.
- **Verification:** the JVM suite has 257 passing tests. On the SM-F926N with
  the 1.0.7 debug build, the new Android 13 ROM (`2026.12.31.1940`, signature
  verified) and a fresh `Android 13 (Nestbox)` virtual phone (1080×1920,
  420 dpi) were created after deleting the previous Android 13 phone and ROM.
  The new phone booted in Android 13 with guest fingerprint
  `Nestbox/nbox13_arm64/nbox13_arm64:13/TQ3A.230805.001.S2/eng.build.20261231.194111:userdebug/test-keys`
  and `sys.boot_completed=1`; `VmJobsTest#createBootDelete` passed, including
  its system_server stability and device-provisioned first-boot assertions.
  Device checks `PilotTaskResilienceUiTest`, `VirtualPhoneRiskGateTest`,
  `PilotLanguageUiTest`, `BrandingIdentityTest`, `AppLanguageTest`,
  `ScreenHostTest`, `PilotVmPickerPowerTest`, `PilotAgentTaskHudTest`,
  `PilotChatVmPowerTest`, `ConversationManagementTest`,
  `ChatHistoryStoreTest`, `ChatBackupStateTest`, `UpdatesCheckTest`, the
  cloud streaming E2E check, and English-locale `SettingsTest` /
  `DisplayMenuTest` all passed.
- **Local native provenance:** for local on-phone verification, the native
  runtime libraries came from the SHA-256-verified upstream `v0.7.3` APK
  (`fedd56d2…57adbc`), because this Windows checkout lacks the
  `dynarmic`/`ext-boost` submodule sources and cached SwiftShader/ANGLE
  build trees needed by `tools/nb.py build`. The merged Rust/guest source is
  unchanged from upstream outside Jiqiao's helper tools; CI's `CI / apk`
  rebuilds it from source.

### Jiqiao 1.0.8 (effective device identity viewer)

`main` bumps the app to `versionName = "1.0.8"` / `versionCode = 10008` for the
phone build. The official GitHub release remains `v1.0.1`; no `v1.0.8` tag or
release is created.

- **In-app identity verification** (`DeviceProfiles.kt`, `SettingsScreen.kt`):
  the virtual-phone settings page now has a **查看当前生效身份 / Show effective
  identity** button under the device profiles. When the virtual phone is
  running it launches `/system/bin/getprop` inside the guest through
  `GuestShell.run` on an IO dispatcher, parses `[key]: [value]` lines and shows
  a scrollable dialog with the live values of the Build-facing identity
  properties: model, brand, manufacturer, device, name, board, first API
  level, build fingerprint, display id, incremental, security patch, serial,
  SoC manufacturer/model and hardware. A failure (or a stopped VM) produces a
  clear message instead of stale values; the button is disabled while the VM
  is stopped. The panel notes that the saved profile applies at the next
  start, that hardware/CPU ABI/emulator flags are not spoofed, and that it is
  reading actual guest properties rather than echoing the selected profile.
- **Why Android Settings can still say “Nestbox phone”**: that subtitle is the
  saved `Settings.Global.DEVICE_NAME`, used by AOSP Android 13's
  `DeviceNamePreferenceController`; it is initialised from `Build.MODEL` on
  the guest's first boot and is not updated when the selected spoof profile
  changes. It is not `ro.product.model`. The viewer and its footnote explain
  this; the user can rename the device name inside the guest settings if
  desired. The new profile's primary Build values (`Build.MODEL`,
  `Build.BRAND`, `Build.MANUFACTURER`, `Build.FINGERPRINT`, etc.) are
  governed by `ro.product.model` and the other properties shown in the
  dialog, not by the device-name label.
- **Verification**: 258 JVM tests pass (added a getprop parser test). On the
  SM-F926N with the 1.0.8 debug build and the Samsung Galaxy Note20 profile,
  the viewer showed `SM-N9810` / `samsung` / `samsung` / `c1q` / `c1qzcx` /
  `samsung/c1qzcx/c1q:13/TP1A.220624.014/N9810ZCSDHYD1:user/release-keys` /
  `RFCN702N0TW`, plus `ro.hardware=ranchu`. `SettingsTest` (6 tests, run in
  English) still passes.

### Jiqiao 1.0.9 (sensor vendor labels)

`main` bumps the app to `versionName = "1.0.9"` / `versionCode = 10009` for the
phone build. The official GitHub release remains `v1.0.1`; no `v1.0.9` tag or
release is created.

- **Sensor vendor spoofing** (`DeviceProfiles.kt`): Android 13's sensor list
  showed `The Android Open Source Project` for the goldfish sensor HAL and
  `AOSP` for SensorService's fused sensors. For a non-default device profile,
  `DeviceProfiles.prepare` now edits only those two vendor-label strings,
  before `VmService` launches the supervisor:
  - `root/vendor/lib64/hw/android.hardware.sensors*.so`: the 31-byte
    `The Android Open Source Project` slot becomes the profile's sensor
    manufacturer; the replacement must fit the fixed slot.
  - `root/system/lib64/libsensorservice.so`: the 4-byte `AOSP` slot becomes a
    short fused-sensor vendor. The AOSP slot is only four bytes, so the
    profiles use `SEC`, `MI` and `1+` for Samsung, Xiaomi and OnePlus.
  - Originals are kept under `.device-base/sensor-vendor/` inside each
    container, outside the guest root. Every start restores the original
    bytes first and then applies the selected profile; **Nestbox default**
    restores the original AOSP labels. Unknown files, missing placeholder
    strings or over-long replacements are refused rather than guessed.
- **Scope**: only the vendor labels change. Sensor names (such as
  `Goldfish 3-axis Accelerometer`), capabilities, ranges and sensor data are
  untouched. This is tested against the nested Android 13 ROM layout; other
  ROM versions are patched only if the same sensor files and vendor strings
  are found. No sensor capability or ABI spoofing is claimed.
- **Verification**: 261 JVM tests pass, including checks that every profile's
  vendor labels fit their slots, byte-exact replacement/zero-fill tests, and
  file tests covering Samsung → Xiaomi → Nestbox default restoration.
  On the SM-F926N, a `dumpsys sensorservice` dump from the running Android 13
  guest after applying the Samsung profile showed the three physical sensors
  with `Samsung Electronics Co., Ltd.` and every fused SensorService sensor
  with `SEC`; no `AOSP` or `The Android Open Source Project` remained in the
  sensor list. The identity settings description now mentions sensor-vendor
  names.

### Jiqiao 1.0.10 (live installed-app rescan in the phone panel)

`main` bumps the app to `versionName = "1.0.10"` / `versionCode = 10010`.
The official GitHub release remains `v1.0.1`; no `v1.0.10` tag or release is
created.

- **Stale “Installed” after an in-guest uninstall** (`DisplayActivity.kt`,
  `InPhonePanel.kt`, `DisplayMenu.kt`): the Apps tab used to keep a set of
  packages that had been installed through the panel since the activity
  started, and never asked the guest again. Removing an app inside the
  virtual phone therefore left the panel showing **Installed** (disabled)
  until the activity/VM was restarted, while apps already in the guest were
  not marked on first use. Opening the Apps tab now calls
  `DisplayActivity.refreshInstalledApps`, which runs the guest's
  `pm list packages` through `GuestShell` on a background thread
  (`GuestPackages.installed`), and the tab has a **Refresh** button for
  another scan on demand. `pm list packages` is parsed by
  `GuestPackages.parse`, which ignores shell noise and accepts only
  `package:` lines.
- **State handling**: the menu state's `installedApps` is nullable so the
  panel can show **Checking…** until the first guest scan completes. Install
  buttons are disabled while a scan or another install is running. A scan
  result is applied only if no newer scan was requested; requests made
  during a scan coalesce into one follow-up scan, and a scan requested while
  an install is running is deferred until the install finishes. A successful
  install still adds its package immediately. A failed first scan becomes a
  known empty set, so **Refresh** can retry instead of leaving every row
  disabled forever.
- **Docs/tests**: the Apps bullet in `docs/specs/display-input.md` and the
  feature lists in both READMEs describe the live rescan; the app version
  and build number are 1.0.10 / 10010. JVM tests are 267 (new
  `GuestPackagesTest` and `InPhonePanelAppsTest` cover parsing and the
  Checking/Install/Installing/Installed transitions). On the SM-F926N running
  Android 14 with the 1.0.10 debug build and the Android 13 guest already
  running, the
  Apps tab was checked by installing `org.nestbox.app` (68.4 MB "Nestbox")
  from the panel: the button showed **已安装** and the guest listed
  `package:org.nestbox.app`. Uninstalling it inside the guest with
  `cmd package uninstall org.nestbox.app` returned `Success`; tapping
  **刷新** changed the row to **安装** without restarting the VM (the
  `libnb_run.so` VM process PID stayed 23865 throughout). The app was
  installed again from the same panel (**已安装**), then the panel was
  closed, the app uninstalled in the guest, and the panel reopened on the
  Apps tab: the automatic scan showed **安装** again without pressing
  **Refresh**. Searching `luna.music` showed the user's `汽水音乐` row as
  **安装**, matching the guest's empty `cmd package list packages
  com.luna.music` result. The temporary guest package and host test packages
  were removed after the check.

### Jiqiao 1.0.11 (deeper identity and build-label spoofing)

`main` bumps the app to `versionName = "1.0.11"` / `versionCode = 10011`.
The official GitHub release remains `v1.0.1`; no `v1.0.11` tag or release is
created.

- **Deeper identity spoofing** (`DeviceProfiles.kt`): the Android 13 guest
  still exposed `ro.build.description` and `ro.build.date`, per-partition
  `ro.product.*`/`ro.*.build.*` labels, `ro.build.characteristics=emulator`,
  `ro.debuggable=1` and `ro.adb.secure=0`, while the 1.0.6–1.0.10 profiles
  covered mostly manifest properties without spaces.
  - `Profile.props` now adds the build product/characteristics, debug and
    secure-adb flags, vendor security patch, `vendor_dlkm`/`odm_dlkm` product
    partitions, and per-partition build id, type, tags, incremental, date.utc
    and fingerprint for Android 13. All three profiles use a full-device
    fingerprint for the ODM/DLKM partitions and their existing product,
    system, system_ext and vendor fingerprints.
  - `Profile.textProps` carries values containing spaces. New
    `applyImageProperties` rewrites existing `key=value` lines in the Android
    13 `build.prop` files (system, system_ext, product, vendor, ODM,
    vendor_dlkm and ODM_dlkm), preserving comments, line endings and keys
    absent from a file. Originals live under `.device-base/image-props/`
    and are restored before every profile application and for **Nestbox
    default**. `patchPropertyText` has JVM tests for this.
  - `ro.bootloader` was tried as a boot property but Android init kept
    `unknown`; it was removed from the profiles and the view. `ro.hardware=ranchu`,
    `ro.hardware.egl=emulation`, `ro.kernel.qemu=1`, `ro.boot.qemu=1`,
    `ro.boot.selinux=permissive`, Goldfish HAL services and the emulator
    kernel command line remain untouched: they select the runtime's
    HALs, renderer and clipboard. No Play Integrity or anti-cheat bypass is
    claimed.
  - The effective identity viewer now includes `ro.build.description`,
    `ro.build.characteristics` and `ro.debuggable`; both settings strings say
    that hardware, CPU ABI and kernel/emulator markers still come from the
    image.
- **Verification**: 270 JVM tests pass, including profile/build-label checks,
  text-patch CRLF/comment/missing-key checks and a file-switch test for
  Samsung → Xiaomi → Nestbox default across all seven property files. On the
  SM-F926N (Android 14) with the Android 13 guest, `sys.boot_completed=1`;
  `getprop` reported
  `ro.build.description=c1qzcx-user 13 TP1A.220624.014 N9810ZCSDHYD1 release-keys`,
  `ro.build.date=Mon Apr 21 06:53:14 UTC 2025`, `ro.build.product=c1q`,
  `ro.build.characteristics=phone`, `ro.debuggable=0`, `ro.adb.secure=1`,
  and release-keys/user labels with samsung/SM-N9810/c1qzcx product and build
  properties on every patched partition. `ro.hardware=ranchu`,
  `ro.hardware.egl=emulation`, `ro.kernel.qemu=1`, `ro.boot.qemu=1` and
  `ro.boot.selinux=permissive` were still present.
- **Soda Music check**: the host's and guest's installed base APKs had the
  same SHA-256 (`c868cc23…a03f771`), version 22.3.0 and signing certificate
  set. Reinstalling in the guest with the host Galaxy Store installer
  (`cmd package install -r -i com.sec.android.app.samsungapps`) did not clear
  the unsafe-version page while the old app data remained. After the deeper
  identity spoofing, clearing that app's data (`cmd package clear
  com.luna.music`) removed the block page; the app reached its normal
  first-run “个人信息保护指引” privacy dialog. The consent button and login
  were not tested. The result shows the block was cached in app data in this
  case; a later server check could still block, and the app data had to be
  reset (it had never passed consent, so there was no account/login state).

### Jiqiao 1.0.12 (experimental QEMU, hardware and EGL label hardening)

`main` bumps the app to `versionName = "1.0.12"` / `versionCode = 10012`.
The official GitHub release remains `v1.0.1`; no `v1.0.12` tag or release is
created. These changes were requested as a step-by-step experiment. They keep
the Android 13 guest bootable but **do not make Soda Music pass its
unsafe-version block**.

- **QEMU flags**: every non-default profile sets `ro.boot.qemu=0` and
  `ro.kernel.qemu=0`. Android 13's `init.ranchu.rc` hard-codes
  `setprop ro.kernel.qemu 1` in `early-init`, so `hideQemuKernelProperty`
  rewrites that existing line to 0, with the original script backed up under
  `.device-base/image-props/`. `ro.boot.logcat=-bkernel` is also set because
  the runtime only adds `androidboot.logcat=-bkernel` automatically when it
  supplies `ro.boot.qemu` itself; without it `goldfish-logcat` restarted in a
  loop.
- **Hardware name**: profiles set `ro.hardware=qcom` (and the runtime derives
  `ro.boot.hardware=qcom`). The ranchu image still needs its hardware script
  and HWC module, so `applyImageProperties`:
  - rewrites `/vendor/etc/fstab.ranchu` to the runtime's harmless
    `tmpfs /mnt/nbox tmpfs defaults defaults` entry and redirects an init
    script's `/vendor/etc/fstab.${ro.hardware}` `swapon_all` to
    `fstab.ranchu`;
  - copies the already-patched `init.ranchu.rc` to `init.qcom.rc`, which
    Android 13 loads for `ro.hardware=qcom`;
  - copies `hwcomposer.ranchu.so` to `hwcomposer.qcom.so` so the HWC service
    can load when the hardware name is qcom.
  Files created by these copies are recorded under
  `.device-base/image-props-created/`; a future run removes them before
  applying a profile, and **Nestbox default** leaves the originals.
- **EGL name**: profiles set `ro.hardware.egl=adreno`. The image's
  `libEGL_emulation.so`, `libGLESv1_CM_emulation.so` and
  `libGLESv2_emulation.so` are copied to the matching `*_adreno.so` names and
  tracked in the same created-files directory.
- **SELinux not changed**: `ro.boot.selinux=enforcing` was attempted but
  Nestbox's supervisor rejected the manifest with
  “boot property ro.boot.selinux is set by Nestbox”; the guest did not start.
  Only that property was removed again. `ro.boot.selinux` remains
  `permissive`, and no runtime change was made.
- **Verification**: 272 JVM tests pass. On the SM-F926N/Android 14 with the
  Android 13 guest, each kept step was checked by restarting the VM:
  `sys.boot_completed=1` with both QEMU properties; `sys.boot_completed=1`
  with `ro.hardware=qcom` plus the two generated boot aliases;
  `sys.boot_completed=1` and a rendered home screen with
  `ro.hardware.egl=adreno` plus the EGL aliases. Final `getprop` showed
  `ro.boot.qemu=0`, `ro.kernel.qemu=0`, `ro.hardware=qcom`,
  `ro.boot.hardware=qcom`, `ro.hardware.egl=adreno`,
  `ro.hardware.vulkan=ranchu` and `ro.boot.selinux=permissive`.
  After clearing `com.luna.music` data again, accepting its privacy dialog,
  skipping onboarding and closing its login promotion, the app still showed
  “当前版本不安全，请在正规应用市场下载”. So these boot/hardware labels are
  not the sole cause either.
- **Trade-offs**: with `ro.boot.qemu=0`, Android 12+ clipboard sync (which
  checks that property for the host bridge) may stop working. Only HWC is
  aliased for `ro.hardware=qcom`; camera, fingerprint, Vulkan and other
  generic HAL lookups may be affected (Vulkan still reports ranchu). SELinux
  stays permissive and the Goldfish HAL services remain visible. The default
  profile restores the original property files and removes the created
  copies; the default profile's `ro.hardware` is still ranchu.
  **Resolved in 1.0.13**: the clipboard regression was reproduced and fixed
  with the narrow-window helper and camera-provider restart described below;
  the Android 13 camera and fingerprint providers were then verified working.

### Upstream Nestbox 0.7.4 merge (Android 14)

`main` merged upstream `v0.7.4` (`5d4f064`) as merge commit `197ccbb` on
2027-01-02. Jiqiao stays at `versionName = "1.0.12"` / `versionCode = 10012`;
this update does not bump the app version, create a tag, or create a
release.

- **Upstream content**: v0.7.4 carries the Android 14 guest and ROM support
  (`nbox-14-arm64`, API 34, 64-bit only) and the translated 32-bit guest
  start/app-opening speedups. The Android 9, 11, 12 and 13 ROM builds are
  unchanged from 0.7.3; the upstream in-app self-updater and check-on-open
  behavior remain intentionally excluded by Jiqiao.
- **Fork integration**: `PilotVmScreens.kt`'s custom official-ROM list now
  includes `nbox-14-arm64` ("Android 14"), so it can be downloaded from
  Jiqiao's ROM manager. `RomCatalog.kt` kept Jiqiao's `Updates.ROM_REPO`
  URL while taking upstream's Android 14 catalog entry. Version conflicts
  were resolved to 10012 / 1.0.12. `README.nestbox.md` was resynchronized
  with the upstream v0.7.4 README, and the README feature/limitations text
  and the about tagline now cover Android 14.
- **Native libraries**: the ignored local `jniLibs` were updated from the
  upstream v0.7.4 release APK (`SHA-256
  069174c9a33e6a2f4bf499f105d0ae62e5a73dc3d13efbd638c97fd82b54c87d`,
  matching the release's `SHA256SUMS`; signer certificate SHA-256
  `d77b90808cef71204e1a7a2d19588e32593fece0971d82d0b512bc7d6c182a43`).
  CI continues to rebuild the runtime from source.
- **Verification**: 271 JVM tests pass; `SettingsTest` (6),
  `DisplayMenuTest` (6) and `BrandingIdentityTest` (2) pass. The existing
  Android 13 virtual phone kept its data, booted after the update
  (`sys.boot_completed=1`) and still reported its configured qcom/adreno and
  zero-QEMU identity properties. Through Jiqiao's ROM manager, the Android 14
  ROM downloaded and installed as a 488 MB signed build
  (`2027.01.01.1413`). A new Android 14 virtual phone was created as
  `android-14-nestbox` at 1080×1920 / 420 dpi with the default Nestbox
  identity, started, and verified with `sys.boot_completed=1`,
  `ro.build.version.release=14`, `ro.build.version.sdk=34` and its
  `Nestbox/nbox14_arm64/nbox14_arm64:14/...` fingerprint. Its display opened
  and the in-phone panel reported Android 14 with engine 1.0.12; both virtual
  phones were running at the end of the check.

### Jiqiao 1.0.13 (Android 12+ clipboard bridge fix and Android 14 release)

`main` bumps the app to `versionName = "1.0.13"` / `versionCode = 10013`.
This is the first GitHub Release since `v1.0.1`; it rolls up the 1.0.2–1.0.12
work above, the upstream Nestbox 0.7.4 merge (Android 14) and the fix below.
User-facing notes are in `docs/releases/1.0.13.md`.

- **Regression reproduced**: AOSP Android 12+ `ClipboardService` creates its
  `EmulatorClipboardMonitor` only when `ro.boot.qemu` is 1 at class
  initialization. With the identity profiles setting that property to 0, the
  Android 13 spoofed VM's host clipboard sync failed: the host logged
  `NestboxClip: gave the guest 27 characters`, but Ctrl+V in a guest text
  field wrote nothing. The Android 14 default profile (`ro.boot.qemu=1`)
  pasted the host text correctly. The regression is in the profile's hidden
  QEMU flag, not in host clipboard code.
- **Attempts rejected**: a boot-time `ro.boot.qemu=1` followed by setting 0 at
  `sys.boot_completed` and restarting the camera provider fixed clipboard and
  camera, but testing showed that an app process still read
  `Build.IS_EMULATOR=true`: zygote preloads `android.os.Build` while the
  property is 1, and every app inherits that cached static field. The
  emulated camera provider also reported 0 cameras when it started during the
  1 window. A solution that trades the clipboard failure for an emulator flag
  in every app is not acceptable.
- **Fix**: profiles keep `ro.boot.qemu=0` at boot, so zygote, `Build` and the
  camera provider all initialize with the final value.
  - For non-default profiles on API 31+, `DeviceProfiles.applyImageProperties`
    adds this hook to the patched init script and installs a small arm64
    helper (mode 0755) at `/data/local/tmp/clipbridge`:
    `on property:sys.system_server.start_count=*` →
    `exec_background /data/local/tmp/clipbridge monitor`.
  - The helper waits for `system_server`, sets `ro.boot.qemu=1`, watches
    `/proc/<system_server>/task/*/comm` for the `ClipboardService` handler
    thread, restores `ro.boot.qemu=0`, and runs
    `setprop ctl.restart vendor.camera-provider-2-7-google`. The clipboard
    bridge is created before that handler thread starts; the camera provider
    is restarted after the property is back at 0. If the thread does not
    appear within 60 seconds, it restores 0 and exits with an error. If it
    starts after ClipboardService already exists, it leaves the property
    alone.
  - The helper writes the mapped bionic property area directly (the property
    service refuses to change any `ro.*` after boot), using bionic's seqlock,
    serial-length and dirty-backup protocol, and validates the property-area
    magic/version and `prop_info` name before writing. It is silent on
    success; errors go to stderr. This is the same low-level operation as
    Magisk's `resetprop`, but limited to `ro.boot.qemu` with `monitor`/`hide`
    modes.
  - Source is `app/src/main/cpp/clipbridge.c`. The `buildClipbridge` Gradle
    task compiles it from source using the pinned NDK clang as the
    `clipbridge` asset; `VmService` reads that asset and passes the bytes to
    `DeviceProfiles.prepare`. Every profile application removes the previous
    helper and installs the one it needs; **Nestbox default** leaves none.
    The helper/hook are not installed for API <31, where the original boot
    behavior (0, no helper) is retained.
  - `DeviceProfilesTest` adds Android 13 (API 33) and API 30 cases, the
    missing-helper fail-closed case, CRLF/idempotence for the init hook, and
    existing profile-switch/restore coverage. Debug `TestRunnerActivity`
    gained an optional `--ei slot N` for starting a second VM in a specific
    slot during this verification; it is not compiled into release builds.
- **Verification**: the JVM suite has 274 passing tests. On the SM-F926N
  (Android 14 host) with the debug APK:
  - Android 13 `android-13-nestbox`, Samsung Galaxy Note20 profile:
    booted with `sys.boot_completed=1`; the boot cmdline kept
    `androidboot.qemu=0`, the manifest kept `ro.boot.qemu=0` and
    `ro.kernel.qemu=0`, and the final `getprop` also returned 0 after the
    helper window. An app process logged `Build.IS_EMULATOR=false` and
    `SystemProperties.get(ro.boot.qemu)=0`. Host→guest paste wrote the full
    test string (`JIQIAO_MONITOR13_20270102C`); guest→host copy produced
    `NestboxClip: the guest copied 26 characters`. `dumpsys media.camera`
    reported 3 devices (2 normal/public); `dumpsys fingerprint` reported
    `Fingerprint21`, sensor 0 and 0 HAL deaths. `ro.hardware=qcom`,
    `ro.hardware.egl=adreno`, `ro.hardware.vulkan=ranchu` and the Goldfish
    services remained.
  - Android 14 `android-14-nestbox`, default profile: booted API 34 with
    `ro.boot.qemu=1`, `ro.kernel.qemu=1`, `ro.hardware=ranchu`; host→guest
    paste wrote `JIQIAO_A14_FINAL_20270102D`, and guest→host copy reported
    26 characters. `FingerprintProvider/default` was active with 0 HAL
    deaths. `dumpsys media.camera` reported 0 cameras; that is an upstream
    Android 14 image limitation (it has no camera HAL libraries), not an
    effect of these scripts or aliases. The default profile had no helper
    file and its original `init.ranchu.rc`.
  - `SettingsTest` (6), `DisplayMenuTest` (6) and `BrandingIdentityTest` (2)
    pass on the final debug build. Test apps, temporary files and screenshots
    were removed; both virtual phones were left running.
- **Release**: `v1.0.13` is tagged after `main` CI passes; the GitHub Actions
  release workflow builds the unsigned release, signs it with the Jiqiao key,
  publishes `jiqiao-1.0.13.apk` and `SHA256SUMS`, and uses
  `docs/releases/1.0.13.md`. Android 14 ROM support, including
  `nbox-14-arm64` in ROM management and the 489 MB ROM, ships publicly for
  the first time with this release.

### Unreleased after 1.0.13 (OCR fallback, run history and recorded workflows)

`versionName`/`versionCode` stay 1.0.13; no release is created for this
incremental work.

- **Screenshot OCR.** `read_screen` takes an optional `visual=true` parameter.
  Accessibility remains the default and is still tried first. When it returns
  no text elements, fails, or `visual=true` is passed, the phone agent captures
  the guest display with `/system/bin/screencap` and runs bundled, on-device
  ML Kit OCR (`com.google.mlkit:text-recognition-chinese:16.0.1`; the bundled
  model reads Chinese and mixed Latin text). OCR lines are cleaned, deduplicated
  and capped at 20 for the model, with tap-center coordinates. A visual read
  returns both `elements` (accessibility) and `visual_elements` (OCR); when
  accessibility is empty or failed, OCR lines become `elements`, with `ocr=true`
  and `elements_source=ocr`. The temporary PNG under the container's
  `/data/local/tmp` is deleted after recognition, and no screenshot is uploaded
  to a cloud service.
- **tap_text fallback.** When the accessibility tree has no matching label,
  `tap_text` takes a fresh screenshot and retries against OCR text. It uses the
  same risk confirmation path and reports `source=ocr` on success.
- **Guard and prompts.** `PhoneTaskGuard` includes `visual_elements` in the
  screen signature/preview and records `visual=true` in action arguments. The
  shared phone-agent system prompt and tool descriptions explain when to use
  `visual=true`. The in-app prototype copy (Chinese/English) now mentions local
  screenshot OCR.
- **Dependency and licence.** ML Kit Text Recognition v2 is proprietary Google
  software, not an open-source library. It is bundled in the APK and credited
  in `CREDITS.md` under Google's ML Kit and Google APIs terms. It runs locally;
  no screenshot is sent by this fallback to a cloud OCR service.
- **Tests and device verification (OCR).** The JVM suite had 280 passing tests,
  including new OCR cleanup/formatting/lookup tests and guard tests for visual
  elements. On the SM-F926N with the debug build:
  - A synthetic 1080x720 bitmap produced `设置 | WLAN 无线网络 | 保存 Save | 2027 01 02`
    (four lines).
  - A fake-accessibility + fake-OCR probe returned both element arrays from
    `read_screen(visual=true)` and `tap_text("截图按钮")` tapped (200,330) with
    `source=ocr`.
  - Android 14 `android-14-nestbox` Settings returned accessibility plus 14 OCR
    lines, including `Settings`, `Search settings`, `Network & internet`, `Apps`
    and `Battery`, with `ocr=true`.
  - Android 13 `android-13-nestbox` launcher returned three OCR lines (time,
    `Google`, `图库`) alongside accessibility labels.
  - Debug-only `TestProbeActivity` (not in release builds) carries the probes;
    both virtual phones were left running.
- **Run history.** `PilotAppState.startReply` creates a run record for each
  reply with a selected virtual phone, and workflow runs create their own
  records. Records keep title, prompt, source (chat, scheduled, workflow or
  continue), schedule/workflow IDs, conversation/assistant IDs, virtual phone,
  model label, status, start/finish times, action count, summary and error.
  `files/pilot_run_history.json` is written atomically and capped at 100
  newest runs. A run still marked running when the app next loads is repaired
  to interrupted. The drawer's **Run history** page shows entries, status tags,
  expandable details and failure screenshot previews, and supports deleting one
  entry or clearing all history. Deleting a record also deletes its screenshot.
  Chat exports and Markdown export do not include run-history screenshots; the
  run-history file is local to the app.
- **Failure screenshots.** `RunScreenshots` captures the guest with
  `/system/bin/screencap` into app-private `files/run_screenshots/<runId>.png`
  when a phone action reports failure or a chat/workflow run ends in an error.
  Capture runs on an IO scope with a short timeout and never blocks the agent
  loop; there is at most one screenshot per run. Screenshots remain in the
  private directory until the record is deleted or history is cleared. The
  debug `run-shot` probe and the simulated workflow failure verified capture,
  thumbnail and full-screen preview; clearing history verified that both the
  JSON record and PNG were removed. Run history and its screenshots are not
  part of the existing conversation backup ZIP.
- **Full-display bounds for dialog windows.** While verifying workflow playback,
  a coordinate tap on a Gallery "No Storage" dialog was refused because the
  accessibility dump described only the dialog window (for example 1024x511)
  while tool coordinates are in full guest-display space. `VirtualPhone.loadScreen`
  now overlays the container's configured display size, swapped for rotation
  1/3, via `orientedScreenSize`/`screenWithPhysicalDisplaySize` while keeping the
  parsed nodes. This fixed coordinate taps on dialogs for both manual
  workflows and agent `tap`; a dedicated JVM test covers a narrow dialog root
  becoming a 1080x1920 full screen.
- **Recorded action workflows.** `PilotWorkflows.kt` adds `WorkflowStep` (tool,
  JSON arguments, wait-before time), `TaskWorkflow` (name, steps, source,
  timestamps, recorded display size, start-from-home flag), validation/JSON
  codec, SharedPreferences storage, a gesture recorder, coordinate scaling and
  deterministic `WorkflowPlayback`. Supported steps are the normal phone tools
  plus the recorder's `swipe_gesture`; validation drops unsupported tools,
  invalid JSON and waits outside 0..15s. A workflow is capped at 80 steps and
  there can be 30 workflows. The **Action workflows** page lists, expands,
  renames, deletes and runs workflows against the current chat target VM.
- **Manual recording and playback.** The Workflows page's **Record actions**
  opens that phone's DisplayActivity with recording armed. Once the guest is
  ready, the app returns to home, then records single-finger taps, long
  presses, drags and supported system keys (Back, Home, Recents, Enter, Delete,
  volume/media) with timing between steps; multi-touch gestures are ignored.
  A translucent banner shows live step count and **Stop and save**; saving asks
  for a name and writes the workflow. Keyboard typing done on the guest's
  soft keyboard is stored as screen taps; text typed on a host physical
  keyboard is not recorded in this version. Playback returns the guest to
  home, scales tap/drag coordinates when the target display size differs,
  runs through `PhoneTools.execute` and the existing risk gate, records a
  run-history entry, and captures a failure screenshot on the first failed
  step. `VirtualPhone.swipePath` is used only for the recorded raw drag. The
  Workflows page shows progress and has a Stop action. Workflows currently
  run on the selected phone only (not automatically started) and one workflow
  can run at a time; starting a chat reply or scheduled run while a workflow is
  active is refused, and vice versa.
- **Device verification (run history and workflows).** On the SM-F926N debug
  build, `run-shot` saved a 1.1 MB guest PNG. A recorded four-step workflow
  (Gallery icon tap, dialog Cancel tap, an upward drag, then Back) was saved
  through the real DisplayActivity UI, including its 15s-capped timing, and
  replayed successfully on Android 14 (4/4 steps, success run record, 4
  actions after 25.2s). The first playback attempt failed at step 2 with the
  dialog-window bounds bug above; its failure screenshot was saved and viewed
  in the run-history UI, including the full-screen screenshot dialog. After
  the display-size fix the same workflow replayed successfully. Clearing run
  history removed the failure PNG and JSON entries; the test workflow was then
  deleted and the chat target restored to Android 13. The JVM suite now has
  293 passing tests, adding `RunHistoryTest`, `PilotWorkflowTest` and the
  dialog-bounds test; the two virtual phones were left running with the debug
  1.0.13 build installed. No version code/name or release tag was changed.

## Kept from Nestbox

The virtual-phone engine and its supporting modules are retained: the
`runtime/`, `renderer/`, `guest/`, `guest-display/`, `guest-net/`,
`guest-net-stubs/`, `guest-location/` and `third_party/` directories and the inherited
activities/services in `app` (`VmService*`, `DisplayActivity`,
`MainActivity`, `SettingsActivity`, etc.). The upstream README is kept as
[README.nestbox.md](../README.nestbox.md). Library code such as `Library.kt`,
`VmClient.kt`, `Vm.kt`, `VmSlots.kt` and `VmStateMachine.kt` is unchanged.

## Modified inherited files

| File | Change |
| --- | --- |
| `app/build.gradle.kts` | `applicationId` is `org.nestpilot.app` (namespace stays `org.nestbox.app`); the 1.0.13 release uses `versionCode` 10013, `versionName` `1.0.13`. The legacy `kotlinOptions` block was migrated to `compilerOptions` for Kotlin 2.4.0, and the official `com.google.ai.edge.litertlm:litertlm-android:0.21.0` runtime was added for local models. The `buildClipbridge` task compiles `app/src/main/cpp/clipbridge.c` for arm64 Android 12+ with the NDK clang and packages it as the `clipbridge` asset for `DeviceProfiles`. |
| `gradle/libs.versions.toml` | Kotlin plugin version raised from 2.2.20 to 2.4.0, required by the LiteRT-LM Kotlin metadata. |
| `app/src/main/AndroidManifest.xml` | Added `.pilot.PilotActivity` as the MAIN/LAUNCHER activity with `adjustResize`; `MainActivity` no longer has a launcher filter and is not exported. It remains in the source for compatibility. `usesCleartextTraffic="true"` lets explicitly configured custom HTTP endpoints work; built-in providers and connection checks still require HTTPS. |
| `app/src/main/res/values/strings.xml`, `values-zh/strings.xml` | `app_name` is `机巧` / `Jiqiao`; pairing notifications, checks and the in-phone menu use the new brand. Upstream signing, licence and project attribution text remains Nestbox. |
| `app/src/main/res/drawable-*/ic_launcher_*.png`, `ic_brand_mark.png` | Replaced the Nestbox launcher icon with an original 机巧 close-up capybara mascot (with a little yuzu fruit on its head) on a vibrant violet tile. The adaptive background, foreground and monochrome layers are density-specific PNGs; the in-app mark uses a rounded cropped tile. |
| `app/src/main/java/org/nestbox/app/Updates.kt` | `REPO` now points at `tuke-code/nestpilot` so the inherited update check does not offer upstream Nestbox APKs as 机巧 updates. `ROM_REPO`/`ROM_URL` stay on `BrainCluster/nestbox`, so official ROM downloads keep working until 机巧 publishes its own releases. |
| `app/src/main/java/org/nestbox/app/RomCatalog.kt` | ROM download URLs use `Updates.ROM_REPO` (the upstream release page), keeping them separate from the project's own app-update repository. |
| `app/src/test/java/org/nestbox/app/UpdatesTest.kt` | The update-check test now expects the fork's repository URL used by `Updates.REPO`; ROM URL tests continue to expect the upstream BrainCluster/nestbox release page. |
| `app/src/main/java/org/nestbox/app/DisplayActivity.kt` | `showHome()` returns to `PilotActivity` instead of the legacy `MainActivity`, so “back to home” from a virtual phone's display lands in the 机巧 UI. |
| `app/src/main/java/org/nestbox/app/VmService.kt` | Notification fallback home intent points at `PilotActivity` rather than `MainActivity`. The legacy manager UI is no longer linked from the drawer. |
| `.github/workflows/ci.yml`, `.github/workflows/release.yml` | Upstream-style `CI / rust`, `CI / apk` and `Release / apk` checks. The release workflow builds the unsigned APK with the pinned toolchain, signs it with the Jiqiao release key held in repository secrets, and publishes the GitHub Release. |
| `README.md`, `README.zh-CN.md` | Replaced with English and Chinese Jiqiao READMEs with English UI screenshots, CI badges, the demo GIF/MP4 and release links. The upstream README remains verbatim in `README.nestbox.md`. |
| `app/src/main/AndroidManifest.xml` (1.0.6) | `PilotActivity` is `singleTop`; `DisplayActivity` is resizeable with `supportsPictureInPicture`; `SCHEDULE_EXACT_ALARM` and `RECEIVE_BOOT_COMPLETED` permissions and the `.pilot.ScheduleAlarmReceiver` boot/time/update receiver were added. |
| `app/src/main/res/values/strings.xml`, `values-zh/strings.xml` (1.0.6) | Device-identity settings text and failure message; picture-in-picture tools-row labels. |
| `app/src/main/java/org/nestbox/app/Library.kt` | `Settings.deviceProfile` is parsed from/written to `container.json` with `DeviceProfiles.normalize`; defaults to `nestbox`. |
| `app/src/main/java/org/nestbox/app/SettingsScreen.kt` | Radio-button device-identity section (`device-profile-<id>` tags) and saved state; existing settings are unchanged. |
| `app/src/main/java/org/nestbox/app/VmService.kt` (1.0.6) | Before launching the supervisor, `DeviceProfiles.prepare` rebuilds the container manifest; failure stops the start with a localized message. |
| `app/src/main/java/org/nestbox/app/DisplayActivity.kt` (1.0.6) | Resizeable/PiP support, guest-aspect PiP params, auto-PiP on user leave, menu/scrim/FPS hiding, expand/back handling, and re-applying immersive mode. |
| `app/src/main/java/org/nestbox/app/DisplayMenu.kt`, `InPhonePanel.kt`, `NbIcons.kt` | Added the `enterPictureInPicture` menu action, its Tools-tab row and icon. |
| `app/src/main/java/org/nestbox/app/Updates.kt` (1.0.6) | Requests send a `Jiqiao/<version>` User-Agent; 403/429 API responses fall back to the public releases Atom feed and report `romsChecked = false`. |

## New files

All new source files carry `SPDX-License-Identifier: GPL-3.0-or-later` and
say they are part of the separate NestPilot project based on Nestbox.

| File | Purpose |
| --- | --- |
| `app/src/main/java/org/nestbox/app/pilot/PilotActivity.kt` | New launcher activity; edge-to-edge light system bars; binds the inherited `VmClient`. |
| `PilotRoot.kt` | In-memory navigation, runtime state bridge (`VmClient`, `Library`), model state, drawer, onboarding/setup flags, lifecycle-aware device-check state, notification-permission state, mandatory all-checks-pass setup routing, VM picker, provider picker/config routes and local-model trial route. The legacy manager drawer entry was removed. |
| `PilotTheme.kt` | NestPilot light palette and typography. |
| `PilotIcons.kt` | Line icon set used by the new screens (generated from the design's SVG paths). |
| `PilotData.kt` | App state: real local-model download manager (mirror fallback, Range resume, SHA-256 verification, persistent files/default/deletion), encrypted persistent cloud endpoints, real chat with persisted conversations/branches and task checkpoints, persisted local-inference performance settings, local/cloud default selection, phone-task pause/cancel, live task persistence and recovery. |
| `LocalModelCatalog.kt` | Public Hugging Face LiteRT-LM model catalogue with pinned revisions, file sizes, SHA-256 digests and licences. |
| `LocalLiteRtRunner.kt` | Official LiteRT-LM trial runner for installed `.litertlm` files using the selected GPU or CPU backend; capability-aware settings, single short text prompt, native engine released afterwards. |
| `LocalChat.kt` | Multi-turn chat for an installed local model through LiteRT-LM with GPU/CPU selection and capability-gated sampler, context, thinking and speculative-decoding settings; compact transcript, engine released after each reply. Uses LiteRT-LM manual tool calling with nine phone-action tools plus `set_task_plan` and `vm_power` when the model metadata advertises function calling and a target guest is supplied; its own loop bypasses the library's hard-coded 25-round automatic limit. The loop awaits `PhoneTaskPauseGate` between steps and accepts a `PhoneTaskResume` checkpoint for `继续`. |
| `LocalReplyText.kt` | Pure helper that strips inline XML-style think blocks, closing-only think terminators, and unterminated reasoning tags before a local reply is displayed. |
| `PhoneTools.kt` | Nine shared OpenAPI phone tool definitions and execution callbacks (`open_app`, `close_app`, `read_screen`, `tap_text`, `tap`, `swipe`, `input_text`, `press`, `open_settings`), argument helpers, JSON results, progress labels and error containment. LiteRT-LM receives them as `OpenApiTool` definitions; `LocalChat` and `CloudAgent` both execute the actions through the shared `execute` entry point. |
| `PhoneAgentPrompt.kt` | Shared phone-agent system instruction used by both `LocalChat` and `CloudAgent`. |
| `PhoneTaskProgress.kt` | Shared task-progress model: `set_task_plan` tool schema/validation, thread-safe `PhoneTaskReporter` state for the inline task card, a definition-only LiteRT plan provider, and the tracked phone-action helper that reports current action and completed-action count. |
| `PhoneTaskControl.kt` | Cooperative `PhoneTaskPauseGate` for user takeover, `PhoneTaskResume` checkpoints (conversation, target, plan and current step), exact 继续/continue command matching, and the suffix added to the agent instruction when resuming. |
| `AgentToolExecutor.kt` | Shared dispatcher for both agent loops: routes `set_task_plan`, `vm_power` and phone-action calls, and shares task-card action reporting and JSON error containment. |
| `VirtualMachinePower.kt` | Whole-virtual-phone power control: `VirtualMachinePower` interface and `AndroidVirtualMachinePower` over `VmClient`, the `vm_power` schema and LiteRT provider, start/stop state waits, action tracking and truthful result JSON. |
| `PilotAgentTaskHud.kt` | Inline agent task card rendered in the conversation in place of the pending assistant bubble: pastel gradient border and glow, pulsing header, checklist rows with done/active/pending markers, step counter, progress bar, current-action line, the fallback when no plan has been reported, and a compact **取消** action for cancelling the reply. |
| `CloudToolProtocol.kt` | Tool-enabled request builders and response parsers for OpenAI Chat Completions, OpenAI Responses, Anthropic Messages and Gemini; converts the shared tool definitions into each provider's function-calling shape and replays provider-native assistant state (Responses output items, Anthropic content blocks, Gemini parts including thought signatures). |
| `CloudAgent.kt` | Cloud phone tool loop: sends tools, routes `set_task_plan`, `vm_power` and phone actions through `AgentToolExecutor`, applies the same payment confirmation gate through `PhoneActionGate`, feeds JSON results back, has no fixed model-round or tool-call budget (repeated identical actions only add an advisory `loop_hint`), sums reported output tokens, and falls back to plain text chat with a notice when a relay rejects the tools field. The loop awaits `PhoneTaskPauseGate` between steps and accepts a `PhoneTaskResume` checkpoint. |
| `PhoneSystem.kt` | Compact Chinese/English settings-section to Settings-action mapping and the critical-package guard used by close_app. |
| `VirtualPhone.kt` | Guest-side execution and parsing for the phone tools: readiness polling, foreground checks, package/alias/label app resolution with an explicit launcher component, UI-tree reads through a bundled no-idle helper with stock `uiautomator dump` fallback, label ranking that prefers clickable targets, tap/swipe/key/text injection through `GuestShell` (ASCII typing, Unicode clipboard paste), payment-risk checks with confirmation, and pure helpers for activity/app/geometry parsing. |
| `app/src/main/assets/uiautomator/nestpilot-uiautomator.jar` | Tiny dex helper shipped in the APK. Run inside the guest through `app_process` and the device's UIAutomator classes; reads `UiDevice.dumpWindowHierarchy` without waiting for idle and retries a null active root for up to about 1.8 s. |
| `tools/uiautomator-helper/` | Java test source, compile-time stubs, rebuild script and notes for the UI dump helper; stubs are not packaged. |
| `InstalledAppLabels.kt` | Reads Chinese, English and current-locale application labels from guest APKs under `/data/app` without installing them on the host; parses `pm list packages -f -3` paths and matches a spoken app name to a package. |
| `PhoneActionRisk.kt` | Pure best-effort detection of payment, purchase, order, checkout, transfer and subscription actions from button labels, checkout-like page cues and currency amounts; excludes navigation-like rows and also evaluates raw-tap locations. |
| `PhoneActionGate.kt` | Thread-safe confirmation bridge for blocking tool calls: publishes the pending request as a flow, releases the tool thread on an explicit confirm, and denies cancel, timeout, nested requests and lifecycle cancellation. |
| `PilotPhoneConfirmation.kt` | In-app confirmation dialog for risky phone actions, showing what the AI wants to tap and requiring the explicit **确认执行** button. |
| `LocalInferenceSettings.kt` | Local inference preferences (backend, sampling, context, thinking budget, speculative decoding) with defaults and range normalization. |
| `LocalRuntime.kt` | Reads LiteRT-LM `ModelInfo` capabilities including function calling, constructs engine/conversation configs with optional tool providers, gates unsupported options, and falls back from GPU to CPU or from speculative to plain decoding with a user-visible notice. |
| `PilotLocalModelRun.kt` | New on-device trial screen reachable from an installed model's play button; shows the actual GPU/CPU backend, opens the performance sheet and displays runtime fallback notices. |
| `PilotLocalPerformance.kt` | Modal **性能调节** sheet: GPU/CPU selector, capability-aware sliders and switch, fixed header with Close/Save actions. |
| `ChatModels.kt` | Chat message, attachment, per-reply metrics (including local backend and fallback notice) and conversation/branch records. |
| `ChatAttachments.kt` | Camera-bitmap and picked-URI import; image orientation/scaling to JPEG and UTF-8 text-file reading; referenced-image retention and orphan pruning. |
| `ChatHistoryStore.kt` | Versioned atomic JSON history, crash-recovery normalisation, interrupted-reply notices, checkpoint/active-task loading, missing-image filtering and unreadable-file archiving. |
| `ChatHistoryExport.kt` | App-language Markdown export of every conversation: roles, attachments, fenced text files, reply metrics, translated system errors and the unfinished task checkpoint; image bytes and private paths are omitted. |
| `PhoneTaskGuard.kt` | Before/after accessibility screen probe, verified/unverified result annotations, repeat/unchanged/failure pause limits and bounded `PhoneActionJournal` with before/after previews. |
| `CloudStreamAccumulator.kt` | OpenAI Chat Completions SSE delta accumulator producing synthetic non-streaming JSON for content, tool calls and usage. |
| `PilotPhoneActionLog.kt` | Bottom-sheet UI for the per-reply phone action log, status tags and before/after screen previews. |
| `CloudProviders.kt` | Eleven built-in provider presets plus three custom protocols, default API bases, key-page links, protocols and endpoint validity helpers. |
| `CloudStore.kt` | Android Keystore AES-256-GCM secret cipher, endpoint JSON codec and encrypted SharedPreferences store. |
| `CloudApi.kt` | Direct HTTP clients for OpenAI Chat Completions, OpenAI Responses, Anthropic Messages and Gemini generateContent; provider model-list fetching/discovery, connection checks that confirm the selected model, image/text attachments, response parsing, error redaction. |
| `PilotCloudScreens.kt` | Cloud model list with visible delete, provider picker, per-provider configuration form with auto-fetched searchable model selector and confirm dialogs. |
| `PilotChatHome.kt` | Real chat home: welcome/thread states, model picker sheet, attachment picker sheet (camera/album/file), composer model chip, draft previews and message rendering. |
| `PilotPhonePreview.kt` | Draggable compact in-app live preview of the selected running virtual phone, placed in the upper-left of an active chat and layered under the drawer/modal scrims. While phone tools run it gains a colored active outline, glow and animated status dot but stays compact; task plan and progress are shown in the conversation. Uses the inherited `GuestPreview` surface path; tapping opens the full display, and the header strip drags within the visible safe area. |
| `PilotComponents.kt` | Shared cards, pills, inputs, switches, progress bars and the `ic_brand_mark` mascot brand mark. |
| `PilotChatScreens.kt` | Shared home illustration and VM context row (target picker, active **关机** / **开机** button with transition spinner and 自己操作) plus the retained seeded task-preview screen (no longer launched by chat home). |
| `PilotOnboarding.kt` | Skippable three-page introduction and the mandatory preparation checklist, including the embedded live device-check card. |
| `PilotSetupGate.kt` | Pure start-routing and ordered setup-readiness helpers (`PilotStart`, `PilotSetupGate`) plus the all-checks-PASS predicate. |
| `PilotSetupChecks.kt` | Compact **设备检查** entry card on the preparation page: status, passed/total count, progress bar and an opening to the full check page, plus the notification-permission banner. |
| `PilotDeviceCheckUi.kt` | NestPilot-style check badges, status pills and compact check result row used by the phone-check page. |
| `ChecksScreen.kt` | Redesigned full-page **手机检查** in the NestPilot visual system: status hero, compact check cards, styled fix panel and fixed footer. Detection, state/actions contracts, strings and test tags are preserved. |
| `ChecksActivity.kt` | Existing phone-check activity hosts the redesigned page in `PilotTheme`. Before wireless-debugging pairing it now requires `POST_NOTIFICATIONS` on Android 13+, asks for it when needed, opens notification settings if denied, and resumes pairing when permission is granted. Root/Shizuku fixes and battery exemption request remain as before. |
| `PilotModelScreens.kt` | Local model page with real download/verify/error states, installed-model delete confirmation, trial entry and **性能调节** card. Shared model cards/tabs/top bar are internal so the new cloud screens can use them. |
| `OpenAiModelList.kt` | Real `GET {baseUrl}/models` client for OpenAI-compatible endpoints, JSON parsing and friendly error mapping. |
| `PilotVmScreens.kt` | Real virtual-phone management (list/create/start/stop/open/delete) and ROM management (list/import/download/delete), plus the chat VM picker (whose rows also have compact **关机** / **开机** buttons). |
| `app/src/test/java/org/nestbox/app/pilot/OpenAiModelListTest.kt` | JVM tests for URL normalisation, JSON parsing and a one-shot local HTTP server verifying the Bearer header and error reporting. |
| `app/src/test/java/org/nestbox/app/pilot/LocalModelCatalogTest.kt` | JVM tests for catalogue uniqueness, HTTPS pinned revisions, digest/size invariants and real-byte progress. |
| `app/src/test/java/org/nestbox/app/pilot/CloudApiTest.kt` | Tests for provider presets/URL builders, model-list discovery/fallback and parsing, all four protocol request bodies, image parts, response parsing, key redaction, and one-shot mock-HTTP connection/chat calls. |
| `app/src/test/java/org/nestbox/app/pilot/CloudToolProtocolTest.kt` | JVM tests for tool-enabled request bodies and tool-call/final-answer parsing across OpenAI Chat, OpenAI Responses, Anthropic and Gemini, including native block/item replay and truncated or unsupported-tool cases. |
| `app/src/test/java/org/nestbox/app/pilot/CloudAgentLoopHintsTest.kt` | JVM tests for the advisory-only repeated-action hint: threshold per action+arguments, no blocking, and no hints for read/swipe/key actions. |
| `app/src/test/java/org/nestbox/app/pilot/PhoneTaskProgressTest.kt` | JVM tests for the shared task reporter, `set_task_plan` validation and clamping, task-card clearing, and the eleven agent tool schemas including the plan and virtual-machine power tools. |
| `app/src/androidTest/java/org/nestbox/app/PilotAgentTaskHudTest.kt` | Compose tests for the inline task card: planned step/total progress, preparation state, the no-plan fallback action counter and the 取消 callback. |
| `app/src/test/java/org/nestbox/app/pilot/CloudEndpointCodecTest.kt` | Tests for encrypted endpoint JSON round-trip, skipping undecryptable records, and HTTPS/HTTP validity rules. |
| `app/src/test/java/org/nestbox/app/pilot/LocalInferenceSettingsTest.kt` | Tests for local inference defaults and clamping of sampler, context and thinking ranges. |
| `app/src/test/java/org/nestbox/app/pilot/LocalReplyTextTest.kt` | Tests for stripping local chain-of-thought variants while preserving plain answers. |
| `app/src/test/java/org/nestbox/app/pilot/VirtualPhoneToolsTest.kt` | JVM tests for UI-hierarchy and launcher-component parsing, XML entities, text-match ranking, activity parsing, bilingual app labels, app aliases, key/swipe mappings, payment-risk decisions, tool JSON and JSON result helpers. |
| `app/src/test/java/org/nestbox/app/pilot/PhoneActionGateTest.kt` | Concurrency tests for confirmation blocking, explicit approval, cancel, timeout, stale request IDs, nested-request rejection and lifecycle cancellation. |
| `app/src/androidTest/java/org/nestbox/app/InstalledAppLabelsTest.kt` | Manual device check that Chinese and English labels can be read from a guest APK; skips when the target container is absent. |
| `app/src/test/java/org/nestbox/app/pilot/PilotSetupGateTest.kt` | Tests for onboarding/setup/chat start routing and the ordered readiness gate (checks, created virtual phone, model). |
| `app/src/androidTest/java/org/nestbox/app/CloudAgentE2ETest.kt` | Manual device checks (skipped unless the target phone is installed) using a local scripted OpenAI-compatible HTTP server: verifies three requests including a `set_task_plan` call followed by a real `open_settings` call, eleven tool definitions, task-card reporter states, token summing and the Wi-Fi Settings result; a second drives `vm_power` stop against a fake power controller and verifies the truthful stopped result; a third runs 13 tool rounds / 26 `read_screen` calls / 14 HTTP requests to confirm there is no fixed round or tool-call cap; a fourth starts a paused `PhoneTaskPauseGate` run and confirms no HTTP request is sent until it resumes. Needs no real provider key. |
| `app/src/androidTest/java/org/nestbox/app/PhoneAgentE2ETest.kt` | Manual device checks (skipped unless the target phone and named model files are installed) for direct open/read/tap/swipe/input/back/home actions and for Qwen2.5/Gemma 4 opening Settings through the full LiteRT-LM tool loop. |
| `app/src/test/java/org/nestbox/app/pilot/VirtualMachineToolsTest.kt` | JVM tests for `vm_power` start/stop actions and Chinese aliases, truthful state returns, task-card action counts, no-slot errors and the still-starting result. |
| `app/src/androidTest/java/org/nestbox/app/PilotChatVmPowerTest.kt` | Compose tests for the chat VM row's **关机** / **开机** button and busy-state labels. |
| `app/src/test/java/org/nestbox/app/pilot/PhoneTaskControlTest.kt` | JVM tests for resume command matching, checkpoint selection/retention, the 继续 instruction and pause-gate suspension. |
| `app/src/test/java/org/nestbox/app/pilot/ChatHistoryCodecTest.kt` | JVM tests for history round-trip (branches, metrics, text/image attachments, checkpoint), pending-reply repair, live-task checkpoint recovery, missing/traversal image filtering, damaged-entry handling and version rejection. |
| `app/src/androidTest/java/org/nestbox/app/pilot/ChatHistoryStoreTest.kt` | Device test for atomic history save/load and archiving an unreadable file without overwriting it. |
| `app/src/test/java/org/nestbox/app/pilot/ChatHistoryExportTest.kt` | JVM tests for Chinese and English Markdown exports, attachment/code-fence rendering, metrics, checkpoints, hidden private paths and timestamped file names. |
| `app/src/androidTest/java/org/nestbox/app/pilot/ConversationManagementTest.kt` | Device tests for deleting archived/active threads, clearing all history, checkpoint cleanup and pruning referenced images while keeping an unsent draft image. |
| `app/src/test/java/org/nestbox/app/pilot/PhoneTaskGuardTest.kt` | JVM tests for screen verification, unchanged-screen limit, repeat/failure pause, read-screen polling and input-text masking. |
| `app/src/test/java/org/nestbox/app/pilot/PhoneActionRiskTest.kt` | JVM tests for payment/delete/send/call/account/permission/security risk labels, sensitive-page confirm/save inheritance, raw taps and localized confirmation messages. |
| `app/src/test/java/org/nestbox/app/pilot/OpenAiChatStreamAccumulatorTest.kt` | JVM tests for SSE content accumulation, fragmented tool-call assembly, usage and malformed chunks. |
| `app/src/androidTest/java/org/nestbox/app/PilotTaskResilienceUiTest.kt` | Compose device tests for the paused checkpoint card, target mismatch warning and action-log sheet with before/after previews. |
| `app/src/androidTest/java/org/nestbox/app/pilot/VirtualPhoneRiskGateTest.kt` | Device tests that a delete tap waits for confirmation, denial skips the tap and approval taps exactly once. |
| `app/src/main/java/org/nestbox/app/DeviceProfiles.kt` | Three Android 13 device identity profiles, validation matching the runtime property limits, `rom.base.json` backup and atomic `rom.json` preparation/switching; build-label/property text edits, qemu/hardware/EGL aliases, sensor-vendor labels, effective-identity reads, and the Android 12+ clipboard-window helper hook/installation. |
| `app/src/main/cpp/clipbridge.c` | Arm64 guest helper (`monitor`/`hide`) that temporarily raises `ro.boot.qemu` for ClipboardService initialization, restores 0, and restarts the emulated camera provider; validates and writes the mapped bionic property area directly. |
| `app/src/main/java/org/nestbox/app/pilot/PilotAutomation.kt` | Task-template/schedule records, JSON codec, SharedPreferences store, AlarmManager scheduling/cancellation, boot/time-change receiver and `PilotActivity` launch intent. |
| `app/src/main/java/org/nestbox/app/pilot/PilotAutomationScreens.kt` | Templates page, schedules page, template editor, target/time/repeat schedule editor and exact-alarm hint. |
| `app/src/main/java/org/nestbox/app/pilot/ChatBackup.kt` | ZIP backup writer/validator (bounded entries and sizes, path traversal checks), staged extraction, image copying under fresh names and snapshot path rewriting. |
| `app/src/main/java/org/nestbox/app/pilot/PilotUpdateDialog.kt` | Pilot-themed update result dialog (version comparison, ROM update names, partial-check warning, release page). |
| `app/src/test/java/org/nestbox/app/DeviceProfilesTest.kt` | JVM tests for profile uniqueness, runtime-safe values, base-manifest preservation, profile switching, default restore, build-label/property edits, and the Android 12+ clipboard-helper hook/API split/installation. |
| `app/src/test/java/org/nestbox/app/pilot/AutomationCodecTest.kt` | JVM tests for template/schedule encode/decode, invalid-entry filtering and next-run calculation. |
| `app/src/test/java/org/nestbox/app/pilot/ChatBackupTest.kt` | JVM tests for ZIP round-trip with images/text, image renaming and path mapping, traversal/unknown-file/wrong-format rejection. |
| `app/src/androidTest/java/org/nestbox/app/pilot/ChatBackupStateTest.kt` | Device state test for rename, backup export, merge import, replace-all import, checkpoint/target handling and pruning live images. |
| `app/src/androidTest/java/org/nestbox/app/PilotVmPickerPowerTest.kt` | Compose tests for per-row **关机** / **开机** buttons in the virtual-phone picker; power clicks do not select the row. |
| `app/src/androidTest/java/org/nestbox/app/BrandingIdentityTest.kt` | Device checks for the localized 机巧 / Jiqiao display names, pairing notification copy, the launcher label and the ADB pairing identity/certificate. |
| `PilotI18n.kt` | Runtime English layer for the new Pilot screens: the `LocalPilotEnglish` composition local, localized `Text`, content descriptions and toast helper. System copy is translated; user text and model replies are left alone. |
| `PilotEnglishCopy.kt` | The English catalogue (exact labels and regex patterns for interpolated counts, names, errors, progress and payment-confirmation messages) used when the Pilot interface is English. |
| `PilotLanguageDialog.kt` | The **跟随系统 / 简体中文 / English** chooser shown from the drawer and from onboarding/setup headers. |
| `app/src/test/java/org/nestbox/app/pilot/PilotEnglishCopyTest.kt` | JVM tests for static labels, interpolated progress/error text and the full payment-confirmation dialog bodies. |
| `app/src/androidTest/java/org/nestbox/app/PilotLanguageUiTest.kt` | Compose/device tests for the three language choices, English detection from localized resources and wrapper translation with raw user-text bypass. |
| `app/src/androidTest/java/org/nestbox/app/ScreenHostTest.kt` | Device check that the host-screen helper matches the real display and returns a valid guest screen; the JVM `ScreenTest` also covers the phone's 1080×1920@420 shape. |
| `.github/workflows/ci.yml` | Push/PR CI: `rust` runs cargo fmt/clippy/tests; `apk` builds the native runtime and debug APK with the pinned upstream toolchain. |
| `.github/workflows/release.yml` | Tag-triggered `Release / apk`: builds the tagged release APK, signs it with the Jiqiao keystore in Actions secrets, records `SHA256SUMS` and publishes the GitHub Release. |
| `docs/RELEASE.md`, `docs/releases/` | Jiqiao release workflow, signing key/secret handling, and the 1.0.0 / 1.0.1 release notes. |
| `docs/assets/jiqiao/` | English UI screenshots, the demo GIF and the 29.8-second NetEase Cloud Music control video. |
| `keys/jiqiao-release-cert.pem`, `keys/jiqiao-apk-signing.sha256` | Public release certificate and SHA-256 fingerprint used by the Actions signing step. |
| `docs/LOCAL-MODELS.md` | Public model sources, pinned revisions, sizes, SHA-256 digests, licences and download/trial behaviour. |
| `docs/CLOUD-PROVIDERS.md` | Provider table, protocol/request shapes, encrypted key storage, connection-test behaviour and verification record. |
| `licenses/Apache-2.0.txt` | Apache-2.0 licence text for the bundled LiteRT-LM runtime and public Gemma 4/Qwen2.5 models. |

## Behaviour of the new UI

### Branding and pairing identity

- The app display name is **机巧** (`Jiqiao` in English resources). The
  launcher icon and in-app brand mark use an original close-up capybara mascot
  with a little yuzu fruit on a vibrant violet tile. The title bar, onboarding, greeting,
  drawer, model instructions and helper copy use the new name. The repository, source
  packages, `applicationId` (`org.nestpilot.app`) and class names retain the
  historical NestPilot names so existing installations, DeepSeek settings,
  models and virtual-phone data can update in place.
- Pairing notifications and checks, setup copy, the in-phone version label,
  the screenshot folder (`Pictures/Jiqiao`) and the ADB pairing identity
  (`Jiqiao`) use the new brand. No separate Nestbox app is required: the
  virtual-phone runtime is bundled. Wireless-debugging pairing only lifts
  Android's background-process limit; it is not the runtime itself. Upstream
  ROM signing text, licence notices and the “Based on Nestbox” credit remain.
  Existing virtual-phone and ROM names stored in user/upstream metadata are not
  rewritten automatically.

### App language

- The new Pilot interface has a **语言 / Language** entry in the navigation
  drawer, plus a globe button in the onboarding and preparation headers (so a
  new user can switch before finishing setup). The chooser offers **跟随系统**
  (default), **简体中文** and **English**. A Chinese system locale uses Simplified
  Chinese; other system locales fall back to English because the app ships
  those two translations. Choosing a language applies immediately.
- Android 13+ stores the choice through the per-app `LocaleManager`; Android
  10–12 keep it in `app-settings` and apply it through the wrapped
  `attachBaseContext`, the same mechanism as the inherited screens. Legacy
  checks, display, settings, notifications and other resource-based views
  continue to use the existing `values` / `values-zh` resources (494 keys in
  each).
- The Pilot screens keep their Chinese copy beside the layouts and use the
  `PilotEnglishCopy` catalogue at render time when English is active. This
  covers labels, buttons, dialogs, toasts, errors and accessibility
  descriptions, and preserves names/numbers in interpolated text. Chat messages,
  model output, user-entered names and raw tool results are not rewritten; a
  model-requested payment confirmation is translated at display time. The
  cloud fallback notice and the local trial's no-final-answer message are
  translated before they are attached to the displayed reply.
- Model-facing system prompts and tool descriptions remain unchanged and
  continue to instruct the model to answer in the user's language; they are
  not part of the visible interface copy.

### 1.0.0 packaging, CI and demo

- The app version is **1.0.0** (`versionCode` 10000, `PILOT_VERSION` 1.0.0).
  A dedicated Jiqiao release key was created (RSA 4096, PKCS#12, alias
  `jiqiao`, valid until 2054); its private half is stored only in the
  maintainer backup and GitHub Actions secrets, while the certificate and
  fingerprint are in `keys/`. Installing 1.0.0 over an earlier local debug
  build requires one uninstall; future Jiqiao releases keep update
  compatibility.
- CI mirrors the upstream pipeline with `CI / rust`, `CI / apk` and the
  tag-triggered `Release / apk`. The release job pins the same JDK, Rust,
  Android SDK/NDK, CMake and depot_tools versions as CI, uses the ANGLE cache
  keyed by its exact commit/arguments, signs the APK with the project key, and
  publishes `jiqiao-<version>.apk` plus `SHA256SUMS`. See `docs/RELEASE.md`.
- README coverage was rebuilt around the English UI. A real 1.0.0 task was
  recorded: the English prompt asked Jiqiao to open NetEase Cloud Music and
  play “Shape of You” by Ed Sheeran on the Android 13 virtual phone. In 34
  seconds the model opened the app, searched, tapped the result and play, and
  verified the playback timer advanced; the final English reply confirmed
  playback. The recording was sped up 1.5× with no audio; the GIF preview,
  MP4, poster-style screen states and eight English screenshots live in
  `docs/assets/jiqiao/`. Phone-action progress copy used by the task card
  (`Operating the virtual phone: …`, `Reading the virtual phone screen`, etc.)
  was added to the English catalogue during this check.

### Onboarding and preparation

On first launch the app shows three introduction pages (what NestPilot does,
preparing a virtual phone, picking a model). **跳过** now skips only the
introduction and opens the preparation page. The preparation page is
mandatory:

- It no longer has **稍后再说**. The **进入对话** button is disabled until
  (in order) all five device checks are loaded and PASS, a virtual phone is
  created, and a default local or cloud model is configured. WARN and UNKNOWN
  states also block setup, and the blocker is shown under the button.
- A created but stopped virtual phone counts as ready. The stack route to chat
  no longer requires the phone to be running: when chat becomes visible,
  NestPilot waits for the slot services through `VmClient.withService` and
  starts the selected target, then shows a toast. It does not open the phone's
  display. The same automatic start happens when the app opens
  directly into chat (after setup was completed) or returns to chat with the
  target stopped. Manually stopping the phone while staying in chat is not
  immediately overridden, because the effect runs when chat becomes visible
  or the target changes, not on every slot status update.
- System back at the setup root closes the app instead of opening chat; on
  reopening, setup is still there. Returning from setup sub-pages or the
  **交给 AI** action on the phones page routes back to setup until it is
  completed, so those paths cannot bypass it.
- Entering chat successfully writes `setup_complete=true` in `pilot_prefs`.
  Later launches start in chat. The drawer's “新手引导” replay remains an
  introduction; after completion, skipping it returns to chat.
- Setup uses the inherited `DeviceProbe.facts()` and `DeviceChecks.evaluate()`
  rather than a second check implementation. The results are collected on a
  background dispatcher and refreshed on lifecycle resume and when returning
  from **手机检查**. The check step is a compact **设备检查** card (followed by
  the virtual-phone and model cards, numbered 2 and 3): it shows only a status
  tag, passed/total count, progress bar and a short blocker summary, never the
  five rows or their repair buttons. The whole card is clickable and opens the
  full check page.
- The full **手机检查** page (`ChecksActivity`) is where each check's details
  and fixes live: battery exemption, root/Shizuku shell actions,
  wireless-debugging pairing and adb commands. It keeps the existing
  detection/actions logic and test tags but has a NestPilot visual design:
  status hero, compact check cards with icon badges, framed fix panels and a
  fixed bottom action row. Its activity uses `PilotTheme`. The hero also
  reminds the user that setup needs every item normal, not merely the usual
  "can run" summary.
- Rendering the compact check card requires no privileged access. A privileged
  read remembered by the check page is picked up by the next setup refresh.
- On first reaching setup (Android 13+), NestPilot asks once for
  `POST_NOTIFICATIONS`; the asked flag is stored in `pilot_prefs`. A denied
  permission stays visible as an amber **通知权限未开启** banner with an
  **开启通知** action that opens the app's notification settings. Permission
  state is refreshed on lifecycle resume.
- Repair actions are deliberately not duplicated on the setup page. The user
  opens **手机检查** from the compact card, fixes items there, and returns;
  the setup card refreshes and only unlocks when all five checks are PASS.
  Root and Shizuku are privileged grants: the root manager's prompt or
  Shizuku's own permission dialog is raised by their buttons in the check
  page and cannot be auto-granted at install. Battery optimization exemption
  likewise requires the user to confirm the system dialog there.
- Wireless-debugging pairing requires notification permission on Android 13+:
  the Settings pairing dialog closes when the user leaves Settings, so the
  6-digit code is entered through the pairing notification's reply field.
  `ChecksActivity` now checks `POST_NOTIFICATIONS` before starting
  `PairingService`. If missing, it requests it at that point; if denied, it
  shows a clear message and opens the app notification settings, then starts
  pairing when the user returns with permission granted. This fixes the case
  where a pairing code was displayed by Settings but no NestPilot notification
  appeared to enter it.
- The in-app pairing dialog now closes itself as soon as pairing reports
  `Done`; the user no longer has to press **取消** and the success notification
  keeps its own short timeout. A recheck performed on return also closes a
  stale pairing flow when the privileged check now reports the
  background-process limit as PASS (for example if the limit was lifted by
  another route while pairing was in progress).

### Virtual phones and ROMs (real Nestbox runtime)

- `PilotActivity` calls `VmClient.bind(this)`.
- Virtual-phone lists come from `Library.containers(filesDir)`; ROM lists from
  `Library.roms(filesDir)`; statuses from `VmClient.slots`; long jobs from
  `VmClient.job`.
- Creating a container calls `VmClient.createContainer`; starting calls
  `VmClient.start`; stopping calls `VmClient.stop`; deleting calls
  `VmClient.deleteContainer`; opening a display uses
  `DisplayActivity.intent`. Running VMs cannot be deleted; the UI explains
  this and asks for confirmation before deletion. New virtual phones use
  `Library.Screen.host(context)` — this phone's full display resolution and
  current density, normalized upright and to even sides — and fall back to
  `Library.Screen.DEFAULT` only if the guest cannot accept the host screen.
  The create sheet shows the exact screen before the button. Containers made
  earlier keep their stored `display` settings. `Screen.host` now uses the
  API 30+ `maximumWindowMetrics` path and falls back to the API 29 real
  display metrics, so the create flow still works on Android 10.
- ROM management calls `VmClient.importRom` for a file picked through the
  system document picker, `VmClient.downloadRom` for official ROM URLs from
  the BrainCluster/nestbox release page, and `VmClient.deleteRom`.
- Job progress and failure messages are shown from `VmClient.job`.
- The destination list is refreshed when a job state changes. The new app has
  its own data directory and therefore starts empty; ROMs and virtual phones
  from an existing Nestbox installation are not copied.

### Chat, models and attachments

- The chat home is now a real conversation surface. Its composer shows the
  current model chip and a **+** action. Sending text (or attachments) calls the
  selected installed local model through `LocalChat` or the configured cloud
  endpoint through `CloudApi`. User and assistant turns appear as thread
  bubbles; failed turns show the provider's redacted error.
- Local replies are cleaned before they reach the thread by
  `visibleLocalReply`: inline XML-style think blocks and closing-only
  reasoning text (DeepSeek-R1 Distill emits its thought followed by a
  closing think tag) are stripped, as is any unterminated opening think
  tag. Only text after the final reasoning terminator is shown. The same
  cleanup runs on the trial screen. A plain reply without these tags is
  unchanged; if no answer remains, the app reports that the model only
  produced thinking text instead of exposing it.
- The composer is a multi-line card: long messages wrap and grow up to five
  lines (then scroll inside the field), while the **+**, loading indicator,
  model chip and send button stay on a separate bottom row. Enter inserts a
  newline; the send arrow button sends.
- Assistant replies are rendered as direct text without a per-message avatar,
  name or relative-time header. Below each completed reply is an action row:
  copy to clipboard, read aloud through Android TextToSpeech, regenerate,
  delete round (with confirmation), create a branch and open the statistics
  sheet. The row also shows elapsed time and a token rate when output token
  counts are available.
- `ChatMetrics` stores per-reply elapsed time, optional output-token count and
  optional first-token time on each message. Cloud token counts come from
  provider usage fields; local counts come from LiteRT-LM executor stats
  (`plain_steps` plus `mtp_emitted_tokens`). The sheet titled **会话统计**
  shows reply/session timing, round/reply counts and the measured first-token
  time when streamed chunks arrive; complete/non-streaming responses show it
  as not recorded. Speed is computed over the
  whole call (including local model loading) and is hidden when tokens are
  unavailable. Local replies also store the backend actually used and any
  fallback notice, both shown in the statistics sheet.
- Regenerating the last reply replaces it in place; regenerating an earlier
  reply asks for confirmation and discards later turns. Deleting a round
  removes its user message and model reply together. Copy uses the reply
  text; read-aloud hides for failed replies.
- **创建分支** copies the conversation through the selected reply into a new
  persisted conversation and makes it active; the original conversation is
  kept in `chatConversations`. The top-bar **对话分支** sheet lists saved
  conversations/branches with round/reply counts and switches the active
  thread. Title generation and "branch · …" naming are independent of the
  reference app. Starting a new chat archives the current conversation rather
  than deleting it.
- The same branch sheet has per-conversation delete, **导出全部对话** and
  **清空全部对话**. Delete/clear are confirmed, saved before images are
  pruned, and keep unsent draft attachment paths supplied by the composer.
  Export uses the system create-document picker and writes current-language
  Markdown without image bytes or absolute private paths.
- Deleting/regenerating edits only the active conversation. Image attachment
  files are shared by reference between branches and are not removed
  immediately by those actions; on the next clean history load,
  `ChatAttachments.pruneUnreferenced` removes files that no persisted message
  references. Image attachments used by a saved conversation or branch are
  kept. Reference pruning and history replacement were checked on the
  SM-F926N with `ChatHistoryStoreTest`.
- The model picker sheet lists installed local models and configured cloud
  endpoints. Choosing one updates the persisted default model; cloud items are
  disabled while “只用本地模型” is on. The target-VM chip and “自己操作” remain
  available. Opening chat automatically starts the selected prepared virtual
  phone in the background if it is stopped. Sending a message to a supported
  local model runs the phone tool loop against that target before the final
  reply; the seeded task preview is still not opened. Local and tool-capable
  cloud models run the phone tool loop against that target before the final
  reply. Cloud endpoints whose providers support function calling use the
  same tools. Each local model row now shows whether its metadata supports
  phone operation.
- **Local phone operation** uses LiteRT-LM function calling in manual mode.
  `LocalChat` passes nine phone-action OpenAPI tools plus `set_task_plan`, `vm_power` and a
  tool-oriented instruction only when `ModelInfo.Llm.supportsFunctionCalling()`
  is true and a target container is available. It turns off LiteRT-LM's
  automatic tool loop (`automaticToolCalling = false`), executes each returned
  `Message.toolCalls` entry itself, and sends the JSON results back as
  `Message.tool`/`Content.ToolResponse` until the model gives a final answer.
  That removes the library's hard-coded 25-round automatic cap; the practical
  bound is now the local model's context window. `PhoneTools.kt` wraps each
  action as an `OpenApiTool`; `VirtualPhone.kt` performs it through
  `GuestShell.run` in the selected guest, never on the host phone's UI.
  `vm_power` instead starts or stops the whole virtual phone through `VmClient`
  via `AndroidVirtualMachinePower`.
- `open_app` resolves built-in Chinese/English aliases, a package name, or
  Chinese/English labels read from installed third-party APKs under the
  guest's `/data/app`. It resolves the launcher component with
  `cmd package resolve-activity --brief` and starts that component explicitly
  with `am start -n` (an implicit `-p` launch failed for some side-loaded
  packages), then verifies the resumed foreground package.
  If a system permission controller is in front after the launch, it returns
  success with `needs_user_action=permission_prompt` and an explanatory message
  instead of claiming the app reached the foreground; it never grants or denies
  the permission. Models are instructed to relay that prompt to the user.
  `read_screen` reads the active accessibility window through a bundled
  no-idle UIAutomator helper and returns visible labels with centers. The
  stock `uiautomator dump --compressed` command waits up to ten seconds for the
  UI to become idle; on continuously animated screens it reports `could not
  get idle state`, writes no XML, and blocked every tool that depended on the
  screen tree. The helper runs a small JUnit 3 test in the guest via
  `app_process`, calls `UiDevice.dumpWindowHierarchy` directly (which only
  reads the current root), and retries for about 1.8 s if a window transition
  leaves the root momentarily null. `loadScreen` tries this helper first, then
  falls back to the stock command with its error output captured. The bundled
  helper is copied into the guest's `/data/local/tmp` from the host-side
  container root and refreshed when its asset changes.
  `tap_text` ranks exact, clickable, enabled, then text-versus-description
  matches before choosing the closest tie, so a clickable tab container beats
  its decorative child label; both text and coordinate taps accept a long-press
  flag. `swipe` sends guest `input` events.
  `input_text` requires a focused EditText and replaces its existing content by
  default (`append=true` appends). Short printable ASCII is typed directly;
  longer, multiline or non-ASCII text (including Chinese and emoji) is placed
  in the guest clipboard with `nb-run clip set` and pasted into the targeted
  field, with content verification on normal text fields. It accepts line
  breaks and up to 8000 characters per call; other control characters are
  rejected. `press` supports
  back/home/recents/enter/delete/wake/sleep plus volume up/down/mute and
  media play/pause/next/previous. Volume up/down reads the media stream's
  current/max index with `cmd media_session volume` and sets the next index,
  because a single injected volume-up key was sometimes ignored. `close_app`
  force-stops the current or named app, resolving names through the same
  alias/package/label paths, and refuses launchers, SystemUI, providers,
  permission/installer/IME components and other critical packages.
  `open_settings` maps Chinese/English section names to stock Settings actions
  (Wi-Fi, Bluetooth, sound, display, notifications, apps, storage, battery,
  location, security, privacy, accessibility, language, date, about, default
  apps, home, accounts, VPN, cast, print, NFC, input, developer options, etc.).
  The pending reply bubble shows the
  current tool operation instead of the generic thinking label while a tool is
  running. Tool success is JSON with `ok:true` and a message; errors return
  `ok:false` with a readable reason so the model can retry or explain.
- The installed Gemma 4 E4B and Qwen2.5 1.5B files report function calling in
  their metadata, while DeepSeek-R1 Distill does not. Models without function
  calling receive no tools and a system instruction saying they cannot operate
  the virtual phone; models with function calling but no target also get no
  tools. On-device tests opened Settings through the full Qwen2.5 1.5B and
  Gemma 4 E4B loops and separately exercised all nine action tools against Android
  13. Those model runs took about 19 s and 51 s respectively, including loading
  the model, so shell transport was not the dominant cost. After expanding to
  nine tools, Qwen2.5 and Gemma 4 E4B still opened Settings; the Gemma run took
  about 55 s. Device checks for the new controls opened the Demo Shop sample,
  raised/lowered media volume (2 → 3 → 2), closed the sample app, opened the
  Wi-Fi settings page, closed Settings itself, and refused to force-stop the
  launcher.
- **Cloud phone operation** uses the same nine phone-action tools plus
  `set_task_plan` and `vm_power`. Both loops route through `AgentToolExecutor`,
  which shares `PhoneTools.execute` for guest actions and adds the task-card and
  whole-VM power tools. `CloudAgent` sends tools in each protocol's native
  function-calling shape and loops until the model returns a text answer. It
  runs tool calls on `Dispatchers.IO` through the selected `VirtualPhone` and
  the Nestbox runtime's `AndroidVirtualMachinePower`, passes the same
  `PhoneActionGate` to the purchase confirmation dialog, reports activity and
  plans through the shared `PhoneTaskReporter`, shows the same pending progress
  labels, and sums reported output tokens over all rounds. Provider-native
  assistant state is replayed verbatim (Responses output items, Anthropic
  content blocks, Gemini parts including thought signatures) so tool
  continuations keep provider state. There is no fixed model-round or tool-call
  budget; repeated identical tool requests only add an advisory `loop_hint` and
  still execute. If the first round fails with a tool-related HTTP
  400/404/422/501, it retries once as ordinary text chat without tools and
  appends a visible note that no virtual phone was operated.
- **Virtual phone power** — the VM row above the chat composer and each row of
  the **选择虚拟手机** picker show **关机** while the target virtual phone is
  running and **开机** when it is stopped,
  with a spinner during STARTING/STOPPING transitions.
  `PilotRoot` asks `VmClient` to stop or start the whole virtual phone. Local
  and cloud agents get `vm_power` (`action=start|stop`) and wait up to 30
  seconds for the guest to reach RUNNING or STOPPED, returning the observed
  state instead of claiming success early. This is not the guest's lock-screen,
  Back or a power-key tap; it never touches the host phone's power.
- **Agent task card** — `PhoneTaskProgress.kt` defines `set_task_plan` and a
  thread-safe `PhoneTaskReporter`. While phone actions run, an inline card
  replaces the pending assistant bubble in the conversation, directly below the
  user's message. It has a pastel gradient border and colored glow, pulsing
  **分身正在操作** header, checklist, “第 X / Y 步” counter and gradient progress
  bar, plus the current action, and scrolls naturally with the thread. The top
  phone preview stays compact and only gains a colored active outline, glow and
  animated status dot. Local and cloud loops feed the same reporter, and
  `PilotData` publishes it to Compose and clears it in `finally`. The model is
  prompted to set a 2–6 step plan and keep `current` updated; without a plan the
  card shows only the action number and completed-action count rather than
  inventing a total. The task card lives inside the chat thread (not a system
  overlay) and is not drawn by the full-display activity.
- **Pause, cancel and continue** — tapping **自己操作** in an active chat reply
  pauses the local/cloud agent before its next model round or tool call (an
  action already in flight may finish). `PilotRoot` sets a shared
  `PhoneTaskPauseGate`; when the user returns from the full display, an
  ON_RESUME observer resumes the gate. The inline task card has a **取消**
  button. Cancelling the reply, stopping the task's virtual phone from chat,
  the picker or the manager, or an error with a reported plan keeps a
  `PhoneTaskResume` checkpoint containing the conversation, target, plan,
  current step, owning assistant reply, completed-action count and latest
  completed action. Sending **继续** (or `continue` / `resume`) in the same
  conversation with the same target restores the card's plan/step immediately
  and appends a strong resume suffix to the agent's system instruction. Other
  messages, a different target, or a completed plan clear the checkpoint. The
  checkpoint and the in-flight task are persisted with the chat history.
- Payment-like actions now pass through `PhoneActionGate` before execution.
  The detector covers pay/buy/order/checkout/transfer/subscribe labels in
  Chinese or English, confirm-like labels on pages with prices, totals or
  payment-method cues, raw coordinate taps on such pages, and Enter on such
  pages. A blocking dialog shows the app and action and requires an explicit
  **确认执行**; cancel, Back, outside-tap, ON_STOP and a 90-second timeout deny
  it. The model receives an instruction and error text telling it not to retry
  or bypass a cancelled action. Detection is best-effort and cannot see
  unlabeled custom-drawn buttons; this is not a general confirmation system for
  other destructive actions.
- Additional device checks on Android 13 covered Unicode input: `input_text`
  placed `中文测试` into the focused Settings search field through the guest
  clipboard and verified the resulting field text. The same check then typed
  `替换测试` and verified the default replace behavior changed the field from
  `中文测试` to `替换测试`. A temporary bilingual
  checkout sample (label **Demo Shop** / **演示商店**, with **立即支付** and
  **Buy now** buttons) was installed only for testing. Both labels opened it;
  a cancelled pay tap did not change the page, while an approved tap produced
  the button's result. In the real chat UI the confirmation dialog appeared for
  **BUY NOW** and the final reply arrived only after confirming. That temporary
  sample app is not part of the repository.
- The no-idle reader was exercised against the installed NetEase Cloud Music
  app on Android 13. Stock `uiautomator dump` failed with `ERROR: could not
  get idle state` after waiting; the helper returned the home, search-input,
  results and player windows, with reads taking roughly 0.6–1.2 s. Direct tool
  calls then tapped the search control, entered `知我` through clipboard paste,
  submitted the search, and tapped the first matching song. NetEase started a
  VIP trial of 《知我》 and presented its own “VIP 歌曲，正在试听中 / 去登录”
  dialog. Full playback requires that app's login/VIP entitlement; the test did
  not log in or attempt to bypass it. The temporary probe used for this check
  is not part of the repository.
- A temporary real-agent run through `LocalChat.complete` with Gemma 4 E4B
  followed the same task from chat: its progress was open app, read, tap,
  read, input, read, tap, read. It took about 212 seconds including loading
  the model, ended on NetEase's VIP trial prompt and replied that the song was
  a VIP trial and full playback needs the app's “去登录” flow. The dialog at
  completion named another VIP song, so local-model accuracy on the last screen
  is still imperfect. The fix makes the actions possible; it does not make
  local inference fast.
- Cloud tool calling was exercised on Android 13 without a real provider key by
  the manual `CloudAgentE2ETest`, using a local scripted OpenAI-compatible HTTP
  server. Its first scripted response requested `set_task_plan` (two steps,
  current 1), the second requested `open_settings` with `{"section":"wifi"}`,
  and the third returned the final text. The agent executed the real settings
  action in the target guest, and the shared `PhoneTaskReporter` observed both
  the plan and the completed action. About 1.9 seconds of agent time were
  measured and the three rounds reported 5+5+6=16 output tokens. Wi-Fi Settings
  was visible in the guest afterwards, all requests contained the eleven agent
  tools, the second request carried the plan tool's `role:"tool"` result and the
  third carried the open_settings result. JVM tests cover tool requests and
  responses for all four protocols. A real relay configured by the user then completed
  “打开网易云，点歌卦卦都是她” from chat in about 1m40s and the guest player
  reached the song; a later request for “点歌囚鸟” hit the old 12-round / 24-call
  caps after 19.6 seconds with the previous query still in NetEase's search
  box. That follow-up fix removes the caps entirely, makes repeated identical
  calls advisory-only, and changes `input_text` to replace by default with
  multiline support up to 8000 characters. Manual mock tests then completed
  13 tool rounds / 26 `read_screen` calls / 14 requests and verified
  `input_text` replaced Settings search content from `中文测试` to `替换测试`.
  A one-off NetEase probe filled `卦卦都是她` into the focused search box and
  then replaced it with `囚鸟`, ending with the input row reading `囚鸟`.
- The local manual loop was verified on the same Android 13 guest: Qwen2.5
  1.5B and Gemma 4 E4B both selected and ran the `open_settings` tool and
  opened Settings without LiteRT-LM's automatic loop. The inline task-card
  Compose tests passed (3 cases). A real DeepSeek relay turn from the chat UI —
  prompt “Use set_task_plan first with 3 steps, then open Settings and open
  Wi-Fi settings.” — showed the inline “分身正在操作” card and “第 1 / 3 步” in
  the message area below the user message about 3 seconds after sending, while
  the compact preview stayed near the top. The final reply described the
  Wi-Fi settings page and recorded 11.6 seconds at 48.0 tok/s. No crash
  occurred and the task card disappeared when the turn finished. 198 JVM
  tests passed at that point (the current suite has 209).
- Virtual-phone power was verified on the Samsung SM-F926N. With the running
  phone selected in chat, tapping **关机** changed the row to **开机** after
  about 3.1 seconds and removed the running notification; tapping **开机**
  returned to the running state about 16.4 seconds later. The picker row's own
  **关机**/**开机** button also worked directly in the sheet: it changed to
  stopped/running in about 2.9 s and 18.6 s respectively while leaving the row
  selected. The chat VM row's 3 Compose cases, the inline task card's 4 Compose
  cases and all 4 `CloudAgentE2ETest` cases passed. A real DeepSeek relay turn — prompt “Use
  set_task_plan first with 3 steps, then stop the virtual phone with vm_power,
  start it again with vm_power, and tell me the final state.” — logged
  successful `vm_power` calls for stop and start. The inline task card showed
  “第 2 / 3 步 · 正在关闭虚拟手机”, the row changed 关机 → 开机 → 启动中 →
  关机, and the final reply said the phone was running after 19.3 seconds. No
  crash occurred. The JVM suite now has 209 passing tests.
- Pause, cancel and continue were verified on the same Samsung SM-F926N with the
  real DeepSeek relay. In a fresh conversation the prompt “Use set_task_plan
  with 5 steps: check home, open Settings, open Network and internet, open
  WiFi settings, report. At each step call read_screen twice before moving on,
  and update set_task_plan for the next step. Complete all steps.” reached
  “第 2 / 5 步” after 7.5 s; tapping the card's **取消** produced “任务已取消。
  发送‘继续’可以从第 2 步接着执行。”. Sending `continue` opened the card at
  “第 2 / 5 步” again after 3.2 s and advanced to 3/5 at 6.5 s, 4/5 at 10.1 s,
  5/5 at 16.4 s, and a final reply at 17.5 s. In a second fresh task, tapping
  **自己操作** at 2.8 s (card at 第 1 / 5 步) put the full display in front; the
  cloud-agent log count stayed at 6 during a 6-second paused observation, then
  increased after returning with the display Console's bring-to-front flags.
  The task resumed and completed 36.7 s after returning (48.9 s total). No
  crash occurred. The 6 new JVM pause/checkpoint cases, 2 picker Compose
  cases, 4 task-card Compose cases, 3 chat power Compose cases and all 4
  `CloudAgentE2ETest` cases pass.
- Branding, the capybara icon and the language feature were verified on the
  Samsung SM-F926N with the final debug build installed over the existing app.
  The app drawer showed **机巧** with the original close-up capybara-and-yuzu
  icon on violet, and the in-app brand mark used the same mascot. The saved
  DeepSeek endpoint, installed models and virtual-phone data remained, and the
  VM started normally. `BrandingIdentityTest` (2 cases) covered localized app names
  (机巧 / Jiqiao), pairing copy, the launcher label and the ADB pairing
  name/CN `Jiqiao`. `AppLanguageTest` (3), `PilotLanguageUiTest` (3), the
  picker power tests (2), task-card tests (4), chat power tests (3) and
  `CloudAgentE2ETest` (4) passed after the final build; the JVM suite has 213
  passing tests, including 4 for the English copy catalogue.
- The language chooser was exercised on that phone. Its **跟随系统** entry
  cleared the per-app locale (`cmd locale get-app-locales` returned `[]`);
  **简体中文** stored `zh-CN`; **English** stored `en` and recreated the
  activity in English. English was audited on the drawer, home, local and cloud
  model pages, provider picker, virtual phones, ROM management, onboarding,
  preparation checklist, model picker, attachment and branch sheets, local
  test-run screen and performance sheet: no system-authored Chinese was left
  in those views. Switching back via the onboarding globe or the drawer
  restored the system Chinese UI. The action wording (“Take over”) and model
  page titles now match across these screens.
- Jiqiao 1.0.0 (versionName 1.0.0, versionCode 10000) was exercised on the
  same SM-F926N. In the English UI the real NetEase Cloud Music demo task
  completed in 34.0 s: it opened the app, searched for “Shape of You”, tapped
  the result and play, and reported that the playback timer advanced from
  00:00 to 00:02 of 03:53. The final English reply and the live player preview
  were captured in the demo video and screenshots. The 21 selected device
  tests and all 213 JVM tests pass on this build.
- New virtual phones now use `Library.Screen.host(context)` by default: the
  create flow passes the same host screen it shows in the sheet, and the
  default is the phone's full display resolution at its current density
  (1080 × 1920 at 420 dpi on the SM-F926N). Containers created earlier keep
  their stored 720 × 1280 @ 320 dpi setting. `ScreenHostTest` passed on the
  device, the Chinese and English create sheets showed “此手机的屏幕：1080 ×
  1920, 420 dpi（推荐）” / “This phone's screen: 1080 × 1920, 420 dpi
  (recommended)”, and the JVM suite now has 214 passing tests.
- The chat now has a real live virtual-phone preview instead of only the seeded
  task prototype's drawing. When the visible chat has messages and the selected
  virtual phone is running, `PilotPhonePreview` puts a small draggable window at
  the upper left. Its header strip drags (clamped to the safe drawing area) and
  tapping the picture opens the full display. It reuses the inherited
  `GuestPreview` surface path, including software rendering and guest rotation,
  and the existing lifecycle observer releases its surface when the activity is
  stopped, so the full display and the preview can hand the renderer over. The
  chat reserves top space for the card's default position, so a short newly
  started thread begins below it; scrolling longer threads can still pass
  underneath it. The preview is composited only on the chat screen; it is not
  persisted and not itself a system picture-in-picture window. The separate
  full virtual-phone display can enter Android system PiP as of 1.0.6. It does
  not feed pixels to the model; phone tools still read the accessibility hierarchy.
- The onboarding copy now describes the implemented behavior (tool-capable
  local models, the draggable upper-left live preview, and tapping it for full
  screen) instead of promising a right-corner preview or automatic
  dangerous-action confirmation. The drawer's prototype note, the model
  picker's capability labels and the empty-chat examples were updated to match
  the tools that are actually available.
- **+** opens 拍照 / 相册 / 文件. Images from the camera or picker are decoded
  with EXIF orientation, reduced to at most 1280 px, JPEG-compressed and kept
  in private `files/chat_attachments`; text files up to 256 KiB are read as
  UTF-8. Up to four attachments can be added and removed before sending.
- Cloud messages include image parts for OpenAI Chat, OpenAI Responses,
  Anthropic Messages and Gemini; text-file content is appended as an
  attachment block. Local chat rejects image attachments with an explanatory
  toast and accepts text files/ordinary text.
- Chat messages, conversation branches, task checkpoints and attachments
  referenced by saved messages persist across process death. Unreferenced
  image files are pruned on the next clean history load. The unsent composer
  draft and the transient live task card are not persisted.
- The seeded `PilotTaskScreen` demo remains in the source (progress card,
  mini phone, pause/stop, mid-task instructions) but no longer has a route
  from the chat home.

### Models

- Local models are downloaded as single `.litertlm` files from the public
  Hugging Face repositories listed in `docs/LOCAL-MODELS.md`. Each entry is
  pinned to a revision, byte size and SHA-256 digest. Directories are the
  app-private `files/models`. A `.part` file is kept on pause or process death
  and resumed with an HTTP Range request.
- A file becomes an installed model only after its size and SHA-256 digest
  match the catalogue. Installed files, the selected local default, the
  Wi-Fi-only setting and the local-only setting persist across restarts.
- Installed local models have a visible trash action with confirmation. The
  file is deleted and the row returns to **可下载到手机**; default selection
  falls back to another local model, then to a cloud endpoint. Deleting the
  last local model disables local-only mode.
- The local-only switch cannot be enabled before at least one local model is
  installed. The UI explains why if the user tries.
- The **试运行** button opens `PilotLocalModelRun` and uses the official
  LiteRT-LM 0.21.0 Android runtime on the selected GPU or CPU backend to send
  one short text prompt and show the returned text. The trial screen is
  separate from chat, reloads the model per run, and closes the engine after
  generation or cancellation. The model badge shows the backend actually used
  after a run.
- Local chat uses the same runtime in `LocalChat.complete`: it sends a compact
  transcript of the session text, uses the same GPU/CPU and performance
  settings, rejects image attachments, releases the engine after each reply,
  and clips text attachments/transcripts (12k/48k characters).
- A **性能调节** card on the local model page (and the slider button on the
  trial screen) opens a bottom sheet with 运行方式 (GPU/CPU), 思考预算,
  记忆长度 (context tokens), 候选词数量 (top-k), 候选词范围 (top-p), 随机性
  (temperature) and 推测解码加速 (speculative decoding). Defaults are GPU,
  temperature 1.0, top-k 64, top-p 0.95, context 4096, thinking budget 1024 and
  speculative decoding on. The choices are global for local models and persist
  in `pilot_model_prefs`.
- `LocalRuntime.inspect` reads each model file's `ModelInfo` before opening the
  engine. `supportedBackends(TEXT)` gates GPU, while `supportsThinking`,
  `hasSpeculativeDecodingSupport`, `isDynamicContext`, `maxContextTokens` and
  `supportsFunctionCalling` gate the remaining controls. Controls the current
  model does not advertise are disabled in the sheet and ignored by the
  runtime. `maxNumTokens` is sent only for dynamic-context models and clamped
  to their advertised maximum.
  The enabled thinking budget is clamped to the context after reserving the
  base output cap, passed through `ThinkingConfig`, and included in the output
  limit. `SpeculativeDecodingConfig(ON)` is requested only for models
  advertising an MTP drafter.
- Model metadata reported on the test device: all three installed files
  (Gemma 4 E4B, Qwen2.5 1.5B and DeepSeek-R1 Distill) support CPU and GPU.
  Gemma 4 E4B reports dynamic context up to 4096 tokens, thinking and
  speculative decoding; Qwen2.5 and DeepSeek-R1 report a fixed 4096-token
  context and neither of those two options. Gemma 4 E4B and Qwen2.5 1.5B
  advertise function calling; DeepSeek-R1 Distill does not. Gemma 4 E2B was
  not installed during that check and was not probed. DeepSeek-R1 may emit
  reasoning as ordinary text even though its metadata does not expose a
  thinking mode.
- Engine setup tries the requested backend, then CPU when a GPU attempt was
  eligible but failed, and retries plain decoding if a speculative-drafter
  initialization failed. The actual backend and any warning are returned to the
  UI; chat records them in **会话统计**, and the trial screen shows the badge
  and notice.
- Cloud endpoint configuration is real. The cloud list is stored encrypted in
  `pilot_cloud_endpoints`; its “+” opens a provider picker (DeepSeek, Qwen,
  Kimi, GLM, Doubao, SiliconFlow, OpenAI, Anthropic, Gemini, OpenRouter, xAI
  and three custom protocol types). Each provider form has API Key, optional
  display name, advanced base URL, a searchable model selector populated from
  the provider's fetched model list, and a “连接” action; there is no
  free-text model-name field. The key page link opens the provider's site.
- The form fetches models automatically once an API Key and valid base URL are
  present (debounced), with a **刷新** action to retry. Requests use the
  format-appropriate endpoint: `GET {base}/models` for OpenAI Chat and OpenAI
  Responses, `/v1/models` for Anthropic, and `/v1beta/models?key=` for Gemini.
  For custom OpenAI Chat/Responses roots, `{base}/models` is tried first and
  `{base}/v1/models` second; when the versioned candidate succeeds the form
  rewrites the base URL to `{base}/v1` so later chat requests use the same
  prefix. HTTP 401/403 stops discovery; other failures or an empty list allow
  the next candidate. Model IDs are read from a top-level array or `data`,
  `models` or `result`, and JSON error envelopes returned with HTTP 200 are
  treated as failures. Only the returned collection is read; pagination is
  not followed.
- The selector filters the fetched models as the user types. Changing the API
  Key or base URL clears the fetched choices. A single returned model is
  selected automatically; with several models the user must choose one before
  connecting or saving. An existing endpoint initially shows its saved model
  as the current choice while the refresh is in flight.
- **连接** re-fetches the model list and requires the selected model ID to be
  present in that fresh list. A successful JSON 2xx response then marks the
  endpoint connected and saves it. On failure the error is shown and “仅保存，
  不测试连接” saves it as **已保存** instead; a new endpoint can only use that
  action after a model list was obtained and a model selected. Built-in
  providers require HTTPS; custom providers may use HTTP with a cleartext
  warning. OpenRouter is also checked through its authenticated `GET /key`
  endpoint because its `/models` list is public.
- Endpoint cards and the edit form expose delete with confirmation. Deleting
  a default endpoint falls back to an installed local model if possible,
  otherwise to another cloud endpoint or no default.
- API keys are encrypted at rest with Android Keystore AES-256-GCM and stored
  only as ciphertext plus IV. They are held in plaintext only in memory for
  requests, never written to logs, and redacted from server error details.
  Endpoint metadata, selected default and keys persist across restarts.

## Known limitations of the preview

- Scheduled tasks use Android AlarmManager and a foreground `PilotActivity`
  launch. Without exact-alarm access the system can delay them; force-stopping
  the app, vendor battery restrictions, revoked permissions or boot timing can
  delay or skip a run. Missed one-time tasks are not replayed, and the
  scheduled prompt uses whichever default model is configured when it fires.
  Alarm scheduling is limited to once and daily; there is no weekday, monthly
  or cron-style repeat.
- ZIP backup/restore covers Jiqiao's own chat snapshot, text attachments and
  images. Markdown exports cannot be imported. Imported backups are validated
  with size/entry limits but are not authenticated or encrypted, so treat a
  backup file as untrusted input and keep it private.
- Device identity profiles are limited to three Android 13 identities. They
  rewrite the manifest-backed identity properties and existing identity lines
  in the image's text property files (build description/date, partition
  build/product labels, some debug flags and sensor vendors), keeping
  originals for **Nestbox default**. They also set `ro.boot.qemu=0`,
  `ro.kernel.qemu=0`, `ro.hardware=qcom` and `ro.hardware.egl=adreno`,
  supported on this image by copies of its ranchu init/HWC/EGL modules and
  the harmless fstab. On Android 12+ the guest hook and helper restore
  `ro.boot.qemu=0` after ClipboardService initializes its clipboard bridge and
  restart the emulated camera provider; host↔guest clipboard sync was verified
  both ways on Android 13 and 14, and the Android 13 profile kept
  `Build.IS_EMULATOR=false`, 3 camera devices and the active fingerprint
  provider. CPU ABI and kernel internals remain virtual,
  `ro.bootloader` remains `unknown`, `ro.boot.selinux` cannot be set by a
  profile and remains `permissive`, and Goldfish HAL services plus
  `ro.hardware.vulkan=ranchu` remain. Other generic HAL lookups still have no
  aliases.
  Apps can still detect the virtual environment and this cannot satisfy Play
  Integrity or anti-cheat checks. Soda Music still shows its own version/risk
  block after these changes (even after clearing its app data and passing
  its first-run consent); it had reached the consent page after the 1.0.11
  identity spoofing, but the later block returned during app initialization.
  Three Android 13 identities are supplied.
- The upstream Android 14 ROM image does not include the camera HAL libraries;
  its camera service reports 0 cameras. The fingerprint provider runs. This is
  an image limitation, not an effect of these identity aliases; the Android 13
  image with a spoofed profile enumerates 3 cameras.
- System picture-in-picture applies to `DisplayActivity` (the full virtual
  phone display), not to the in-app chat preview. It depends on the device's
  PiP support and PiP app-op; the FPS overlay and panel are hidden while in PiP.
- Upstream 0.7.4 added the Android 14 ROM (64-bit only); the Android 9, 12 and
  13 builds from 0.7.3 and the unchanged Android 11 build remain current. A
  virtual phone keeps the ROM build it was created from, so guest-side fixes
  require creating a new phone with the newer ROM; data inside the old virtual
  phone is not migrated automatically. Host-side runtime fixes apply to
  existing phones after updating the app and restarting them.
- The update check does not download an APK. Under a GitHub API rate limit it
  falls back to the public Atom feed, which lacks the asset/ROM list, so ROM
  updates are skipped and the Pilot dialog says so. Nestbox 0.7.2–0.7.4's
  in-app self-updater and check-on-open behavior are intentionally not
  included; Jiqiao keeps its own explicit check and release channel.
- Phone operation supports local models whose metadata advertises function
  calling (the installed Qwen2.5 1.5B and Gemma 4 E4B do; DeepSeek-R1 Distill
  does not) and cloud models/relays that honor the tools/function definitions
  sent for OpenAI-compatible Chat Completions, OpenAI Responses, Anthropic
  Messages or Gemini. Cloud tool use depends on the provider, model and relay;
  tool-less endpoints fall back to plain text chat with a notice, and there is
  no cloud capability discovery. Local LiteRT-LM and OpenAI-compatible Chat
  Completions replies stream; OpenAI Responses, Anthropic Messages and Gemini
  still use complete responses. The retained seeded `PilotTaskScreen` preview
  is still not wired. Risk confirmation is a heuristic prompt covering
  payment, delete, send, call, account, permission and security actions; it is
  not a complete safety system. The composer's send button becomes a stop
  control for every in-flight reply, and phone task cards have 取消. There is no
  persistent agent memory beyond saved conversations and the last phone-plan
  checkpoint, and no screenshot/vision observation or model-facing live
  preview. The chat preview is an in-app draggable view, not itself a system
  PiP window; the separate full virtual-phone display can enter Android system
  PiP (1.0.6). The gate can miss unlabeled custom-drawn controls or unusual
  wording and can show false positives for navigation rows; it is not a
  security boundary. `input_text` replaces the focused
  field by default, supports up to 8000 characters and line breaks, and masked
  password fields cannot be content-verified. Cloud tool loops have no fixed
  step cap, so a stuck model can keep using the provider's API quota until it
  finishes, errors out or the app is force-stopped. Stopping a virtual phone
  manually from chat, the picker or the manager cancels any active reply bound
  to that phone before stopping it; an agent's own `vm_power(stop)` call is
  allowed to finish its loop. Manual power-off has no confirmation dialog.
  Leaving and re-entering chat with a stopped selected VM still auto-starts it.
  Pause/resume is cooperative: one tool action already running may finish, the
  checkpoint is persisted with the conversation, including the completed-action
  count and last completed action, and the resume instruction relies on the
  model following the system prompt rather than a hard tool-level guard. Only
  the chat **自己操作** button triggers the takeover pause; tapping
  the preview or opening the display from management does not. App-name
  lookup relies on built-in aliases for system apps and labels read from
  third-party APKs; split-only localizations or apps not installed in the guest
  may fall back to requiring a package name. The tools run as guest root
  through `GuestShell` and can change the virtual phone's data; a successful
  input event only means the command was accepted, not that the intended screen
  changed. Small local models can choose the wrong control or fail a multi-step
  task; their 4096-token context, not a fixed step count, is the practical limit.
  The local loop has no fixed step cap either, so a stuck model is bounded only
  by context and latency. The task card exists inline in the chat thread, not
  as a system overlay or in the full-display activity; a total-step display
  requires the model to call `set_task_plan` (otherwise the card shows only the
  action count). Screen reading still depends on
  the guest exposing an accessibility tree: protected windows or apps with no
  accessible hierarchy cannot be inspected, and very fast animations can leave
  a snapshot one moment behind. The stock-command fallback can still cost about
  ten seconds on a continuously animating screen.
- Local downloads are in-process (no WorkManager/foreground service), so a
  download pauses if the app process is killed and resumes from its `.part`
  file when restarted. Local chat/trial use text input and allow GPU or CPU
  selection, with automatic CPU fallback; local image/audio input and NPU
  backends are not exposed. The trial screen has no tools. Thinking-budget and
  speculative-decoding controls only take effect on models whose metadata
  supports them. The pinned DeepSeek-R1 and Qwen2.5 files have a fixed
  4096-token context, and Gemma 4 E4B's dynamic context tops out at 4096 with
  this file, so larger values offered by other assistant UIs are not available
  here.
- Earlier preview builds kept chat history, pending requests and draft
  attachments in memory and cleared copied images on the next start; the
  1.0.3 through 1.0.7 builds persist the conversation, checkpoint and
  referenced attachments described above. Cloud endpoints/keys, default model,
  local model files, Wi-Fi-only and local-only settings and local-inference
  performance settings still persist.
- Local LiteRT-LM and OpenAI-compatible Chat Completions replies are streamed;
  OpenAI Responses, Anthropic Messages and Gemini still use complete
  responses. First-token latency is recorded only for replies that emitted
  streamed chunks; the visible `tok/s` is an average over
  total call time and is omitted when the model/provider reports no output
  token count. Local speed includes model loading time.
- Built-in cloud providers were validated by protocol/unit tests and a
  mock-HTTP endpoint on-device; no live third-party account was used during
  development. Users should test a real key with each provider. Cloud-side
  tool-calling and vision capability detection are not implemented; a
  provider's model may reject image parts. Model lists come directly from the
  provider; only the first returned collection is read and pagination is not
  followed.
- Custom endpoints may use HTTP only with an explicit warning in the form;
  “仅保存” endpoints are not verified until used. Model names cannot be typed
  manually: a new endpoint requires a usable provider model-list route, and a
  gateway without one cannot be configured in the current preview. Keys are
  in memory while the app process runs.
- Signed official ROM downloads/imports and installed-ROM deletion are
  supported in the new UI; the unsigned-ROM confirmation flow exists only in
  the inherited manager.
- When a ROM import is unsigned, the new ROM screen reports the job's pending
  confirmation state but does not offer a “continue unsigned” button yet.
- The legacy Nestbox manager source remains, but its drawer entry was removed
  and its launcher filter is gone. Display and VM notification home actions
  route to `PilotActivity`. The inherited update check points at this
  repository; GitHub Releases carry the signed APK, while official ROM
  downloads continue through the new ROM management and the upstream Nestbox
  release pages.
