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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.example.model.MouseInputMode
import com.example.qemu.OnlineInstallStage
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
    onOpenOnlineSetup: () -> Unit,
    onSignOut: () -> Unit,
    onRequestSignIn: () -> Unit,
    onRequestNotificationAccess: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
) {
    val settings = uiState.settings
    val hw = uiState.hardware
    val onlineDone = uiState.onlineInstallState.stage == OnlineInstallStage.COMPLETED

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
                // Firebase Account / Offline Mode Section
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (uiState.isSignedIn) "Firebase Cloud Account" else "Account & Cloud Sync",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    if (uiState.isSignedIn) {
                        Text(
                            text = buildString {
                                append(uiState.userDisplayName.ifBlank { "Google Account" })
                                if (uiState.userEmail.isNotBlank()) {
                                    append(" • ")
                                    append(uiState.userEmail)
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onSignOut()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Sign Out")
                        }
                    } else {
                        Text(
                            text = "Offline Local Mode (Sign-in skipped). Sign in with Google anytime to back up VM profiles and logs to Firebase.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onRequestSignIn()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_sign_in_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Login,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Sign in with Google")
                        }
                    }
                }

                HorizontalDivider()

                // Notification Access Section
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Notification Access", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (uiState.notificationAccessGranted) {
                            "Allowed — live VM status and QEMU firmware download alerts are active."
                        } else {
                            "Disabled — grant notification access to receive live VM status and firmware download progress."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (uiState.notificationAccessGranted) {
                        OutlinedButton(
                            onClick = onOpenNotificationSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_notification_access_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Open Notification Settings")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onRequestNotificationAccess,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_notification_access_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsOff,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Allow Notifications")
                        }
                    }
                }

                HorizontalDivider()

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

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("QEMU UEFI & BIOS Firmware", style = MaterialTheme.typography.titleSmall)
                    val hasUefi = uiState.engineState?.runtimeStatus?.hasUefiFirmware == true
                    Text(
                        text = if (onlineDone) {
                            "Online UEFI OVMF & PC-BIOS ROM pack (${uiState.onlineInstallState.installedVersion}) installed."
                        } else if (hasUefi) {
                            "OVMF_CODE.fd is installed in private app storage."
                        } else {
                            "Download upstream OVMF UEFI & QEMU BIOS ROMs online or import a local .fd file."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onOpenOnlineSetup()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_online_qemu_setup_button"),
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (onlineDone) "Verify / Re-download Firmware Online" else "Open Online QEMU Firmware Installer")
                    }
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
