// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// Public provider presets. Base URLs are the services' public API roots; the
// client appends the protocol path. All keys are supplied by the user.
package org.nestbox.app.pilot

enum class CloudProtocol(val label: String) {
    OPENAI_CHAT("OpenAI 兼容"),
    OPENAI_RESPONSES("OpenAI Responses"),
    ANTHROPIC_MESSAGES("Anthropic 兼容"),
    GEMINI("Gemini"),
}

enum class CloudProvider(
    val id: String,
    val label: String,
    val protocol: CloudProtocol,
    val defaultBaseUrl: String,
    val keyUrl: String?,
    val modelPlaceholder: String,
    val builtIn: Boolean = true,
) {
    DEEPSEEK(
        id = "deepseek",
        label = "DeepSeek",
        protocol = CloudProtocol.OPENAI_CHAT,
        defaultBaseUrl = "https://api.deepseek.com/v1",
        keyUrl = "https://platform.deepseek.com/api_keys",
        modelPlaceholder = "例如 deepseek-chat",
    ),
    QWEN(
        id = "qwen",
        label = "Qwen",
        protocol = CloudProtocol.OPENAI_CHAT,
        defaultBaseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        keyUrl = "https://bailian.console.aliyun.com/",
        modelPlaceholder = "例如 qwen-plus",
    ),
    KIMI(
        id = "kimi",
        label = "Kimi",
        protocol = CloudProtocol.OPENAI_CHAT,
        defaultBaseUrl = "https://api.moonshot.cn/v1",
        keyUrl = "https://platform.moonshot.cn/console/api-keys",
        modelPlaceholder = "例如 moonshot-v1-8k",
    ),
    GLM(
        id = "glm",
        label = "GLM",
        protocol = CloudProtocol.OPENAI_CHAT,
        defaultBaseUrl = "https://open.bigmodel.cn/api/v1",
        keyUrl = "https://open.bigmodel.cn/usercenter/apikeys",
        modelPlaceholder = "例如 glm-4-plus",
    ),
    DOUBAO(
        id = "doubao",
        label = "Doubao",
        protocol = CloudProtocol.OPENAI_CHAT,
        defaultBaseUrl = "https://ark.cn-beijing.volces.com/api/v3",
        keyUrl = "https://console.volcengine.com/ark",
        modelPlaceholder = "例如 doubao-pro-32k",
    ),
    SILICONFLOW(
        id = "siliconflow",
        label = "SiliconFlow",
        protocol = CloudProtocol.OPENAI_CHAT,
        defaultBaseUrl = "https://api.siliconflow.cn/v1",
        keyUrl = "https://cloud.siliconflow.cn/account/ak",
        modelPlaceholder = "例如 deepseek-ai/DeepSeek-V3",
    ),
    OPENAI(
        id = "openai",
        label = "OpenAI",
        protocol = CloudProtocol.OPENAI_CHAT,
        defaultBaseUrl = "https://api.openai.com/v1",
        keyUrl = "https://platform.openai.com/api-keys",
        modelPlaceholder = "例如 gpt-4.1-mini",
    ),
    ANTHROPIC(
        id = "anthropic",
        label = "Anthropic",
        protocol = CloudProtocol.ANTHROPIC_MESSAGES,
        defaultBaseUrl = "https://api.anthropic.com",
        keyUrl = "https://console.anthropic.com/settings/keys",
        modelPlaceholder = "例如 claude-sonnet-4-5",
    ),
    GEMINI(
        id = "gemini",
        label = "Gemini",
        protocol = CloudProtocol.GEMINI,
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        keyUrl = "https://aistudio.google.com/app/apikey",
        modelPlaceholder = "例如 gemini-2.5-flash",
    ),
    OPENROUTER(
        id = "openrouter",
        label = "OpenRouter",
        protocol = CloudProtocol.OPENAI_CHAT,
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        keyUrl = "https://openrouter.ai/settings/keys",
        modelPlaceholder = "例如 openai/gpt-4.1-mini",
    ),
    XAI(
        id = "xai",
        label = "xAI",
        protocol = CloudProtocol.OPENAI_CHAT,
        defaultBaseUrl = "https://api.x.ai/v1",
        keyUrl = "https://console.x.ai",
        modelPlaceholder = "例如 grok-3-mini",
    ),
    CUSTOM_OPENAI(
        id = "custom_openai",
        label = "自定义（OpenAI 兼容）",
        protocol = CloudProtocol.OPENAI_CHAT,
        defaultBaseUrl = "",
        keyUrl = null,
        modelPlaceholder = "例如 qwen-plus",
        builtIn = false,
    ),
    CUSTOM_OPENAI_RESPONSES(
        id = "custom_openai_responses",
        label = "自定义（OpenAI Responses）",
        protocol = CloudProtocol.OPENAI_RESPONSES,
        defaultBaseUrl = "",
        keyUrl = null,
        modelPlaceholder = "例如 gpt-5-mini",
        builtIn = false,
    ),
    CUSTOM_ANTHROPIC(
        id = "custom_anthropic",
        label = "自定义（Anthropic 兼容）",
        protocol = CloudProtocol.ANTHROPIC_MESSAGES,
        defaultBaseUrl = "",
        keyUrl = null,
        modelPlaceholder = "例如 claude-sonnet-4-5",
        builtIn = false,
    );

    val isCustom: Boolean get() = !builtIn

    companion object {
        fun byId(id: String): CloudProvider? = entries.firstOrNull { it.id == id }

        /** Built-ins shown in the 3-column picker, in reference order. */
        val pickerBuiltIns: List<CloudProvider> = listOf(
            DEEPSEEK, QWEN, KIMI,
            GLM, DOUBAO, SILICONFLOW,
            OPENAI, ANTHROPIC, GEMINI,
            OPENROUTER, XAI,
        )

        val pickerCustom: List<CloudProvider> = listOf(
            CUSTOM_OPENAI, CUSTOM_OPENAI_RESPONSES, CUSTOM_ANTHROPIC,
        )
    }
}

enum class EndpointStatus { CONNECTED, SAVED }

data class CloudEndpoint(
    val id: String,
    val provider: CloudProvider,
    val name: String,
    val baseUrl: String,
    val apiKey: String,
    val modelId: String,
    val status: EndpointStatus,
)

fun normalizeCloudBaseUrl(raw: String): String = raw.trim().trimEnd('/')

fun CloudEndpoint.isValid(): Boolean {
    if (apiKey.isBlank() || modelId.isBlank()) return false
    return baseUrl.startsWith("https://") || (provider.isCustom && baseUrl.startsWith("http://"))
}
