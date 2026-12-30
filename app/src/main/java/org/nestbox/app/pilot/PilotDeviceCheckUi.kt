// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nestbox.app.DeviceChecks
import org.nestbox.app.stateLabel

internal fun pilotCheckAccentColor(state: DeviceChecks.State): Color = when (state) {
    DeviceChecks.State.PASS -> PilotColors.Primary
    DeviceChecks.State.WARN -> Color(0xFF916019)
    DeviceChecks.State.FAIL -> PilotColors.Coral
    DeviceChecks.State.UNKNOWN -> Color(0xFF586F64)
}

internal fun pilotCheckSurfaceColor(state: DeviceChecks.State): Color = when (state) {
    DeviceChecks.State.PASS -> PilotColors.Mint
    DeviceChecks.State.WARN -> PilotColors.AmberSoft
    DeviceChecks.State.FAIL -> PilotColors.CoralSoft
    DeviceChecks.State.UNKNOWN -> PilotColors.Mist
}

internal fun pilotCheckIcon(id: DeviceChecks.Id): ImageVector = when (id) {
    DeviceChecks.Id.ABI -> PilotIcons.Phone
    DeviceChecks.Id.PAGE_SIZE -> PilotIcons.Layers
    DeviceChecks.Id.FREE_SPACE -> PilotIcons.Download
    DeviceChecks.Id.PHANTOM -> PilotIcons.Sliders
    DeviceChecks.Id.BATTERY -> PilotIcons.Clock
}

@Composable
internal fun PilotCheckBadge(
    id: DeviceChecks.Id,
    state: DeviceChecks.State,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) {
    val shape = RoundedCornerShape(size * 0.32f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(pilotCheckSurfaceColor(state)),
        contentAlignment = Alignment.Center,
    ) {
        PIcon(pilotCheckIcon(id), size * 0.52f, pilotCheckAccentColor(state))
    }
}

@Composable
internal fun PilotCheckStatusPill(state: DeviceChecks.State) {
    Text(
        text = stringResource(stateLabel(state)),
        color = pilotCheckAccentColor(state),
        fontSize = 9.5.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(pilotCheckSurfaceColor(state))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** One compact result row shared by the mandatory setup page and the check screen. */
@Composable
internal fun PilotCheckSummaryRow(
    check: DeviceChecks.Check,
    modifier: Modifier = Modifier,
    badgeSize: Dp = 32.dp,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        PilotCheckBadge(check.id, check.state, size = badgeSize)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(check.titleRes),
                    modifier = Modifier.weight(1f),
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = PilotColors.Ink,
                )
                Spacer(Modifier.width(6.dp))
                PilotCheckStatusPill(check.state)
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(check.detailRes, *check.detailArgs.toTypedArray()),
                fontSize = 10.5.sp,
                lineHeight = 15.5.sp,
                color = Color(0xFF6B8175),
            )
        }
    }
}
