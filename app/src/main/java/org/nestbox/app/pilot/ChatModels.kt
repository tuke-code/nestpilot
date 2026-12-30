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

data class ChatMessage(
    val id: Long,
    val role: ChatRole,
    val text: String,
    val attachments: List<ChatAttachment> = emptyList(),
    val pending: Boolean = false,
    val error: Boolean = false,
)
