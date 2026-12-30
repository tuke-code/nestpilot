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

## Request protocols

- **OpenAI-compatible**: `POST {base}/chat/completions` with
  `Authorization: Bearer <key>`. Images use `image_url` data URLs; text files
  are embedded as text. Model check: `GET {base}/models`.
- **OpenAI Responses**: `POST {base}/responses` with `Authorization: Bearer`;
  input items use `input_text` and `input_image`. Model check: `GET {base}/models`.
- **Anthropic**: `POST {base}/v1/messages` with `x-api-key` and
  `anthropic-version: 2023-06-01`; images use base64 `image` content blocks.
  Model check: `GET {base}/v1/models`. A base that already ends in `/v1`
  or `/v1/messages` is handled without doubling the path.
- **Gemini**: `POST {base}/v1beta/models/{model}:generateContent?key=...` with
  `system_instruction`, `contents` and base64 `inline_data` parts. Model
  check: `GET {base}/v1beta/models?key=...`.

The chat composer sends the whole current conversation, excluding pending
or error assistant messages. Adjacent messages from the same role are merged
so providers that require alternating roles do not reject a turn after a
failed request.

When a response contains usage data, NestPilot reads output token counts for
the chat statistics: OpenAI Chat `usage.completion_tokens` (or
`usage.output_tokens`), OpenAI Responses and Anthropic `usage.output_tokens`,
and Gemini `usageMetadata.candidatesTokenCount`. The conversation action row
shows elapsed time and an average `tok/s` when a count is present; otherwise
only elapsed time is shown. No first-token latency is available because
requests are currently non-streaming.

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

**连接** validates required fields, then requests the provider's model-list
endpoint. HTTP 2xx with a JSON object/array marks the endpoint connected. The
model name is still user-entered; the connection check does not consume chat
tokens and does not prove that a particular model name is enabled.

Two provider-specific details are handled: OpenRouter's built-in preset checks
the authenticated `GET /key` endpoint because its `/models` list is public,
and JSON error envelopes returned with HTTP 200 (for example a GLM
`{"code":401,"msg":"...","success":false}` response) are treated as failures
in both connection checks and chat parsing. Error messages are redacted
before display.

If the check fails, the error is shown and **仅保存，不测试连接** becomes
available. That stores the endpoint with status **已保存** rather than
**已连接**; this is useful for custom gateways without a models endpoint.
Built-in provider defaults use HTTPS.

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
