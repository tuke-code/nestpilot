// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
//
// The model metadata below is a hand-checked list of public LiteRT-LM
// repositories. It contains no code or assets from other Android apps. Each
// entry is pinned to a Hugging Face revision, byte size and SHA-256 digest.
package org.nestbox.app.pilot

enum class LocalModelStatus { INSTALLED, AVAILABLE, DOWNLOADING, PAUSED }

enum class LocalModelKind { TEXT, VISION, LITE, MULTIMODAL }

/**
 * One downloadable LiteRT-LM model. The weights themselves are not bundled in
 * the APK; the user downloads the single `.litertlm` file from its public
 * Hugging Face repository and NestPilot verifies the pinned digest.
 */
data class LocalModelSource(
    val id: String,
    val name: String,
    val fileName: String,
    val repoId: String,
    val revision: String,
    val sizeBytes: Long,
    val sha256: String,
    val licenseId: String,
    val capability: String,
    val kind: LocalModelKind,
) {
    val downloadUrl: String
        get() = "https://huggingface.co/$repoId/resolve/$revision/$fileName"

    /** Optional mirror for networks where huggingface.co is slow or blocked. */
    val mirrorDownloadUrl: String
        get() = "https://hf-mirror.com/$repoId/resolve/$revision/$fileName"

    val sourceUrl: String
        get() = "https://huggingface.co/$repoId/tree/$revision"
}

/**
 * State for one catalog entry. [bytesDownloaded] is the real number of bytes
 * currently on disk; completed downloads are only marked INSTALLED after the
 * SHA-256 digest matches [LocalModelSource.sha256].
 */
data class LocalModel(
    val source: LocalModelSource,
    val status: LocalModelStatus,
    val bytesDownloaded: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val verifying: Boolean = false,
    val error: String? = null,
) {
    val id: String get() = source.id
    val name: String get() = source.name
    val kind: LocalModelKind get() = source.kind
    val licenseId: String get() = source.licenseId
    val capability: String get() = source.capability
    val sizeBytes: Long get() = source.sizeBytes
    val progress: Float
        get() = if (source.sizeBytes > 0L) {
            (bytesDownloaded.toDouble() / source.sizeBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

/** Public model catalog. Keep this list in sync with docs/LOCAL-MODELS.md. */
object LocalModelCatalog {
    val models: List<LocalModelSource> = listOf(
        LocalModelSource(
            id = "gemma-4-e2b-it",
            name = "Gemma 4 E2B it",
            fileName = "gemma-4-E2B-it.litertlm",
            repoId = "litert-community/gemma-4-E2B-it-litert-lm",
            revision = "c6a1202a829ddd234650c1adaebfa7215c935c8b",
            sizeBytes = 2_481_831_936L,
            sha256 = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415",
            licenseId = "Apache-2.0",
            capability = "图片/音频",
            kind = LocalModelKind.MULTIMODAL,
        ),
        LocalModelSource(
            id = "gemma-4-e4b-it",
            name = "Gemma 4 E4B it",
            fileName = "gemma-4-E4B-it.litertlm",
            repoId = "litert-community/gemma-4-E4B-it-litert-lm",
            revision = "b36a48015f01c40eb6f973fc4dd3b7e67d1f734e",
            sizeBytes = 3_486_040_064L,
            sha256 = "5fe10535721076d52470ace26f54952b1648fbbaf5e56f707e5432a74dc5bd1d",
            licenseId = "Apache-2.0",
            capability = "图片/音频",
            kind = LocalModelKind.MULTIMODAL,
        ),
        LocalModelSource(
            id = "qwen2.5-1.5b-instruct",
            name = "Qwen2.5 1.5B Instruct",
            fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
            repoId = "litert-community/Qwen2.5-1.5B-Instruct",
            revision = "60257f9f1d00ca1f24cc5ce3b829b4139be1ca2b",
            sizeBytes = 1_597_922_856L,
            sha256 = "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e",
            licenseId = "Apache-2.0",
            capability = "纯文本 · 轻量",
            kind = LocalModelKind.LITE,
        ),
        LocalModelSource(
            id = "deepseek-r1-distill-qwen-1.5b",
            name = "DeepSeek-R1 Distill Qwen 1.5B",
            fileName = "DeepSeek-R1-Distill-Qwen-1.5B_multi-prefill-seq_q8_ekv4096.litertlm",
            repoId = "litert-community/DeepSeek-R1-Distill-Qwen-1.5B",
            revision = "1e4af2ff557cbb7b7ff12ff4b0a7a1fac1f126a5",
            sizeBytes = 1_833_451_520L,
            sha256 = "69b35f01759eed765641ab4af589bbe98131fd2825662a086d9037409b8c1295",
            licenseId = "MIT",
            capability = "纯文本 · 推理",
            kind = LocalModelKind.TEXT,
        ),
    )
}

/** Truncated decimal GB, matching the approximate size shown by model cards. */
fun formatModelSize(sizeBytes: Long): String {
    val tenths = (sizeBytes / 100_000_000L).coerceAtLeast(0L)
    return "${tenths / 10}.${tenths % 10} GB"
}
