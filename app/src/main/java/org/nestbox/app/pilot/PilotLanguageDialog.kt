// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.nestbox.app.AppLanguage
import org.nestbox.app.R

/** Follow system, Simplified Chinese or English. */
@Composable
internal fun PilotLanguageDialog(
    current: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.app_language_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.app_language_summary),
                    style = PilotType.Caption,
                )
                AppLanguage.entries.forEach { language ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = language == current,
                                onClick = { onSelect(language) },
                            )
                            .testTag("pilot-app-language-${language.name}"),
                    ) {
                        RadioButton(
                            selected = language == current,
                            onClick = { onSelect(language) },
                        )
                        Text(
                            stringResource(
                                when (language) {
                                    AppLanguage.System -> R.string.app_language_system
                                    AppLanguage.Chinese -> R.string.app_language_chinese
                                    AppLanguage.English -> R.string.app_language_english
                                },
                            ),
                            style = PilotType.Kicker,
                        )
                    }
                }
                Text(
                    stringResource(R.string.app_language_note),
                    style = PilotType.Caption,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) } },
    )
}
