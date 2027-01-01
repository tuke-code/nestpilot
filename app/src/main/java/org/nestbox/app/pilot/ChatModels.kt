// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

enum class ChatRole { USER, ASSISTANT }

enum class ChatAttachmentKind { IMAGE, TEXT }

/**
 * An attachment copied into app-private storage for the current chat session.
 * TEXT entries hold the extracted UTF-8 content (up to a small limit); IMAGE
 * entries are re-encoded JPEG files whose paths are read for vision requests.
 */
data class ChatAttachment(
    val id: String,
    val name: String,
    val kind: ChatAttachmentKind,
    val path: String,
    val mime: String,
    val sizeBytes: Long,
    val text: String? = null,
)

/**
 * Timing for one assistant reply. [elapsedMs] is measured around the whole
 * request (local model loading is included). [firstTokenMs] stays null while
 * replies are non-streaming. [outputTokens] comes from provider usage fields
 * or LiteRT-LM executor metrics when available.
 */
data class ChatMetrics(
    val elapsedMs: Long,
    val firstTokenMs: Long? = null,
    val outputTokens: Int? = null,
    val modelLabel: String? = null,
    val backendLabel: String? = null,
    val runtimeNotice: String? = null,
)

data class ChatMessage(
    val id: Long,
    val role: ChatRole,
    val text: String,
    val attachments: List<ChatAttachment> = emptyList(),
    val pending: Boolean = false,
    val progress: String? = null,
    val error: Boolean = false,
    val metrics: ChatMetrics? = null,
    /** Phone actions performed while producing this reply, including before/after screen previews. */
    val phoneActions: List<PhoneActionLogEntry> = emptyList(),
)

/** A persisted conversation or fork shown in the chat-branch sheet. */
data class ChatConversation(
    val id: Long,
    val title: String,
    val messages: List<ChatMessage>,
    val updatedAt: Long,
)
