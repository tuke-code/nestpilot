# 机巧 · Jiqiao

[![CI](https://github.com/tuke-code/nestpilot/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/tuke-code/nestpilot/actions/workflows/ci.yml)
[![Release](https://github.com/tuke-code/nestpilot/actions/workflows/release.yml/badge.svg)](https://github.com/tuke-code/nestpilot/actions/workflows/release.yml)
[![GitHub release](https://img.shields.io/github/v/release/tuke-code/nestpilot)](https://github.com/tuke-code/nestpilot/releases/latest)

<p align="center"><img src="docs/assets/jiqiao/icon.png" width="128" height="128" alt="机巧图标：紫罗兰底的柚子水豚"></p>

**Android 虚拟手机里的 AI 操作员。** 用自然语言说出目标，支持工具调用的本地或云端模型会在虚拟手机里打开应用、读取屏幕、点击、输入、滑动并确认结果。

机巧（Jiqiao）是基于 [Nestbox](https://github.com/BrainCluster/nestbox) 代码库的**独立项目**，不是 Nestbox 的功能。拆分与署名事宜已和 Nestbox 维护者在 [BrainCluster/nestbox#35](https://github.com/BrainCluster/nestbox/issues/35) 中沟通。

**状态：1.0.1** — 首个公开版本系列，基本可用，但仍处于早期。详见[已知限制](#已知限制)。

[English](README.md) · [下载最新 APK](https://github.com/tuke-code/nestpilot/releases/latest) · [1.0.1 更新说明](docs/releases/1.0.1.md)

## 演示：让 AI 在虚拟手机里点歌

本次录制使用的提示词：

> Open NetEase Cloud Music com.netease.cloudmusic on the virtual phone and play Shape of You by Ed Sheeran.

[![演示视频：机巧操作虚拟手机里的网易云音乐](docs/assets/jiqiao/demo.gif)](docs/assets/jiqiao/demo.mp4)

模型在 Android 13 虚拟手机里打开了网易云音乐，搜索“Shape of You”，开始播放，并确认播放进度条在前进。操作过程中，对话里会显示三步任务计划和实时进度，左上角小窗实时显示虚拟手机画面。

**完整视频：**[docs/assets/jiqiao/demo.mp4](docs/assets/jiqiao/demo.mp4) — 29.8 秒，720×1280，无声音，加速 1.5 倍。视频没有录取音频，歌曲本身的音频也不包含在视频里。

## 界面截图（英文界面）

| 对话首页 | 任务进行中 | 模型 |
|---|---|---|
| <img src="docs/assets/jiqiao/home-en.png" width="240" alt="英文对话首页"> | <img src="docs/assets/jiqiao/task-en.png" width="240" alt="手机任务卡和实时虚拟机预览"> | <img src="docs/assets/jiqiao/models-en.png" width="240" alt="本地与云端模型设置"> |
| **虚拟手机** | **语言选择** | **新手引导** |
| <img src="docs/assets/jiqiao/phones-en.png" width="240" alt="英文虚拟手机列表"> | <img src="docs/assets/jiqiao/language-en.png" width="240" alt="跟随系统、简体中文与 English 语言选择"> | <img src="docs/assets/jiqiao/onboarding-en.png" width="240" alt="英文新手引导"> |

| 云端服务商选择 | 准备清单 |
|---|---|
| <img src="docs/assets/jiqiao/providers-en.png" width="240" alt="英文云端服务商选择"> | <img src="docs/assets/jiqiao/setup-en.png" width="240" alt="英文准备清单"> |

## 功能

- **真实手机操作。** 支持工具调用的本地或云端模型可以调用这些工具：`open_app`、`close_app`、`read_screen`、`tap_text`、`tap`、`swipe`、`input_text`、`press`、`open_settings`、`set_task_plan`、`vm_power`。屏幕内容通过虚拟手机的无障碍层级读取，不依赖预览图。
- **任务计划和进度可见。** 任务进行时，对话里会显示任务卡：模型给出的步骤、当前动作和进度条。任务卡是对话内容的一部分，随消息一起滚动。
- **暂停、取消、继续。** 点「自己操作」后 AI 暂停，把虚拟手机交给你；返回后继续。任务可取消，之后能从最后完成的步骤继续。关闭目标虚拟手机也会取消当前任务。
- **任务守护。** 手机操作会比较执行前后的无障碍屏幕；相同操作重复次数过多、连续失败或连续操作后界面没有变化时，任务会暂停而不是一直执行。暂停检查点卡片显示已保存的计划和已完成操作数，并提供一键「继续执行」按钮。模型返回空回复时会自动重试一次；第二次仍为空则暂停并说明错误。
- **操作记录。** 回复下方的「操作记录」按钮会列出每个手机操作的工具、结果、验证状态和简短的操作前后屏幕内容。记录随对话保存，并包含在 Markdown 导出中（只导出文本，不导出截图）。
- **对话和任务可恢复。** 对话、分支、选中的虚拟手机和最后一个手机任务检查点保存在应用私有存储中。应用进程结束后，对话和检查点会恢复；未完成的回复会标记为中断，应用不会自行重放动作。发送「继续」或「Continue」后，模型会先读取屏幕，再结合保存的步骤和已完成动作继续执行。被已保存消息引用的图片附件会保留。
- **对话管理。** 可删除单条对话、清空全部对话，或通过系统文件选择器把全部对话导出为 Markdown 文件。删除或清空会同步移除对应的任务检查点、分支记录和不再引用的图片附件；未发送草稿中的附件会保留。Markdown 导出包含消息正文、附件名称、文本附件内容、回复统计和未完成任务检查点，但不包含图片文件本身。
- **实时虚拟机预览。** 对话里有消息且目标虚拟手机运行时，左上角会显示可拖动的小窗；点小窗可打开完整虚拟手机画面。
- **本地和云端模型。** 可下载公开的 LiteRT-LM 模型在本机用 GPU 或 CPU 推理，并按模型能力调节性能设置；也可配置 DeepSeek、Qwen、Kimi、GLM、豆包、SiliconFlow、OpenAI、Anthropic、Gemini、OpenRouter、xAI 或自定义端点。API Key 在手机上用 Android Keystore 加密保存。
- **工具调用。** 支持函数调用的模型可以真实操作手机；如果云端中转拒绝 `tools` 字段，应用会退回普通对话，并明确说明没有操作虚拟手机。
- **虚拟手机和 ROM 管理。** 创建、启动、停止、打开、删除虚拟手机，导入或下载 Nestbox 官方 ROM。新建的虚拟手机会沿用这台手机自身的完整分辨率和当前屏幕密度（在虚拟机支持该尺寸时），创建窗口会直接显示具体规格。Nestbox 运行时已经打包在机巧里，不需要另装 Nestbox App。在机巧发布自己的 ROM 构建前，官方 ROM 仍从[上游发布页](https://github.com/BrainCluster/nestbox/releases)下载。
- **安全确认。** 付款、删除/清空/卸载、发送/发布、拨打/通话、账号、权限以及密码/安全设置等操作会先弹出应用内确认；敏感页面上的确认或保存按钮，以及这些页面上的坐标点击也会继承页面风险。取消、返回、点空白、应用退到后台或 90 秒超时都会拒绝执行。这只是启发式保护，不是通用的安全系统。
- **附件。** 相机照片、相册图片和 UTF-8 文本文件可以附加到消息中；模型支持时最多每条消息 4 个附件，文本附件最大 256 KiB。
- **流式输出与停止。** 本地 LiteRT-LM 回复会边生成边显示文字；OpenAI 兼容 Chat Completions 的云端回复和手机代理回复也会流式传输。任何回复进行中，发送按钮都会变成「停止生成」，停止后保留已经生成的部分文字。其他云端协议，以及忽略 `stream` 的中转，继续使用完整响应。统计会显示实测用时、服务商或执行器报告的输出 token 数，以及真正收到流式片段时的首字延迟。
- **界面语言。** 设置入口在侧边栏，以及引导页和准备页右上角；提供**跟随系统 / 简体中文 / English**，切换立即生效。中文系统跟随系统时使用简体中文，其他系统语言回退到英文。
- **原创图标。** 紫罗兰底上的水豚，头顶一颗柚子。

## 下载安装

1. 从 [Releases 页面](https://github.com/tuke-code/nestpilot/releases/latest)下载最新 APK；1.0.1 的文件名是 `jiqiao-1.0.1.apk`。
2. APK 支持 Android 10 及以上（API 29）的 arm64-v8a 设备。首次启动的手机检查会判断这台手机能否运行 Nestbox 虚拟手机；本地模型还需要额外的存储空间和内存。
3. 官方 ROM 不随 APK 打包。进入 **虚拟手机 → ROM 管理** 下载官方 Nestbox ROM 或导入 `.nbrom` 文件，然后创建虚拟手机。进入对话时，如果准备好的目标虚拟手机处于停止状态，应用会自动启动它。

包名是 `org.nestpilot.app`，所以机巧可以和 Nestbox（`org.nestbox.app`）同时安装。机巧正式版使用机巧自己的发布签名，证书 SHA-256 指纹为 `7b46213d0ba586ea7459519186a29a7b2cd9c394dda1c4023b635c34d1031be2`。之前的本地调试版签名不同，安装正式版前需要先卸载一次；卸载会清除应用数据。以后的机巧版本会继续使用同一把发布密钥，升级可保留数据。每个发布页会附 APK 的校验值，签名与发布细节见 [docs/RELEASE.md](docs/RELEASE.md)。

## 语言

侧边栏和新手引导、准备清单右上角的地球按钮都可以选择 **跟随系统 / 简体中文 / English**。Android 13 及以上通过应用级 `LocaleManager` 保存，Android 10–12 使用应用偏好设置并包装 Context。继承自 Nestbox 的页面沿用 Android 字符串资源；新版机巧界面另有一层英文文案，覆盖标签、弹窗、错误、Toast、无障碍描述和手机操作进度。用户输入和模型回复不会被改写。Android 13 及以上也可在系统的“应用 → 机巧 → 语言”中修改。

## 构建与测试

依赖与 Nestbox 相同：JDK 17、Android SDK 36、NDK 29.0.14206865、CMake 3.31.6、Python 3、Rust 1.100.0（含 Android targets）和 `cargo-ndk` 4.1.2。Linux 上 ANGLE 通过 Chromium depot_tools 从固定版本源码构建；GitHub Actions 工作流会安装并固定这些工具。

```powershell
python tools/nb.py build
# 输出：app/build/outputs/apk/debug/app-debug.apk

./gradlew :app:testDebugUnitTest
```

只运行 `./gradlew :app:assembleDebug` 只能得到一个快速 UI 构建；没有 `tools/nb.py build` 打包进去的运行时程序，虚拟手机无法启动。原生构建细节见[上游 Nestbox README](README.nestbox.md) 和 [docs/specs/release.md](docs/specs/release.md)。

## CI 与发布

每次推送到 `main` 和每个 Pull Request 都会运行 [.github/workflows/ci.yml](.github/workflows/ci.yml)：

- **CI / rust** — 对 runtime workspace 运行 `cargo fmt --check`、`cargo clippy` 和 `cargo test`。
- **CI / apk** — 用固定工具链构建原生运行时和调试 APK。

推送 `v*` 标签会运行 [.github/workflows/release.yml](.github/workflows/release.yml)（**Release / apk**）：它用和 CI 相同的固定工具链构建未签名 release APK，用保存在仓库 Secrets 中的机巧发布密钥签名，生成 `SHA256SUMS`，并发布 GitHub Release。配置好签名 Secrets 后不需要手工构建或上传 APK。详见 [docs/RELEASE.md](docs/RELEASE.md)。

## 已知限制

- 对话记录保存在应用私有存储中，未单独加密。Markdown 导出包含文字和附件名称，但不包含图片文件本身，目前也还没有从导出文件导入恢复的功能。
- 手机操作依赖支持工具调用的模型和服务商。小模型可能很慢或点错控件；当前本地模型上下文最高 4096 token。
- 确认规则基于常见风险文字和页面信号，自绘控件、少见的措辞以及工具层之外的动作可能漏掉；它不是安全边界。
- 本地聊天目前只接受文本附件；云端图片输入需要支持视觉的模型。本地试运行页只测文本推理，不带工具。
- 流式输出已支持本地 LiteRT-LM 和 OpenAI 兼容 Chat Completions；OpenAI Responses、Anthropic Messages 和 Gemini 仍使用完整响应。不同任务之间没有 Agent 记忆。
- 对话里的实时小窗是应用内浮窗，不是 Android 系统画中画。
- 继承自 Nestbox 的旧管理器在正常流程中保持隐藏；应用仍使用内置的 Nestbox 运行时，升级兼容规则见 [docs/CHANGES-FROM-NESTBOX.md](docs/CHANGES-FROM-NESTBOX.md)。

## 致谢与许可

机巧基于 **Nestbox by BrainCluster and contributors**。上游运行时、ROM 签名信息、许可义务和署名均保留。上游 README 原文保存在 [README.nestbox.md](README.nestbox.md)。

- 机巧新增代码：**GPL-3.0-or-later**，见 [LICENSE](LICENSE) 和 [CREDITS.md](CREDITS.md)。
- 本地推理使用 Apache-2.0 的 LiteRT-LM 运行时；模型来源、固定版本和许可见 [docs/LOCAL-MODELS.md](docs/LOCAL-MODELS.md)。
- 云端服务商的请求格式和密钥存储见 [docs/CLOUD-PROVIDERS.md](docs/CLOUD-PROVIDERS.md)。
- 相对上游 Nestbox 的改动清单见 [docs/CHANGES-FROM-NESTBOX.md](docs/CHANGES-FROM-NESTBOX.md)。
- 上游项目：[BrainCluster/nestbox](https://github.com/BrainCluster/nestbox)。
