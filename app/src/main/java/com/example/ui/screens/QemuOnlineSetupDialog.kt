package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.QemuRuntimeStatus
import com.example.qemu.OnlineInstallStage
import com.example.qemu.OnlineInstallState
import com.example.qemu.QemuFirmwareAsset
import com.example.ui.components.formatBytes
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusErrorColor
import com.example.ui.theme.StatusPausedColor
import com.example.ui.theme.StatusRunningColor

@Composable
fun QemuOnlineSetupDialog(
    installState: OnlineInstallState,
    assets: List<QemuFirmwareAsset>,
    runtimeStatus: QemuRuntimeStatus?,
    onStartInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isBusy = installState.stage == OnlineInstallStage.DOWNLOADING ||
        installState.stage == OnlineInstallStage.VERIFYING
    val isDone = installState.stage == OnlineInstallStage.COMPLETED

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (isDone) Icons.Filled.CheckCircle else Icons.Filled.CloudDownload,
                    contentDescription = null,
                    tint = if (isDone) StatusRunningColor else MaterialTheme.colorScheme.primary,
                )
                Text("QEMU Online Firmware Setup")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = installState.statusDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                LinearProgressIndicator(
                    progress = { installState.overallProgress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape),
                    strokeCap = StrokeCap.Round,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${installState.completedCount}/${installState.totalCount.coerceAtLeast(assets.size)} components",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                    )
                    if (installState.downloadedBytes > 0L) {
                        Text(
                            text = formatBytes(installState.downloadedBytes),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                if (!installState.errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = StatusErrorColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, StatusErrorColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = StatusErrorColor, modifier = Modifier.size(18.dp))
                            Text(
                                text = installState.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    assets.forEach { asset ->
                        val installed = installState.installedFiles.contains(asset.fileName)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (installed) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (installed) StatusRunningColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = asset.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                // Transparent Android 16 W^X / Native Executable notice
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, StatusPausedColor.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = StatusPausedColor,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (runtimeStatus?.isReadyForBoot == true) {
                                "Native ARM64 QEMU binary is already bundled in this APK. Installing these online UEFI/BIOS ROMs completes your boot setup."
                            } else {
                                "Online install downloads non-executable UEFI OVMF & PC-BIOS ROMs (compliant with Android 16 W^X security). The native ARM64 QEMU engine (libqemu_system_x86_64.so) must be packaged into the APK at build time via GitHub Actions."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = if (isDone) onDismiss else onStartInstall,
                enabled = !isBusy,
                modifier = Modifier.testTag("online_qemu_install_button"),
            ) {
                if (!isDone) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = when {
                        isBusy -> "Installing..."
                        isDone -> "Done"
                        installState.stage == OnlineInstallStage.FAILED -> "Retry Download"
                        else -> "Install Online"
                    },
                )
            }
        },
        dismissButton = {
            if (!isDone) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("online_qemu_skip_button"),
                ) {
                    Text("Later")
                }
            }
        },
    )
}
