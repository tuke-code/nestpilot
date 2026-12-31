// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import android.content.Context
import android.widget.Toast
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

/**
 * Whether the Jiqiao interface is currently showing English. The new Pilot
 * screens keep their copy close to the layout, so English is supplied by the
 * [PilotEnglishCopy] catalog at render time instead of duplicating every
 * composable. Legacy screens continue to use Android string resources.
 */
internal val LocalPilotEnglish = staticCompositionLocalOf { false }

/** Reads the active app locale from resources, including a LocaleManager override. */
internal fun isEnglishUi(context: Context): Boolean =
    !context.resources.configuration.locales[0].language.startsWith("zh")

/** Translates a system-authored string for use outside a composable (toasts, semantics). */
internal fun pilotLocalized(context: Context, text: String): String =
    if (isEnglishUi(context)) PilotEnglishCopy.translate(text) else text

/** Translates a string in composition. */
@Composable
@ReadOnlyComposable
internal fun pilotString(text: String): String =
    if (LocalPilotEnglish.current) PilotEnglishCopy.translate(text) else text

/** Shows a toast, translating system copy when the interface is in English. */
internal fun showPilotToast(context: Context, text: String) {
    Toast.makeText(context, pilotLocalized(context, text), Toast.LENGTH_SHORT).show()
}

/**
 * The Compose Text used by the Pilot screens. On an English device (or with
 * English chosen in the app) it looks the copy up in [PilotEnglishCopy].
 * Model output, user text and names pass [translate] = false.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
    translate: Boolean = true,
) {
    val shown = if (translate) pilotString(text) else text
    MaterialText(
        text = shown,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        onTextLayout = onTextLayout,
        style = style,
    )
}
