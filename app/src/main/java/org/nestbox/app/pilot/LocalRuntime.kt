// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.BackendType
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Modality
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingMode
import com.google.ai.edge.litertlm.ThinkingConfig
import com.google.ai.edge.litertlm.ToolProvider
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * LiteRT-LM metadata for one installed model. The values come from the model
 * file itself (ModelInfo), not from a hardcoded guess about the filename.
 */
data class LocalModelCapabilities(
    val gpuSupported: Boolean,
    val supportsThinking: Boolean,
    val supportsSpeculativeDecoding: Boolean,
    val dynamicContext: Boolean,
    val maxContextTokens: Int,
    val supportsFunctionCalling: Boolean = false,
)

/** An initialized local engine along with what was actually used. */
data class OpenedLocalEngine(
    val engine: Engine,
    val backend: LocalComputeBackend,
    val speculativeActive: Boolean,
    val warning: String?,
)

/**
 * Shared construction and fallback rules for local chat and the trial screen.
 * No model file, prompt or generated text is sent over the network here.
 */
object LocalRuntime {
    private const val TAG = "NestPilotLocal"
    private const val DEFAULT_CONTEXT = 4096

    fun inspect(file: File): LocalModelCapabilities? {
        if (!file.isFile) return null
        return try {
            ModelInfo.from(file.absolutePath).use { info ->
                val llm = info as? ModelInfo.Llm
                val backends = info.supportedBackends(Modality.TEXT)
                LocalModelCapabilities(
                    gpuSupported = BackendType.GPU in backends,
                    supportsThinking = llm?.supportsThinking() == true,
                    supportsSpeculativeDecoding = llm?.hasSpeculativeDecodingSupport() == true,
                    dynamicContext = info.isDynamicContext(),
                    maxContextTokens = info.maxContextTokens().takeIf { it > 0 } ?: DEFAULT_CONTEXT,
                    supportsFunctionCalling = llm?.supportsFunctionCalling() == true,
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Opens the requested backend. A failed GPU attempt falls back to CPU and
     * a failed speculative-drafter attempt falls back to plain decoding; the
     * returned warning tells the UI what happened. [settings] is normalized
     * and capability-gated here, so unsupported fields are simply ignored.
     */
    fun openEngine(
        file: File,
        cacheDir: File,
        settings: LocalInferenceSettings,
        capabilities: LocalModelCapabilities?,
    ): OpenedLocalEngine {
        val normalized = settings.normalized()
        val wantGpu = normalized.backend == LocalComputeBackend.GPU && capabilities?.gpuSupported == true
        val wantSpeculative = normalized.speculativeDecoding &&
            capabilities?.supportsSpeculativeDecoding == true
        val attempts = buildList {
            if (wantGpu) add(EngineAttempt(LocalComputeBackend.GPU, wantSpeculative))
            add(EngineAttempt(LocalComputeBackend.CPU, wantSpeculative))
            if (wantSpeculative) add(EngineAttempt(LocalComputeBackend.CPU, false))
        }.distinct()

        Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
        var lastError: Throwable? = null
        for (attempt in attempts) {
            val engine = Engine(
                EngineConfig(
                    modelPath = file.absolutePath,
                    backend = when (attempt.backend) {
                        LocalComputeBackend.GPU -> Backend.GPU()
                        LocalComputeBackend.CPU -> Backend.CPU()
                    },
                    maxNumTokens = if (capabilities?.dynamicContext == true) {
                        dynamicContextLimit(normalized, capabilities)
                    } else {
                        null
                    },
                    cacheDir = File(cacheDir, attempt.backend.label.lowercase()).apply { mkdirs() }.absolutePath,
                    speculativeDecodingConfig = if (attempt.speculative) {
                        SpeculativeDecodingConfig(SpeculativeDecodingMode.ON)
                    } else {
                        null
                    },
                ),
            )
            try {
                engine.initialize()
            } catch (ce: CancellationException) {
                runCatching { engine.close() }
                throw ce
            } catch (t: Throwable) {
                lastError = t
                Log.w(TAG, "Local engine attempt failed: backend=${attempt.backend.label}, speculative=${attempt.speculative}", t)
                runCatching { engine.close() }
                continue
            }

            val notices = ArrayList<String>()
            if (normalized.backend == LocalComputeBackend.GPU && attempt.backend == LocalComputeBackend.CPU) {
                notices += when {
                    capabilities == null -> "未能读取模型能力信息，已使用 CPU。"
                    capabilities.gpuSupported -> "GPU 初始化失败，已自动改用 CPU。"
                    else -> "当前模型不支持 GPU，已使用 CPU。"
                }
            }
            if (wantSpeculative && !attempt.speculative) {
                notices += "推测解码未能启用，已按普通解码运行。"
            }
            return OpenedLocalEngine(
                engine = engine,
                backend = attempt.backend,
                speculativeActive = attempt.speculative,
                warning = notices.takeIf { it.isNotEmpty() }?.joinToString(" "),
            )
        }
        throw lastError ?: IllegalStateException("本地模型引擎初始化失败。")
    }

    /**
     * Conversation settings shared by chat and trial. The thinking budget is
     * clamped so the output cap never exceeds the model's usable context.
     */
    fun conversationConfig(
        systemInstruction: String,
        baseMaxOutputTokens: Int,
        settings: LocalInferenceSettings,
        capabilities: LocalModelCapabilities?,
        tools: List<ToolProvider> = emptyList(),
        manualToolLoop: Boolean = false,
    ): ConversationConfig {
        val normalized = settings.normalized()
        val limit = dynamicContextLimit(normalized, capabilities)
        val supportsThinking = capabilities?.supportsThinking == true
        val thinkingBudget = if (supportsThinking) {
            normalized.thinkingBudget.coerceIn(0, (limit - baseMaxOutputTokens).coerceAtLeast(0))
        } else {
            0
        }
        val maxOutput = (baseMaxOutputTokens + thinkingBudget).coerceAtMost(limit).coerceAtLeast(1)
        return ConversationConfig(
            systemInstruction = Contents.of(systemInstruction),
            samplerConfig = SamplerConfig(
                topK = normalized.topK,
                topP = normalized.topP,
                temperature = normalized.temperature,
            ),
            tools = tools,
            automaticToolCalling = !manualToolLoop,
            maxOutputToken = maxOutput,
            thinkingConfig = if (supportsThinking) {
                ThinkingConfig(
                    enableThinking = thinkingBudget > 0,
                    thinkingTokenBudget = if (thinkingBudget > 0) thinkingBudget else -1,
                )
            } else {
                null
            },
        )
    }

    private fun dynamicContextLimit(
        settings: LocalInferenceSettings,
        capabilities: LocalModelCapabilities?,
    ): Int {
        val maxContext = capabilities?.maxContextTokens?.takeIf { it > 0 } ?: DEFAULT_CONTEXT
        return if (capabilities?.dynamicContext == true) {
            settings.contextTokens.coerceIn(512, maxContext)
        } else {
            maxContext
        }
    }

    private data class EngineAttempt(
        val backend: LocalComputeBackend,
        val speculative: Boolean,
    )
}
