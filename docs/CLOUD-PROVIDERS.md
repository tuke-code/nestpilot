# Cloud providers, protocols and key storage

NestPilot talks directly to the cloud service chosen by the user. It has no
NestPilot relay server. The provider names below are presets for public APIs;
each service and model remains subject to its owner's terms and licences.

## Provider presets

| Preset | Protocol | Default API base | Create a key |
| --- | --- | --- | --- |
| DeepSeek | OpenAI Chat Completions | `https://api.deepseek.com/v1` | <https://platform.deepseek.com/api_keys> |
| Qwen | OpenAI Chat Completions | `https://dashscope.aliyuncs.com/compatible-mode/v1` | <https://bailian.console.aliyun.com/> |
| Kimi | OpenAI Chat Completions | `https://api.moonshot.cn/v1` | <https://platform.moonshot.cn/console/api-keys> |
| GLM | OpenAI Chat Completions | `https://open.bigmodel.cn/api/v1` | <https://open.bigmodel.cn/usercenter/apikeys> |
| Doubao | OpenAI Chat Completions | `https://ark.cn-beijing.volces.com/api/v3` | <https://console.volcengine.com/ark> |
| SiliconFlow | OpenAI Chat Completions | `https://api.siliconflow.cn/v1` | <https://cloud.siliconflow.cn/account/ak> |
| OpenAI | OpenAI Chat Completions | `https://api.openai.com/v1` | <https://platform.openai.com/api-keys> |
| Anthropic | Anthropic Messages | `https://api.anthropic.com` | <https://console.anthropic.com/settings/keys> |
| Gemini | Gemini generateContent | `https://generativelanguage.googleapis.com` | <https://aistudio.google.com/app/apikey> |
| OpenRouter | OpenAI Chat Completions | `https://openrouter.ai/api/v1` | <https://openrouter.ai/settings/keys> |
| xAI | OpenAI Chat Completions | `https://api.x.ai/v1` | <https://console.x.ai> |
| Custom (OpenAI-compatible) | OpenAI Chat Completions | user supplied | — |
| Custom (OpenAI Responses) | OpenAI Responses | user supplied | — |
| Custom (Anthropic-compatible) | Anthropic Messages | user supplied | — |

The base URL is editable under **高级设置**. Built-in presets must use
`https://`. Custom presets may also use `http://` for local or LAN services;
the UI then warns that the key and conversation will be sent in cleartext.
The manifest enables cleartext traffic so those explicitly configured custom
endpoints work; built-in providers are rejected by the form if changed to
HTTP.

For either custom OpenAI protocol, a bare base URL is probed at
`{base}/models` and then `{base}/v1/models` for model discovery. If the
versioned candidate succeeds, the form updates the base URL to `{base}/v1`
so chat and responses requests use the same working prefix.

## Request protocols

- **OpenAI-compatible**: `POST {base}/chat/completions` with
  `Authorization: Bearer <key>`. Images use `image_url` data URLs; text files
  are embedded as text. Model fetch/check: `GET {base}/models`.
- **OpenAI Responses**: `POST {base}/responses` with `Authorization: Bearer`;
  input items use `input_text` and `input_image`. Model fetch/check:
  `GET {base}/models`.
- **Anthropic**: `POST {base}/v1/messages` with `x-api-key` and
  `anthropic-version: 2023-06-01`; images use base64 `image` content blocks.
  Model fetch/check: `GET {base}/v1/models`. A base that already ends in `/v1`
  or `/v1/messages` is handled without doubling the path.
- **Gemini**: `POST {base}/v1beta/models/{model}:generateContent?key=...` with
  `system_instruction`, `contents` and base64 `inline_data` parts. Model
  fetch/check: `GET {base}/v1beta/models?key=...`.

The chat composer sends the whole current conversation, excluding pending
or error assistant messages. Adjacent messages from the same role are merged
so providers that require alternating roles do not reject a turn after a
failed request.

## Phone tools and function calling

When a target virtual phone is selected, cloud chat also sends the nine
phone-action tool definitions from `PHONE_TOOL_JSONS` plus the `set_task_plan`
and `vm_power` tools. Each protocol uses its native shape:

- **OpenAI-compatible Chat**: `tools: [{type:"function", function:{name,
  description, parameters}}]`. An assistant message's
  `tool_calls` are replayed on the next request, followed by `role:"tool"`
  messages with the matching `tool_call_id`. `reasoning_content` returned by
  compatible reasoning models is preserved on the replayed assistant message.
- **OpenAI Responses**: flat `type:"function"` tools. The response's `output`
  items are replayed as input items, followed by `type:"function_call_output"`
  items keyed by `call_id`.
- **Anthropic Messages**: `tools: [{name, description, input_schema}]`.
  Assistant content blocks (including `tool_use` and any thinking blocks) are
  replayed verbatim, followed by user `tool_result` blocks keyed by
  `tool_use_id`.
- **Gemini**: `tools: [{function_declarations: [...]}]`. The model's content
  parts (including `functionCall` and `thoughtSignature`) are replayed, and
  results are sent back as user `functionResponse` parts.

`CloudAgent` routes every requested call through `AgentToolExecutor`. Phone
actions use the same `PhoneTools` and `VirtualPhone` path as local chat, so the
same blocking payment confirmation dialog applies. `set_task_plan` updates the
shared `PhoneTaskReporter` for the inline task card and never touches the
virtual phone. `vm_power` controls the whole virtual phone's start/stop state
through `AndroidVirtualMachinePower`/`VmClient`, waits for the resulting state
and returns it without touching the guest UI or host phone. There is no fixed
model-request or tool-call budget; repeated
identical calls with the same arguments only add an advisory `loop_hint` to the
tool result and still execute. It sums provider-reported output tokens over
rounds, and stops with a readable error if a truncated response contains tool
calls. Because no step cap is imposed, a model that keeps calling tools can keep
consuming the provider's API quota. If the first request fails
with a tool-related HTTP 400/404/422/501 from the endpoint, it retries once
without tools and appends a note that no virtual phone was operated. Provider
streaming and model-capability preflight are not implemented; support must come
from the selected model and relay.

Both agent loops await a shared `PhoneTaskPauseGate` before each model round and
before each tool call. The chat's **自己操作** action pauses the gate while the
full display is open, and returning to the chat resumes it. When a task with a
reported plan is cancelled or fails, `PilotData` keeps a `PhoneTaskResume`
checkpoint. Sending **继续** (or `continue` / `resume`) in the same conversation
with the same target passes that checkpoint to `CloudAgent` as `resumeTask`;
the task card is initialised at the saved step and the resume instructions are
appended to the system message. The checkpoint is local and in memory only.

Tool results are sent to the selected cloud service. They include text read
from the virtual phone's screen (`read_screen` elements), app names, errors and
the other JSON results returned by the nine phone-action tools. The
`set_task_plan` result carries only the displayed plan and never reads the
phone. The live preview's pixels are not uploaded by this path.

When a response contains usage data, NestPilot reads output token counts for
the chat statistics: OpenAI Chat `usage.completion_tokens` (or
`usage.output_tokens`), OpenAI Responses and Anthropic `usage.output_tokens`,
and Gemini `usageMetadata.candidatesTokenCount`. The conversation action row
shows elapsed time and an average `tok/s` when a count is present; otherwise
only elapsed time is shown. No first-token latency is available because
requests are currently non-streaming.

## Model discovery and selection

Endpoint forms have no free-text model-name field. Once an API Key and a valid
base URL are present, the form requests the provider's model list (after a
short debounce) and fills a searchable dropdown; **刷新** requests it again.
Changing the API Key or base URL clears the previous choices. A single
returned model is selected automatically; otherwise the user picks a model
before connecting or saving. An existing endpoint initially shows its saved
model as the current choice while the automatic refresh runs.

Model IDs are parsed from a top-level JSON array or from `data`, `models` or
`result`, accepting string items or objects with `id`, `name` or `model`
(Gemini prefers `name` and strips a `models/` prefix). JSON error envelopes
returned with HTTP 200 are treated as failures. Only the returned collection
is read; pagination is not followed.

For custom OpenAI Chat and OpenAI Responses endpoints, a bare base URL tries
`{base}/models` first and `{base}/v1/models` second. If the second candidate
succeeds, the form writes `{base}/v1` back to the base URL so subsequent chat
requests use the same prefix. Built-in presets and already versioned or
endpoint-specific custom paths use one format-appropriate candidate. HTTP
401/403 ends discovery immediately; other failures or an empty model list
allow the next candidate. HTTP 2xx JSON error envelopes reported by gateways
are treated as failures in both discovery and chat.

## Attachments

- At most four attachments per user message.
- Camera results and picked images are decoded with EXIF orientation applied,
  scaled to at most 1280 px, JPEG-compressed and kept in app-private storage.
  Cloud vision models receive them as base64 image parts. The local model
  chat path currently rejects images because only text input is wired.
- Text files up to 256 KiB are stored as session text and appended to the
  prompt as an attachment block. For local chat, each attachment is clipped
  at 12,000 characters and the transcript at 48,000 characters.
- Other binary formats are not parsed; only images and recognised text files
  are accepted by the picker.

Local models use separate sources and the LiteRT-LM runtime; see
[LOCAL-MODELS.md](LOCAL-MODELS.md).

## API key storage

- Endpoint metadata and API keys are stored in app-private
  `SharedPreferences` (`pilot_cloud_endpoints`).
- Each key is encrypted with a random IV using AES-256-GCM. The encryption key
  is generated in and never leaves the Android Keystore.
- The stored JSON contains only the `encryptedKey` ciphertext, not the raw key.
  Endpoint names, base URLs, model IDs and provider IDs are normal JSON.
- Keys are held as plaintext only in memory while NestPilot is running and are
  placed only in the request header/query for the endpoint the user selected.
  They are not written to logs; HTTP error detail is redacted before being
  shown in the UI. Deleting an endpoint removes it from the saved list.
- Invalid/undecryptable entries are skipped on load rather than restored with
  a broken key.

## Connection check and saving

**连接** validates required fields, then re-fetches the provider's model list
and requires the selected model ID to appear in that fresh list. When that
passes, HTTP 2xx with a parseable JSON model list marks the endpoint connected
and saves it. The connection check does not consume chat tokens. It confirms
that the model is advertised by the endpoint, not that every request
parameter or vision capability is supported.

Two provider-specific details are handled: OpenRouter's built-in preset checks
the authenticated `GET /key` endpoint after its model-list check because its
`/models` list is public, and JSON error envelopes returned with HTTP 200
(for example a GLM `{"code":401,"msg":"...","success":false}` response) are
treated as failures in discovery, connection checks and chat parsing. Error
messages are redacted before display.

If the check fails, the error is shown and **仅保存，不测试连接** becomes
available. That stores the endpoint with status **已保存** rather than
**已连接**. The free-text model field has been removed: a new endpoint cannot
be saved until the form has fetched a model list and the user has chosen a
model, including through the save-without-test path. Gateways without a
usable model-list endpoint are therefore not supported in this preview.
Built-in provider defaults use HTTPS; custom endpoints may use HTTP with the
cleartext warning described above.

## Verification record

On 2026-12-30 the following were checked:

- JVM tests cover provider presets, URL builders for all four protocols,
  request bodies (including image parts), response parsing, API-key redaction,
  encrypted-codec round-tripping and a one-shot local HTTP server exercising
  `validate` and `chat` with Bearer authorization.
- On the Samsung SM-F926N, a custom OpenAI-compatible endpoint was configured
  against a disposable local mock server. The UI's **连接** saved it as
  connected; the mock server observed `GET /v1/models` with a Bearer header.
- The saved `pilot_cloud_endpoints.xml` contained an encrypted key blob, not
  the raw test key. After force-stopping and restarting NestPilot, the model
  chip still selected that endpoint and a new message succeeded, proving the
  key was decrypted from Keystore storage.
- A picked image and a picked text file were sent to the mock endpoint. Its
  request log showed one `data:image/jpeg;base64,...` image part and the text
  file content embedded in the next request.
- Deleting the endpoint from the cloud list removed the record and returned
  the default to the installed local model.
- No live third-party provider account was used for the device check and the
  built-in services were not each exercised with real credentials.
- A later Samsung check exercised automatic model discovery with a disposable
  local mock OpenAI Responses provider. Entering a fake Bearer key and base
  `http://127.0.0.1:8765` requested authenticated `GET /models` and showed
  “已获取 3 个模型”; the searchable dropdown listed `demo-responses`,
  `demo-responses-mini` and `demo-responses-vision`. Selecting
  `demo-responses` and pressing **连接** requested `/models` again and saved
  the endpoint as **已连接**. The key used was a disposable test value, not a
  real provider credential.
- JVM tests cover custom `/models` → `/v1/models` discovery and the resolved
  base URL, format-specific model-list paths, model-list parsing including
  array-shaped responses, and HTTP 200 error envelopes. No live third-party
  provider key was used for these checks.
- JVM tests added for phone tool calling cover the tool-enabled request bodies
  and parsing of tool calls and final answers for OpenAI Chat, OpenAI
  Responses, Anthropic and Gemini, including replay of each provider's native
  assistant blocks and the fallback classification for tool-related errors.
- `CloudAgentE2ETest` exercised a tool round trip on the Samsung SM-F926N
  against a disposable local OpenAI-compatible server, with no real provider
  key. The scripted first response requested `set_task_plan` (two steps,
  current 1), the second requested `open_settings` with `{"section":"wifi"}`,
  and the third returned final text. The shared `PhoneTaskReporter` observed
  the plan and the completed action; the reply arrived in about 1.9 seconds
  with 16 output tokens over three rounds. All requests carried the eleven agent
  tools; the second carried the plan tool's `role:"tool"` result and the third
  the open_settings result. Wi-Fi Settings was visible in the guest afterwards.
  A second scripted check then ran 13 tool rounds with 26 `read_screen` calls
  across 14 HTTP requests without hitting any fixed round or tool-call limit.
  A third check passed a fake `VirtualMachinePower` and sent `vm_power` stop; it
  verified the `state:"stopped"` tool result, task-card action, eleven tool
  definitions and 10 output tokens over two rounds without changing the real
  guest. A fourth started `CloudAgent` with a paused `PhoneTaskPauseGate` and
  confirmed no HTTP request was sent; after resuming the gate it completed with
  the scripted final text.
- A real relay configured by the user was exercised from the chat UI. A
  prompted task, “Use set_task_plan first with 3 steps, then open Settings and
  open Wi-Fi settings.”, showed the inline task card with “分身正在操作” and
  “第 1 / 3 步” below the user message about 3 seconds after sending, while the
  compact preview stayed near the top. The final reply described the Wi-Fi
  settings page and recorded 11.6 seconds at 48.0 tok/s. Earlier real tasks
  through the same relay opened NetEase and played a requested song; a pre-fix
  “点歌囚鸟” request hit the removed 12/24 caps. A real retry of that exact
  prompt after the fix remains for the user to confirm.
- The same real DeepSeek relay was exercised from the chat UI with `vm_power`:
  prompt “Use set_task_plan first with 3 steps, then stop the virtual phone with
  vm_power, start it again with vm_power, and tell me the final state.” logged
  successful stop and start calls. The VM row changed 关机 → 开机 → 启动中 →
  关机, the inline task card showed “第 2 / 3 步 · 正在关闭虚拟手机”, and the
  final reply reported running in 19.3 seconds; the host's running notification
  returned and no crash occurred.
- The same relay was used for pause/resume checks. A five-step task reached
  “第 2 / 5 步” after 7.5 s; tapping the card's **取消** produced a “任务已取消。
  发送‘继续’可以从第 2 步接着执行。” message, and sending `continue` restored
  the card at “第 2 / 5 步” after 3.2 s and finished it in 17.5 s. In another
  run, tapping **自己操作** during the task opened the full display and no new
  cloud-agent calls were logged during a 6-second pause; returning to the chat
  resumed the agent and it completed after 36.7 s. No crash occurred.
