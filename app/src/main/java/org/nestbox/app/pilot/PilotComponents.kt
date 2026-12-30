// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PIcon(
    icon: ImageVector,
    size: Dp = 20.dp,
    tint: Color = PilotColors.InkSoft,
    contentDescription: String? = null,
) {
    Icon(
        imageVector = icon,
        contentDescription = contentDescription,
        modifier = Modifier.size(size),
        tint = tint,
    )
}

/** The NestPilot mark: two overlapping virtual-phone windows in a dark tile. */
@Composable
fun PilotBrandMark(size: Dp = 28.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        drawRoundRect(
            color = Color(0xFF10231D),
            size = Size(s, s),
            cornerRadius = CornerRadius(s * 0.29f),
        )
        rotate(degrees = -9f, pivot = Offset(s * 0.48f, s * 0.5f)) {
            drawRoundRect(
                color = Color(0xFF0D7A65),
                topLeft = Offset(s * 0.31f, s * 0.20f),
                size = Size(s * 0.29f, s * 0.50f),
                cornerRadius = CornerRadius(s * 0.095f),
            )
        }
        drawRoundRect(
            color = Color(0xFFD6F4E9),
            topLeft = Offset(s * 0.43f, s * 0.27f),
            size = Size(s * 0.30f, s * 0.45f),
            cornerRadius = CornerRadius(s * 0.095f),
        )
        drawRoundRect(
            color = Color(0xFF8EDCC4),
            topLeft = Offset(s * 0.49f, s * 0.37f),
            size = Size(s * 0.17f, s * 0.11f),
            cornerRadius = CornerRadius(s * 0.035f),
        )
        drawRoundRect(
            color = Color(0xFF0D7A65).copy(alpha = 0.55f),
            topLeft = Offset(s * 0.49f, s * 0.52f),
            size = Size(s * 0.12f, s * 0.035f),
            cornerRadius = CornerRadius(s * 0.017f),
        )
        drawRoundRect(
            color = Color(0xFF0D7A65),
            topLeft = Offset(s * 0.51f, s * 0.61f),
            size = Size(s * 0.12f, s * 0.026f),
            cornerRadius = CornerRadius(s * 0.013f),
        )
        drawCircle(
            color = Color(0xFF0D7A65).copy(alpha = 0.65f),
            radius = s * 0.022f,
            center = Offset(s * 0.70f, s * 0.31f),
        )
    }
}

@Composable
fun RoundIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 21.dp,
    background: Color? = null,
    borderColor: Color? = null,
    tint: Color = PilotColors.Ink,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .then(if (background != null) Modifier.background(background, shape) else Modifier)
            .then(if (borderColor != null) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        PIcon(icon, iconSize, tint, contentDescription)
    }
}

@Composable
fun PilotTag(
    text: String,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 10.sp,
    horizontalPadding: Dp = 8.dp,
    verticalPadding: Dp = 3.dp,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = foreground,
            fontSize = fontSize,
            lineHeight = (fontSize.value * 1.4f).sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun PilotSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 38.dp,
    height: Dp = 22.dp,
) {
    val thumb = height - 6.dp
    val target = if (checked) width - thumb - 3.dp else 3.dp
    val thumbOffset by animateDpAsState(targetValue = target, label = "pilot-switch")
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(shape)
            .background(if (checked) PilotColors.Primary else Color(0xFFD5E4DC), shape)
            .clickable(onClick = { onCheckedChange(!checked) }),
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset, y = 3.dp)
                .size(thumb)
                .shadow(1.dp, CircleShape)
                .background(PilotColors.White, CircleShape),
        )
    }
}

/** White rounded card with a low, soft green-tinted shadow. */
fun Modifier.pilotCard(
    shape: RoundedCornerShape = RoundedCornerShape(22.dp),
    background: Color = PilotColors.Surface,
    borderColor: Color? = PilotColors.Line,
    elevation: Dp = 3.dp,
): Modifier = this
    .shadow(elevation, shape, clip = false, ambientColor = Color(0x18122E22), spotColor = Color(0x18122E22))
    .background(background, shape)
    .then(if (borderColor != null) Modifier.border(1.dp, borderColor!!, shape) else Modifier)
    .clip(shape)

@Composable
fun PilotProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp,
    track: Color = Color(0xFFE7F0EA),
    color: Color = PilotColors.Primary,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(track, shape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(shape)
                .background(Brush.horizontalGradient(listOf(Color(0xFF5FD6BC), color)), shape),
        )
    }
}

fun Modifier.clickableRow(shape: RoundedCornerShape = RoundedCornerShape(16.dp), onClick: () -> Unit): Modifier =
    this.clip(shape).clickable(onClick = onClick)

@Composable
fun PilotInputField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    leading: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    borderColor: Color = PilotColors.Line,
    background: Color = PilotColors.Surface,
) {
    val shape = RoundedCornerShape(15.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .alpha(if (enabled) 1f else 0.55f)
            .height(48.dp)
            .background(background, shape)
            .border(1.dp, borderColor, shape)
            .clip(shape),
        enabled = enabled,
        singleLine = true,
        textStyle = PilotType.Input,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        cursorBrush = SolidColor(PilotColors.Primary),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leading != null) {
                    PIcon(leading, 15.dp, PilotColors.Muted)
                    Spacer(Modifier.width(8.dp))
                }
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            text = placeholder,
                            style = PilotType.Input.copy(fontWeight = FontWeight.Normal, color = PilotColors.Faint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
                if (trailing != null) {
                    Spacer(Modifier.width(6.dp))
                    trailing()
                }
            }
        },
    )
}

@Composable
fun PilotSectionHeader(
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = PilotType.Label.copy(color = Color(0xFF5C7367), fontSize = 11.5.sp))
        if (trailing != null) {
            Text(trailing, style = PilotType.Micro.copy(color = Color(0xFF8A9C92), fontSize = 10.sp))
        }
    }
}

@Composable
fun PilotDivider(modifier: Modifier = Modifier, color: Color = PilotColors.Line) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

@Composable
fun PilotCardColumn(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(22.dp),
    background: Color = PilotColors.Surface,
    borderColor: Color? = PilotColors.Line,
    elevation: Dp = 3.dp,
    contentPadding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .pilotCard(shape, background, borderColor, elevation)
            .padding(contentPadding),
        content = content,
    )
}
