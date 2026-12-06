package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.firebase.CloudVmProfile
import com.example.model.VmActivityItem
import com.example.model.VmStatus
import com.example.qemu.OnlineInstallStage
import com.example.ui.components.CreatorInstagramBadge
import com.example.ui.components.FluentMicaCard
import com.example.ui.components.HardwareMetricBar
import com.example.ui.components.LiquidGlassProgressBar
import com.example.ui.components.VmStatusPill
import com.example.ui.components.WinDroidLogoBadge
import com.example.ui.components.formatBytes
import com.example.ui.components.formatTimestamp
import com.example.ui.components.statusColor
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusPausedColor
import com.example.ui.theme.StatusRunningColor
import com.example.viewmodel.WinDroidUiState

@Composable
fun HomeScreen(
    uiState: WinDroidUiState,
    isWideScreen: Boolean,
    onBootPc: () -> Unit,
    onOpenConfig: () -> Unit,
    onImportIso: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDisplay: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenOnlineSetup: () -> Unit,
    onRestoreCloudProfile: (CloudVmProfile) -> Unit,
    onRequestSignIn: () -> Unit,
    onRequestNotificationAccess: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val status = uiState.engineState?.status ?: VmStatus.STOPPED
    val statusMessage = uiState.engineState?.statusMessage ?: "Virtual machine is powered off."
    val config = uiState.activeConfig
    val hw = uiState.hardware

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Top Header with WINDROID-11 Logo and Settings action
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    WinDroidLogoBadge(size = 46.dp)
                    Column {
                        Text(
                            text = stringResource(R.string.brand_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = stringResource(R.string.brand_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("home_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.cd_settings),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        // Hero Workstation Card with Fluent Bloom Artwork + Boot PC CTA
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = Color(0xFF0C111A),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_fluent_bloom_1796530519943),
                        contentDescription = stringResource(R.string.cd_fluent_backdrop),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                        alpha = 0.58f,
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xF00A0F18),
                                        Color(0xC00A0F18),
                                        Color(0x450A0F18),
                                    ),
                                ),
                            ),
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VmStatusPill(status = status)
                            Text(
                                text = "${config.cpuCores} vCPU • ${config.ramMb} MB • ${config.firmware.name}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCDEEFF),
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = config.name,
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = statusMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFFCFD9E6),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Workstation Readiness Progress Bar
                        val hasDisk = uiState.virtualDisks.isNotEmpty() || config.diskPath.isNotBlank()
                        val hasFirmware = uiState.engineState?.runtimeStatus?.hasUefiFirmware == true ||
                            uiState.onlineInstallState.stage == OnlineInstallStage.COMPLETED
                        val hasIsoReady = !config.isoUri.isNullOrBlank() && uiState.isoCurrentlyReadable
                        val hasQemuEngine = uiState.engineState?.runtimeStatus?.isReadyForBoot == true
                        val readyCount = listOf(hasDisk, hasFirmware, hasIsoReady, hasQemuEngine).count { it }

                        LiquidGlassProgressBar(
                            progress = readyCount / 4f,
                            indeterminate = status == VmStatus.STARTING,
                            label = if (status == VmStatus.STARTING) {
                                "Booting QEMU x86_64..."
                            } else {
                                "Workstation Readiness"
                            },
                            valueText = if (status == VmStatus.STARTING) {
                                "Starting"
                            } else {
                                "$readyCount/4 Ready"
                            },
                            accentColor = if (readyCount == 4) StatusRunningColor else MaterialTheme.colorScheme.primary,
                            height = 9.dp,
                            modifier = Modifier.testTag("home_readiness_progress_bar"),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val isActive = status == VmStatus.RUNNING || status == VmStatus.PAUSED || status == VmStatus.STARTING
                            Button(
                                onClick = if (isActive) onOpenDisplay else onBootPc,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("boot_pc_button"),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(
                                    imageVector = if (isActive) Icons.Filled.Computer else Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isActive) {
                                        stringResource(R.string.action_open_display)
                                    } else {
                                        stringResource(R.string.action_boot_pc)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }

                            FilledTonalButton(
                                onClick = onOpenConfig,
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("home_vm_config_button"),
                                shape = CircleShape,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Configure")
                            }
                        }
                    }
                }
            }
        }

        // Responsive Row (2-column on tablets like Tab A9 landscape, stacked on compact phones)
        item {
            if (isWideScreen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    SelectedIsoCard(
                        uiState = uiState,
                        onImportIso = onImportIso,
                        modifier = Modifier.weight(1f),
                    )
                    StorageAndHardwareCard(
                        uiState = uiState,
                        onOpenDiagnostics = onOpenDiagnostics,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SelectedIsoCard(
                        uiState = uiState,
                        onImportIso = onImportIso,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    StorageAndHardwareCard(
                        uiState = uiState,
                        onOpenDiagnostics = onOpenDiagnostics,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Quick Action Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onImportIso,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("home_import_iso_button"),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_import_iso), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onOpenConfig,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("home_config_quick_button"),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_vm_config), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("home_settings_quick_button"),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.action_settings), modifier = Modifier.size(18.dp))
                }
            }
        }

        // Firebase Cloud Sync & Online QEMU Firmware Setup Card
        item {
            CloudAndOnlineSetupCard(
                uiState = uiState,
                onOpenOnlineSetup = onOpenOnlineSetup,
                onRestoreCloudProfile = onRestoreCloudProfile,
                onRequestSignIn = onRequestSignIn,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Notification Access Card
        item {
            NotificationAccessCard(
                granted = uiState.notificationAccessGranted,
                onRequestAccess = onRequestNotificationAccess,
                onOpenSettings = onOpenNotificationSettings,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Honest Device & ARM64 TCG Emulation Limitations Banner (especially for 4 GB Tab A9)
        if (hw != null) {
            item {
                FluentMicaCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    borderColor = StatusPausedColor.copy(alpha = 0.35f),
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = null,
                            tint = StatusPausedColor,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "ARM64 Host & 4 GB RAM Performance Notice",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Host: ${hw.deviceModel} (${hw.primaryAbi}, ${hw.totalRamMb} MB RAM). Running x86_64 Windows on ARM64 uses QEMU TCG software translation. Safe VM RAM cap is ${hw.recommendedMaxVmRamMb} MB to prevent Android OOM termination; standard Windows 11 x64 may run slowly or fail to boot on 4 GB devices.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Recent VM Activity Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Recent VM Activity",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        if (uiState.recentActivity.isEmpty()) {
            item {
                FluentMicaCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No virtual machine sessions recorded yet. Import a Windows ISO and press Boot PC to begin.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(uiState.recentActivity.take(8), key = { it.id }) { activity ->
                ActivityRowCard(activity = activity)
            }
        }

        // Corner Creator & Instagram Attribution Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CreatorInstagramBadge(
                    showCreatedByPrefix = true,
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun SelectedIsoCard(
    uiState: WinDroidUiState,
    onImportIso: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val config = uiState.activeConfig
    val hasIso = !config.isoUri.isNullOrBlank()

    FluentMicaCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Album,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Selected Windows ISO",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            if (hasIso) {
                Surface(
                    shape = CircleShape,
                    color = if (uiState.isoCurrentlyReadable && config.isoFormatValid) {
                        StatusRunningColor.copy(alpha = 0.16f)
                    } else {
                        StatusPausedColor.copy(alpha = 0.18f)
                    },
                ) {
                    Text(
                        text = when {
                            !uiState.isoCurrentlyReadable -> "Missing"
                            config.isoFormatValid -> "Verified"
                            else -> "Unverified"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (uiState.isoCurrentlyReadable && config.isoFormatValid) {
                            StatusRunningColor
                        } else {
                            StatusPausedColor
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (hasIso) {
            Text(
                text = config.isoDisplayName ?: "Imported ISO Image",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Size: ${formatBytes(config.isoSizeBytes)} • Storage Access Framework",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!uiState.isoCurrentlyReadable) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "File moved or SAF permission expired — re-import ISO.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            Text(
                text = "No Windows ISO selected",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Import a user-provided Windows 11 Lite x64 or compatible x86_64 ISO from Android storage (no root required).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (uiState.isImportingIso) {
            Spacer(modifier = Modifier.height(10.dp))
            LiquidGlassProgressBar(
                progress = 0f,
                indeterminate = true,
                label = "Inspecting ISO-9660 / UDF Volume Header...",
                height = 8.dp,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        FilledTonalButton(
            onClick = onImportIso,
            enabled = !uiState.isImportingIso,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("iso_card_import_button"),
            shape = CircleShape,
        ) {
            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when {
                    uiState.isImportingIso -> "Validating ISO Header..."
                    hasIso -> "Change ISO Image"
                    else -> "Select ISO from Storage"
                },
            )
        }
    }
}

@Composable
private fun StorageAndHardwareCard(
    uiState: WinDroidUiState,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hw = uiState.hardware
    val runtime = uiState.engineState?.runtimeStatus

    FluentMicaCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Storage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Host Storage & Runtime",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Icon(
                imageVector = Icons.Filled.Memory,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (hw != null) {
            val usedRam = (hw.totalRamMb - hw.availableRamMb).coerceAtLeast(0)
            val ramRatio = if (hw.totalRamMb > 0) usedRam.toFloat() / hw.totalRamMb else 0f
            HardwareMetricBar(
                label = "Host RAM (Safe VM Cap: ${hw.recommendedMaxVmRamMb} MB)",
                valueText = "${hw.availableRamMb} MB free / ${hw.totalRamMb} MB",
                progress = ramRatio,
            )

            Spacer(modifier = Modifier.height(10.dp))

            val usedStorage = (hw.totalStorageBytes - hw.freeStorageBytes).coerceAtLeast(0L)
            val storageRatio = if (hw.totalStorageBytes > 0L) {
                usedStorage.toFloat() / hw.totalStorageBytes.toFloat()
            } else {
                0f
            }
            HardwareMetricBar(
                label = "Internal Storage (${uiState.virtualDisks.size} virtual disk${if (uiState.virtualDisks.size == 1) "" else "s"})",
                valueText = "${formatBytes(hw.freeStorageBytes)} free",
                progress = storageRatio,
                accentColor = MaterialTheme.colorScheme.secondary,
            )
        }

        if (runtime != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                onClick = onOpenDiagnostics,
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("runtime_status_pill"),
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.WarningAmber,
                        contentDescription = null,
                        tint = if (runtime.isReadyForBoot) StatusRunningColor else StatusPausedColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (runtime.isReadyForBoot) {
                            "QEMU x86_64 runtime verified (${runtime.hostAbi})"
                        } else {
                            "QEMU ARM64 native binary not bundled yet — tap for Diagnostics"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityRowCard(activity: VmActivityItem) {
    val dotColor = statusColor(activity.status)
    FluentMicaCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = 12.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activity.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = activity.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = formatTimestamp(activity.timestampMillis),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CloudAndOnlineSetupCard(
    uiState: WinDroidUiState,
    onOpenOnlineSetup: () -> Unit,
    onRestoreCloudProfile: (CloudVmProfile) -> Unit,
    onRequestSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val installState = uiState.onlineInstallState
    val isFirmwareReady = installState.stage == OnlineInstallStage.COMPLETED
    val latestCloudProfile = uiState.cloudProfiles.firstOrNull()

    FluentMicaCard(
        modifier = modifier,
        borderColor = if (isFirmwareReady) {
            StatusRunningColor.copy(alpha = 0.35f)
        } else {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudDone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = if (uiState.isSignedIn) {
                        "Firebase Cloud & Online QEMU Setup"
                    } else {
                        "Local Mode & Online QEMU Setup"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Surface(
                shape = CircleShape,
                color = if (isFirmwareReady) {
                    StatusRunningColor.copy(alpha = 0.16f)
                } else {
                    StatusPausedColor.copy(alpha = 0.18f)
                },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (isFirmwareReady) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = StatusRunningColor,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    Text(
                        text = if (isFirmwareReady) "Verified" else "Setup Ready",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isFirmwareReady) StatusRunningColor else StatusPausedColor,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (uiState.isSignedIn) {
                buildString {
                    append("Signed in as ")
                    append(uiState.userDisplayName.ifBlank { "Google Account" })
                    append(" • ")
                    append(uiState.cloudProfiles.size)
                    append(" cloud VM profile")
                    if (uiState.cloudProfiles.size != 1) append("s")
                    append(" • ")
                    append(uiState.cloudCrashCount)
                    append(" synced diagnostic log")
                    if (uiState.cloudCrashCount != 1) append("s")
                }
            } else {
                "Offline Local Mode — sign-in skipped. VM configs, virtual disks, and online QEMU firmware work locally without an account."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (uiState.isSignedIn && !uiState.cloudSyncError.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Cloud sync notice: ${uiState.cloudSyncError}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = installState.statusDetail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(modifier = Modifier.height(10.dp))
        LiquidGlassProgressBar(
            progress = installState.overallProgress,
            label = "QEMU Firmware Pack (${installState.completedCount}/${installState.totalCount.coerceAtLeast(uiState.onlineFirmwareAssets.size)})",
            valueText = if (installState.downloadedBytes > 0L) {
                "${(installState.overallProgress.coerceIn(0f, 1f) * 100).toInt()}% • ${formatBytes(installState.downloadedBytes)}"
            } else {
                "${(installState.overallProgress.coerceIn(0f, 1f) * 100).toInt()}%"
            },
            accentColor = if (isFirmwareReady) StatusRunningColor else MaterialTheme.colorScheme.primary,
            height = 9.dp,
            modifier = Modifier.testTag("home_firmware_progress_bar"),
        )

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilledTonalButton(
                onClick = onOpenOnlineSetup,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("home_online_qemu_setup_button"),
                shape = CircleShape,
            ) {
                Icon(
                    imageVector = if (isFirmwareReady) Icons.Filled.CheckCircle else Icons.Filled.CloudDownload,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isFirmwareReady) "QEMU Firmware Verified" else "Install QEMU Firmware Online",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (uiState.isSignedIn && latestCloudProfile != null) {
                OutlinedButton(
                    onClick = { onRestoreCloudProfile(latestCloudProfile) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("home_restore_cloud_profile_button"),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Restore")
                }
            } else if (!uiState.isSignedIn) {
                OutlinedButton(
                    onClick = onRequestSignIn,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("home_sign_in_button"),
                    shape = CircleShape,
                ) {
                    Icon(Icons.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sign In")
                }
            }
        }
    }
}

@Composable
private fun NotificationAccessCard(
    granted: Boolean,
    onRequestAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FluentMicaCard(
        modifier = modifier,
        borderColor = if (granted) {
            StatusRunningColor.copy(alpha = 0.35f)
        } else {
            StatusPausedColor.copy(alpha = 0.42f)
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (granted) {
                        Icons.Filled.NotificationsActive
                    } else {
                        Icons.Filled.NotificationsOff
                    },
                    contentDescription = null,
                    tint = if (granted) StatusRunningColor else StatusPausedColor,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Notification Access",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Surface(
                shape = CircleShape,
                color = if (granted) {
                    StatusRunningColor.copy(alpha = 0.16f)
                } else {
                    StatusPausedColor.copy(alpha = 0.18f)
                },
            ) {
                Text(
                    text = if (granted) "Allowed" else "Not Allowed",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (granted) StatusRunningColor else StatusPausedColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (granted) {
                "Live alerts are active for Windows VM status changes and online QEMU firmware downloads."
            } else {
                "Allow notifications to monitor Windows VM boot/pause status and QEMU firmware download progress."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(10.dp))
        if (granted) {
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("home_notification_access_button"),
                shape = CircleShape,
            ) {
                Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_notification_settings))
            }
        } else {
            FilledTonalButton(
                onClick = onRequestAccess,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("home_notification_access_button"),
                shape = CircleShape,
            ) {
                Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_enable_notifications))
            }
        }
    }
}

