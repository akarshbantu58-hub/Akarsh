package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AudioAdapter
import com.example.model.BootDevice
import com.example.model.DisplayResolution
import com.example.model.FirmwareType
import com.example.model.GraphicsAdapter
import com.example.model.NetworkAdapter
import com.example.model.VirtualDiskInfo
import com.example.model.VmConfig
import com.example.qemu.VmConfigValidator
import com.example.ui.components.FluentMicaCard
import com.example.ui.components.LiquidGlassProgressBar
import com.example.ui.components.formatBytes
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusErrorColor
import com.example.ui.theme.StatusPausedColor
import com.example.ui.theme.StatusRunningColor
import com.example.viewmodel.WinDroidUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VmConfigScreen(
    uiState: WinDroidUiState,
    onSaveConfig: (VmConfig) -> Unit,
    onImportIso: () -> Unit,
    onClearIso: () -> Unit,
    onImportFirmware: () -> Unit,
    onCreateDisk: (name: String, sizeGb: Int, format: String) -> Unit,
    onSelectDisk: (VirtualDiskInfo) -> Unit,
    onDeleteDisk: (VirtualDiskInfo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = uiState.activeConfig
    val hw = uiState.hardware

    var draft by remember(active.id, active.updatedAtMillis) { mutableStateOf(active) }
    var showCreateDiskDialog by remember { mutableStateOf(false) }

    // Keep disk/ISO synced when updated from SAF or disk creation
    LaunchedEffect(active.isoUri, active.isoDisplayName, active.diskPath, active.diskSizeGb) {
        draft = draft.copy(
            isoUri = active.isoUri,
            isoDisplayName = active.isoDisplayName,
            isoSizeBytes = active.isoSizeBytes,
            isoFormatValid = active.isoFormatValid,
            diskPath = active.diskPath,
            diskSizeGb = active.diskSizeGb,
            diskFormat = active.diskFormat,
        )
    }

    val maxHostCores = (hw?.cpuCores ?: 4).coerceIn(1, 8)
    val maxSafeRam = (hw?.recommendedMaxVmRamMb ?: 2048).coerceAtLeast(512)
    val liveValidation = remember(draft, hw, uiState.engineState?.runtimeStatus, uiState.isoCurrentlyReadable) {
        if (hw != null) {
            VmConfigValidator.validate(draft, hw, uiState.engineState?.runtimeStatus, uiState.isoCurrentlyReadable)
        } else {
            uiState.validation
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "VM Configuration",
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = "Validated for ${hw?.deviceModel ?: "Android Host"} (${hw?.totalRamMb ?: 4096} MB RAM)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = { onSaveConfig(draft) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("save_config_top_button"),
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save")
                }
            }
        }

        // Validation Status Summary Card
        if (liveValidation.issues.isNotEmpty()) {
            item {
                val hasBlocking = !liveValidation.isValid
                FluentMicaCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = if (hasBlocking) StatusErrorColor.copy(alpha = 0.5f) else StatusPausedColor.copy(alpha = 0.5f),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (hasBlocking) Icons.Filled.ErrorOutline else Icons.Filled.WarningAmber,
                            contentDescription = null,
                            tint = if (hasBlocking) StatusErrorColor else StatusPausedColor,
                        )
                        Text(
                            text = if (hasBlocking) "Action Required Before Boot" else "Compatibility Advisories",
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    liveValidation.issues.forEach { issue ->
                        Text(
                            text = "• [${issue.field}] ${issue.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (issue.isBlocking) StatusErrorColor else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }

        // Identity & Compute (VM Name, CPU Cores, RAM Allocation)
        item {
            FluentMicaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Identity, CPU & Memory", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { draft = draft.copy(name = it) },
                    label = { Text("Virtual Machine Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vm_name_input"),
                )

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("CPU Cores (vCPU)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${draft.cpuCores} / $maxHostCores host cores",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = draft.cpuCores.toFloat().coerceIn(1f, maxHostCores.toFloat()),
                    onValueChange = { draft = draft.copy(cpuCores = it.roundToInt().coerceIn(1, maxHostCores)) },
                    valueRange = 1f..maxHostCores.toFloat().coerceAtLeast(2f),
                    steps = (maxHostCores - 2).coerceAtLeast(0),
                    modifier = Modifier.testTag("cpu_cores_slider"),
                )
                LiquidGlassProgressBar(
                    progress = draft.cpuCores.toFloat() / maxHostCores.toFloat(),
                    accentColor = MaterialTheme.colorScheme.primary,
                    height = 7.dp,
                )

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("RAM Allocation", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${draft.ramMb} MB (Safe cap: $maxSafeRam MB)",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = draft.ramMb.toFloat().coerceIn(512f, maxSafeRam.toFloat()),
                    onValueChange = { raw ->
                        val snapped = ((raw / 128f).roundToInt() * 128).coerceIn(512, maxSafeRam)
                        draft = draft.copy(ramMb = snapped)
                    },
                    valueRange = 512f..maxSafeRam.toFloat().coerceAtLeast(1024f),
                    modifier = Modifier.testTag("ram_allocation_slider"),
                )
                LiquidGlassProgressBar(
                    progress = (draft.ramMb.toFloat() / maxSafeRam.toFloat()).coerceIn(0f, 1f),
                    accentColor = if (draft.ramMb > (maxSafeRam * 0.85f)) StatusPausedColor else StatusRunningColor,
                    height = 7.dp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Safe ceiling automatically reserves memory for Android 16 and QEMU TCG translation buffers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Virtual Storage & Disk Selection
        item {
            FluentMicaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Virtual Hard Disk", style = MaterialTheme.typography.titleMedium)
                    }
                    FilledTonalButton(
                        onClick = { showCreateDiskDialog = true },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("create_virtual_disk_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Disk")
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (uiState.isCreatingDisk) {
                    LiquidGlassProgressBar(
                        progress = 0f,
                        indeterminate = true,
                        label = "Allocating sparse virtual disk image...",
                        height = 8.dp,
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (uiState.virtualDisks.isEmpty()) {
                    Text(
                        text = "No virtual hard disks found. Create a sparse QCOW2 disk (uses < 300 KB until Windows installs).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        uiState.virtualDisks.forEach { disk ->
                            val selected = disk.filePath == draft.diskPath
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectDisk(disk) }
                                    .testTag("disk_item_${disk.id}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Filled.Storage,
                                            contentDescription = null,
                                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Column {
                                            Text(
                                                text = disk.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "${disk.virtualSizeGb} GB ${disk.format.uppercase()} • On disk: ${formatBytes(disk.actualSizeBytes)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onDeleteDisk(disk) },
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete virtual disk",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ISO, Firmware & Boot Device
        item {
            FluentMicaCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Album, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Boot Media & Firmware", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(12.dp))

                Text("Windows / OS ISO Image", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = draft.isoDisplayName?.let { "$it (${formatBytes(draft.isoSizeBytes)})" }
                        ?: "No ISO attached",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onImportIso,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("config_import_iso_button"),
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import ISO")
                    }
                    if (!draft.isoUri.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = onClearIso,
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text("Eject")
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("Boot Device Priority", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BootDevice.entries.forEach { boot ->
                        FilterChip(
                            selected = draft.bootDevice == boot,
                            onClick = { draft = draft.copy(bootDevice = boot) },
                            label = { Text(boot.label) },
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("System Firmware", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FirmwareType.entries.forEach { fw ->
                        FilterChip(
                            selected = draft.firmware == fw,
                            onClick = { draft = draft.copy(firmware = fw) },
                            label = { Text(fw.label) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val hasUefi = uiState.engineState?.runtimeStatus?.hasUefiFirmware == true
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (hasUefi) "OVMF_CODE.fd installed" else "OVMF_CODE.fd not imported",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasUefi) StatusRunningColor else StatusPausedColor,
                    )
                    OutlinedButton(
                        onClick = onImportFirmware,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("import_firmware_button"),
                    ) {
                        Text(stringResource(R.string.action_import_firmware))
                    }
                }
            }
        }

        // Display, Graphics, Audio & Network
        item {
            FluentMicaCard(modifier = Modifier.fillMaxWidth()) {
                Text("Display, Graphics, Audio & Network", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))

                Text("Display Resolution", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DisplayResolution.entries.forEach { res ->
                        FilterChip(
                            selected = draft.resolution == res,
                            onClick = { draft = draft.copy(resolution = res) },
                            label = { Text(res.label) },
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("Graphics Adapter", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GraphicsAdapter.entries.forEach { gfx ->
                        FilterChip(
                            selected = draft.graphics == gfx,
                            onClick = { draft = draft.copy(graphics = gfx) },
                            label = { Text(gfx.label) },
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("Virtual Audio (Null-Safe Machine.getSoundCard)", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AudioAdapter.entries.forEach { audio ->
                        FilterChip(
                            selected = draft.audioAdapter == audio,
                            onClick = { draft = draft.copy(audioAdapter = audio) },
                            label = { Text(audio.label) },
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text("Virtual Network Adapter", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    NetworkAdapter.entries.forEach { net ->
                        FilterChip(
                            selected = draft.networkAdapter == net,
                            onClick = { draft = draft.copy(networkAdapter = net) },
                            label = { Text(net.label) },
                        )
                    }
                }
            }
        }

        // Primary Save Configuration Button
        item {
            Button(
                onClick = { onSaveConfig(draft) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_configuration_button"),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(Icons.Filled.Save, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_save_config), style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showCreateDiskDialog) {
        CreateVirtualDiskDialog(
            onDismiss = { showCreateDiskDialog = false },
            onConfirm = { name, sizeGb, format ->
                showCreateDiskDialog = false
                onCreateDisk(name, sizeGb, format)
            },
        )
    }
}

@Composable
private fun CreateVirtualDiskDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, sizeGb: Int, format: String) -> Unit,
) {
    var diskName by remember { mutableStateOf("Windows 11 Drive") }
    var sizeGb by remember { mutableFloatStateOf(24f) }
    var format by remember { mutableStateOf("qcow2") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Sparse Virtual Disk") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = diskName,
                    onValueChange = { diskName = it },
                    label = { Text("Disk Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Virtual Capacity", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${sizeGb.roundToInt()} GB",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                    )
                }
                Slider(
                    value = sizeGb,
                    onValueChange = { sizeGb = it },
                    valueRange = 8f..128f,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = format == "qcow2",
                        onClick = { format = "qcow2" },
                        label = { Text("QCOW2 Sparse (Recommended)") },
                    )
                    FilterChip(
                        selected = format == "raw",
                        onClick = { format = "raw" },
                        label = { Text("RAW") },
                    )
                }
                Text(
                    text = "QCOW2 v3 starts at ~256 KB on internal storage and grows dynamically as Windows writes files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(diskName, sizeGb.roundToInt(), format) }) {
                Text("Create Disk")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
