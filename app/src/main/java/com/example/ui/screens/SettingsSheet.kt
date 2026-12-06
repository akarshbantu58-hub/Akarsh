package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.MouseInputMode
import com.example.viewmodel.WinDroidUiState
import kotlin.math.roundToInt

@Composable
fun SettingsDialog(
    uiState: WinDroidUiState,
    onDismiss: () -> Unit,
    onDarkModeChange: (Boolean) -> Unit,
    onMouseModeChange: (MouseInputMode) -> Unit,
    onAutoLandscapeChange: (Boolean) -> Unit,
    onKeyboardScaleChange: (Float) -> Unit,
    onKeyboardOpacityChange: (Float) -> Unit,
    onImportUefiFirmware: () -> Unit,
) {
    val settings = uiState.settings
    val hw = uiState.hardware

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("WINDROID-11 Settings") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dark Fluent Theme", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Dark mode by default; disable for Light Mica mode",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.darkMode,
                        onCheckedChange = onDarkModeChange,
                        modifier = Modifier.testTag("settings_dark_mode_switch"),
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Landscape VM Display", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Rotate automatically to landscape when viewing VM display",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.autoLandscapeDisplay,
                        onCheckedChange = onAutoLandscapeChange,
                    )
                }

                HorizontalDivider()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Virtual Mouse Mode", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MouseInputMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.mouseInputMode == mode,
                                onClick = { onMouseModeChange(mode) },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                }

                Column {
                    Text(
                        text = "On-Screen PC Keyboard Scale (${(settings.keyboardScale * 100).roundToInt()}%)",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Slider(
                        value = settings.keyboardScale,
                        onValueChange = onKeyboardScaleChange,
                        valueRange = 0.78f..1.25f,
                    )
                    Text(
                        text = "Keyboard Opacity (${(settings.keyboardOpacity * 100).roundToInt()}%)",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Slider(
                        value = settings.keyboardOpacity,
                        onValueChange = onKeyboardOpacityChange,
                        valueRange = 0.50f..1.0f,
                    )
                }

                HorizontalDivider()

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("UEFI Firmware (OVMF_CODE.fd)", style = MaterialTheme.typography.titleSmall)
                    val hasUefi = uiState.engineState?.runtimeStatus?.hasUefiFirmware == true
                    Text(
                        text = if (hasUefi) {
                            "OVMF_CODE.fd is installed in private app storage."
                        } else {
                            "Import an OVMF x86_64 UEFI firmware image (.fd) for Windows 11 GPT booting."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = onImportUefiFirmware,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_import_uefi_button"),
                    ) {
                        Text("Import OVMF_CODE.fd via Storage Picker")
                    }
                }

                if (hw != null) {
                    HorizontalDivider()
                    Text(
                        text = "Target Hardware Profile: ${hw.deviceModel} • ${hw.totalRamMb} MB RAM • ${hw.primaryAbi}. x86_64 emulation runs via QEMU TCG without native KVM speed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("settings_done_button"),
            ) {
                Text("Done")
            }
        },
    )
}
