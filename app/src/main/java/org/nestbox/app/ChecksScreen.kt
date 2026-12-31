// SPDX-License-Identifier: GPL-3.0-or-later
// NestPilot modifications Copyright (C) 2026 tuke-code and NestPilot contributors.
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.nestbox.app.adb.PairState
import org.nestbox.app.pilot.PIcon
import org.nestbox.app.pilot.PilotCheckSummaryRow
import org.nestbox.app.pilot.PilotColors
import org.nestbox.app.pilot.PilotIcons
import org.nestbox.app.pilot.PilotTag
import org.nestbox.app.pilot.PilotType
import org.nestbox.app.pilot.RoundIconButton
import org.nestbox.app.pilot.pilotCard
import org.nestbox.app.pilot.pilotBackground

/** Everything the phone check shows (card K6). */
data class ChecksState(
    val checks: List<DeviceChecks.Check> = emptyList(),
    /** A `su` binary exists. */
    val root: Boolean = false,
    val shizuku: ShizukuShell.State = ShizukuShell.State.NOT_INSTALLED,
    /** A root or Shizuku command is running. */
    val busy: Boolean = false,
    /** The outcome of the last fix, or why it failed. */
    val message: String? = null,
    /** Opened by itself on the app's first start. */
    val firstRun: Boolean = false,
    /** Wireless-debugging pairing progress (background process limit). */
    val pair: PairState = PairState.Idle,
    /** The pairing dialog is open. */
    val pairing: Boolean = false,
)

enum class Via { ROOT, SHIZUKU }

/** What the phone check asks for; the activity does it. */
interface ChecksActions {
    /** Read the setting behind [check] through [via]; also change it when [fix]. */
    fun shell(check: DeviceChecks.Id, via: Via, fix: Boolean)
    fun copyCommands(text: String)
    fun requestBatteryExemption()
    fun recheck()
    fun done()
    /** Opens the pairing dialog and starts looking for the Wireless debugging pairing screen. */
    fun startPairing()
    /** Opens the phone's Developer options at the Wireless debugging switch. */
    fun openWirelessSettings()
    /** Pairs with the 6-digit code shown by Settings. */
    fun submitPairingCode(code: String)
    fun cancelPairing()
}

/** The words for a state; also what the UI tests look for. */
@StringRes
fun stateLabel(s: DeviceChecks.State): Int = when (s) {
    DeviceChecks.State.PASS -> R.string.checks_state_ok
    DeviceChecks.State.WARN -> R.string.checks_state_advice
    DeviceChecks.State.FAIL -> R.string.checks_state_problem
    DeviceChecks.State.UNKNOWN -> R.string.checks_state_unknown
}

/**
 * Redesigned phone-check page. The detection, shell actions and pairing flow
 * are unchanged; only the hierarchy and visual language were reworked to match
 * the NestPilot flow and to feel like a deliberate part of preparation.
 */
@Composable
fun ChecksScreen(state: ChecksState, actions: ChecksActions, modifier: Modifier = Modifier) {
    val failing = state.checks.count { it.state == DeviceChecks.State.FAIL }
    val ok = state.checks.isNotEmpty() && failing == 0
    val passed = state.checks.count { it.state == DeviceChecks.State.PASS }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pilotBackground()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(start = 8.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIconButton(
                    icon = PilotIcons.ChevronLeft,
                    contentDescription = stringResource(R.string.common_back),
                    onClick = actions::done,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    stringResource(R.string.checks_title),
                    style = PilotType.PageTitle,
                    modifier = Modifier.weight(1f),
                )
                if (state.checks.isNotEmpty()) {
                    PilotTag(
                        "$passed / ${state.checks.size}",
                        PilotColors.White.copy(alpha = 0.72f),
                        Color(0xFF365C4D),
                        fontSize = 10.sp,
                        horizontalPadding = 9.dp,
                        verticalPadding = 4.dp,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { ChecksHero(state, failing, ok, passed) }
                if (state.busy) {
                    item {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)),
                        )
                    }
                }
                state.message?.let { message ->
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(PilotColors.AmberSoft)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PIcon(PilotIcons.Sparkle, 15.dp, Color(0xFF916019))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                message,
                                modifier = Modifier.testTag("checks-message"),
                                fontSize = 11.5.sp,
                                lineHeight = 17.sp,
                                color = Color(0xFF6F4D16),
                            )
                        }
                    }
                }
                items(state.checks, key = { it.id.name }) { check ->
                    CheckCard(check, state, actions)
                }
                if (state.checks.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(PilotColors.White.copy(alpha = 0.72f))
                                .padding(horizontal = 14.dp, vertical = 16.dp),
                        ) {
                            Text(
                                "正在读取处理器、内存页、存储空间和后台限制…",
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = PilotColors.Muted,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = actions::done,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = RoundedCornerShape(17.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PilotColors.Primary,
                        contentColor = PilotColors.White,
                    ),
                ) {
                    Text(
                        stringResource(if (state.firstRun) R.string.common_continue else R.string.common_done),
                        fontWeight = FontWeight.Bold,
                    )
                }
                OutlinedButton(
                    onClick = actions::recheck,
                    enabled = !state.busy,
                    modifier = Modifier.height(50.dp),
                    shape = RoundedCornerShape(17.dp),
                    border = BorderStroke(1.dp, PilotColors.LineStrong),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PilotColors.Ink),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Text(
                        stringResource(R.string.common_check_again),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (failing == 0 && passed < state.checks.size) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "完成准备需要全部项目正常：还有 ${state.checks.size - passed} 项未完成。",
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = Color(0xFF6B5A3C),
                )
            }
        }
    }
    if (state.pairing) PairingDialog(state, actions)
}

@Composable
private fun ChecksHero(
    state: ChecksState,
    failing: Int,
    ok: Boolean,
    passed: Int,
) {
    val accent = when {
        failing > 0 -> PilotColors.Coral
        ok -> PilotColors.Primary
        else -> PilotColors.Muted
    }
    val startColor = when {
        failing > 0 -> Color(0xFFFFE9E3)
        ok -> Color(0xFFD7F3E8)
        else -> Color(0xFFE8F2EC)
    }
    val borderColor = when {
        failing > 0 -> Color(0xFFF1D5CE)
        ok -> Color(0xFFD2E9DD)
        else -> PilotColors.Line
    }
    val summary = when {
        state.checks.isEmpty() -> stringResource(R.string.checks_checking)
        failing > 0 -> stringResource(
            if (failing == 1) R.string.checks_summary_one else R.string.checks_summary_many,
        )
        else -> stringResource(R.string.checks_summary_ok)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(startColor, PilotColors.Surface)))
            .border(1.dp, borderColor, RoundedCornerShape(24.dp))
            .padding(horizontal = 17.dp, vertical = 15.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(PilotColors.White),
                contentAlignment = Alignment.Center,
            ) {
                PIcon(if (failing > 0) PilotIcons.Shield else PilotIcons.Check, 22.dp, accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "设备状态",
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    summary,
                    modifier = Modifier.testTag("checks-summary"),
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = PilotColors.Ink,
                )
            }
        }
        if (state.checks.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PilotTag(
                    "$passed / ${state.checks.size} 项正常",
                    PilotColors.White.copy(alpha = 0.82f),
                    Color(0xFF365C4D),
                    fontSize = 9.5.sp,
                    horizontalPadding = 9.dp,
                    verticalPadding = 4.dp,
                )
                if (failing > 0) {
                    PilotTag(
                        "$failing 项需处理",
                        PilotColors.White.copy(alpha = 0.82f),
                        PilotColors.Coral,
                        fontSize = 9.5.sp,
                        horizontalPadding = 9.dp,
                        verticalPadding = 4.dp,
                    )
                } else if (passed < state.checks.size) {
                    PilotTag(
                        "${state.checks.size - passed} 项建议或待确认",
                        PilotColors.White.copy(alpha = 0.82f),
                        Color(0xFF916019),
                        fontSize = 9.5.sp,
                        horizontalPadding = 9.dp,
                        verticalPadding = 4.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun CheckCard(c: DeviceChecks.Check, state: ChecksState, actions: ChecksActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("check-${c.id.name}")
            .pilotCard(RoundedCornerShape(20.dp), borderColor = Color(0xFFE0EBE4), elevation = 1.dp)
            .padding(14.dp),
    ) {
        PilotCheckSummaryRow(check = c, badgeSize = 34.dp)
        when (c.fix) {
            DeviceChecks.Fix.SHELL -> {
                Spacer(Modifier.height(10.dp))
                ShellFix(c, state, actions)
            }
            DeviceChecks.Fix.BATTERY_DIALOG -> {
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(
                        onClick = actions::requestBatteryExemption,
                        modifier = Modifier.height(36.dp),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, Color(0xFFA9D5C4)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PilotColors.PrimaryDeep),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    ) {
                        Text(
                            stringResource(R.string.checks_allow),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            null -> {}
        }
    }
}

@Composable
private fun ShellFix(c: DeviceChecks.Check, state: ChecksState, actions: ChecksActions) {
    // Unknown: read it first; it may already be fine. A problem: change it.
    val fix = c.state == DeviceChecks.State.FAIL
    val verb = stringResource(if (fix) R.string.common_fix else R.string.common_check)
    val adb = c.commands.joinToString("\n") { "adb shell $it" }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PilotColors.SurfaceSoft)
            .border(1.dp, Color(0xFFE7F0EA), RoundedCornerShape(16.dp))
            .padding(11.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Wireless debugging is offered only for the phantom-process limit.
            if (c.id == DeviceChecks.Id.PHANTOM) {
                ShellActionButton(
                    label = stringResource(R.string.checks_with_wireless, verb),
                    enabled = !state.busy,
                    onClick = actions::startPairing,
                )
            }
            if (state.root) {
                ShellActionButton(
                    label = stringResource(R.string.checks_with_root, verb),
                    enabled = !state.busy,
                    onClick = { actions.shell(c.id, Via.ROOT, fix) },
                )
            }
            if (state.shizuku != ShizukuShell.State.NOT_INSTALLED) {
                ShellActionButton(
                    label = stringResource(R.string.checks_with_shizuku, verb),
                    enabled = !state.busy,
                    onClick = { actions.shell(c.id, Via.SHIZUKU, fix) },
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(
            stringResource(
                if (state.root || state.shizuku != ShizukuShell.State.NOT_INSTALLED) {
                    R.string.checks_from_computer
                } else {
                    R.string.checks_from_computer_adb
                },
            ),
            fontSize = 10.5.sp,
            lineHeight = 15.5.sp,
            color = PilotColors.Muted,
        )
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(PilotColors.White)
                .border(1.dp, PilotColors.Line, RoundedCornerShape(11.dp))
                .padding(horizontal = 9.dp, vertical = 8.dp),
        ) {
            SelectionContainer {
                Text(
                    adb,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 15.sp,
                    color = PilotColors.Ink,
                    modifier = Modifier.testTag("adb-${c.id.name}"),
                )
            }
        }
        TextButton(
            onClick = { actions.copyCommands(adb) },
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
        ) {
            Text(
                stringResource(R.string.checks_copy_commands),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = PilotColors.PrimaryDeep,
            )
        }
    }
}

@Composable
private fun ShellActionButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.height(36.dp),
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = PilotColors.Ink,
            contentColor = PilotColors.White,
            disabledContainerColor = PilotColors.Disabled,
            disabledContentColor = PilotColors.Muted,
        ),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 0.dp),
    ) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/** Wireless debugging pairing: the code is typed here (split screen) or in the notification. */
@Composable
private fun PairingDialog(state: ChecksState, actions: ChecksActions) {
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = actions::cancelPairing,
        containerColor = PilotColors.Surface,
        title = { Text(stringResource(R.string.setup_pairing_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.setup_pairing_body))
                Text(stringResource(R.string.setup_pairing_shell_access))
                listOf(
                    stringResource(R.string.setup_step_wifi),
                    stringResource(R.string.setup_step_pair),
                    stringResource(R.string.setup_step_code),
                ).forEachIndexed { i, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${i + 1}", fontWeight = FontWeight.Bold)
                        Text(step)
                    }
                }
                val status = when (val s = state.pair) {
                    PairState.Idle -> null
                    PairState.Searching -> stringResource(R.string.setup_waiting)
                    is PairState.Ready -> stringResource(R.string.setup_pairing_found, s.port)
                    is PairState.Working -> s.step
                    PairState.Done -> stringResource(R.string.setup_pairing_done)
                    is PairState.Failed -> s.message
                }
                status?.let {
                    Text(
                        it,
                        color = if (state.pair is PairState.Failed) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                if (state.pair is PairState.Done) {
                    Text(stringResource(R.string.setup_pairing_done_note))
                }
                when (state.pair) {
                    PairState.Done -> {}
                    is PairState.Ready, is PairState.Failed -> {
                        OutlinedTextField(
                            value = code,
                            onValueChange = { code = it.filter(Char::isDigit).take(6) },
                            singleLine = true,
                            label = { Text(stringResource(R.string.setup_pairing_code)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        )
                    }
                    else -> {}
                }
            }
        },
        confirmButton = {
            when (state.pair) {
                PairState.Done -> TextButton(onClick = actions::cancelPairing) {
                    Text(stringResource(R.string.action_close))
                }
                is PairState.Ready, is PairState.Failed -> Button(
                    onClick = { if (code.length == 6) actions.submitPairingCode(code) },
                    enabled = code.length == 6,
                ) {
                    Text(stringResource(R.string.setup_pair))
                }
                is PairState.Working -> {}
                else -> Button(onClick = actions::openWirelessSettings) {
                    Text(stringResource(R.string.setup_open_wireless))
                }
            }
        },
        dismissButton = {
            if (state.pair !is PairState.Done) {
                TextButton(onClick = actions::cancelPairing) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )
}
