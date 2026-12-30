// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
// This file is part of the separate NestPilot UI module.
package org.nestbox.app.pilot

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Colours from the NestPilot concept design (docs stay in the design pack). */
object PilotColors {
    val Paper = Color(0xFFF4F7F3)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceSoft = Color(0xFFF7FAF7)
    val Ink = Color(0xFF12231D)
    val InkSoft = Color(0xFF31463D)
    val Muted = Color(0xFF74867C)
    val Faint = Color(0xFF9BAAA2)
    val Line = Color(0xFFE3ECE6)
    val LineStrong = Color(0xFFD5E4DC)
    val Primary = Color(0xFF0D7A65)
    val PrimaryDeep = Color(0xFF0A5E4E)
    val Mint = Color(0xFFD6F4E9)
    val MintSoft = Color(0xFFEAF8F2)
    val MintStrong = Color(0xFF6FD9BF)
    val Mist = Color(0xFFE7F0EA)
    val Amber = Color(0xFFC78A2C)
    val AmberSoft = Color(0xFFFCF1DC)
    val Coral = Color(0xFFCA5D50)
    val CoralSoft = Color(0xFFFBEAE6)
    val Disabled = Color(0xFFC9D4CE)
    val White = Color(0xFFFFFFFF)
}

/** Text styles used by the Pilot screens. */
object PilotType {
    val Brand = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
    val H1 = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
    val PageTitle = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
    val CardTitle = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
    val CardTitleSmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = PilotColors.Ink)
    val Body = TextStyle(fontSize = 14.sp, lineHeight = 23.sp, color = PilotColors.InkSoft)
    val BodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, color = PilotColors.InkSoft)
    val Caption = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, color = PilotColors.Muted)
    val Micro = TextStyle(fontSize = 10.sp, lineHeight = 15.sp, color = PilotColors.Muted)
    val Label = TextStyle(fontSize = 11.5.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = PilotColors.Muted)
    val Kicker = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = PilotColors.InkSoft)
    val Input = TextStyle(fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, color = PilotColors.Ink)
    val Button = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = PilotColors.White)
    val Error = TextStyle(fontSize = 11.sp, lineHeight = 16.sp, color = PilotColors.Coral)
}

/** Light theme for the NestPilot assistant UI. */
@Composable
fun PilotTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = PilotColors.Primary,
            onPrimary = PilotColors.White,
            primaryContainer = PilotColors.Mint,
            onPrimaryContainer = PilotColors.Ink,
            background = PilotColors.Paper,
            onBackground = PilotColors.Ink,
            surface = PilotColors.Surface,
            onSurface = PilotColors.Ink,
            surfaceVariant = PilotColors.SurfaceSoft,
            onSurfaceVariant = PilotColors.InkSoft,
            outline = PilotColors.LineStrong,
            outlineVariant = PilotColors.Line,
            error = PilotColors.Coral,
            onError = PilotColors.White,
        ),
        content = content,
    )
}

/** Paper-coloured background with soft mint and cream glows, like the concept screens. */
fun Modifier.pilotBackground(): Modifier = drawBehind {
    drawRect(PilotColors.Paper)
    drawRect(
        Brush.radialGradient(
            colors = listOf(Color(0x9C9FE7D0), Color(0x00A8EAD8)),
            center = Offset(size.width * 0.92f, -size.height * 0.04f),
            radius = size.width * 0.95f,
        ),
    )
    drawRect(
        Brush.radialGradient(
            colors = listOf(Color(0x80F5EBD3), Color(0x00F5EBD3)),
            center = Offset(-size.width * 0.08f, size.height * 0.30f),
            radius = size.width * 0.9f,
        ),
    )
}
