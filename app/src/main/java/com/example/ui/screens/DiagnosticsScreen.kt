package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.model.DiagnosticReport
import com.example.ui.components.FluentMicaCard
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusErrorColor
import com.example.ui.theme.StatusPausedColor
import com.example.ui.theme.StatusRunningColor
import com.example.viewmodel.WinDroidUiState

@Composable
fun DiagnosticsScreen(
    uiState: WinDroidUiState,
    onBuildReportText: (DiagnosticReport?) -> String,
    onCopiedNotice: (String) -> Unit,
    onRefreshRuntime: () -> Unit,
    onClearLogs: () -> Unit,
    onClearReports: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val hw = uiState.hardware
    val runtime = uiState.engineState?.runtimeStatus
    val logs = uiState.engineState?.logs.orEmpty()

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
                Column(modifier = Modifier.weight(1f)) {
                    Text("Diagnostics & Crash Reports", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Redacted reports — never exposes personal files or storage paths",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalButton(
                    onClick = onRefreshRuntime,
                    modifier = Modifier.height(48.dp),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Primary Copy Crash Report Action
        item {
            Button(
                onClick = {
                    val reportText = onBuildReportText(null)
                    clipboard.setText(AnnotatedString(reportText))
                    onCopiedNotice("Crash & diagnostic report copied to clipboard (paths redacted).")
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("copy_crash_report_button"),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_copy_crash_report), style = MaterialTheme.typography.labelLarge)
            }
        }

        // Device, Runtime & SoundCard Null-Safety Telemetry Card
        item {
            FluentMicaCard(modifier = Modifier.fillMaxWidth()) {
                Text("Environment & QEMU Runtime Audit", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                DiagnosticKeyValue("App Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                DiagnosticKeyValue("Android Version", hw?.androidVersion ?: "Unknown")
                DiagnosticKeyValue("Device Model", hw?.deviceModel ?: "Unknown")
                DiagnosticKeyValue("Host ABI", hw?.supportedAbis?.joinToString(", ") ?: "Unknown")
                DiagnosticKeyValue(
                    "Host RAM",
                    "${hw?.availableRamMb ?: 0} MB free / ${hw?.totalRamMb ?: 0} MB total (VM Cap: ${hw?.recommendedMaxVmRamMb ?: 0} MB)",
                )
                DiagnosticKeyValue(
                    "QEMU Binary",
                    if (runtime?.isReadyForBoot == true) "Ready (${runtime.qemuBinaryPath?.substringAfterLast('/')})"
                    else "Not packaged in jniLibs/${runtime?.hostAbi ?: "arm64-v8a"}",
                )
                DiagnosticKeyValue(
                    "UEFI Firmware",
                    if (runtime?.hasUefiFirmware == true) "Installed (OVMF_CODE.fd)" else "Not installed",
                )
                DiagnosticKeyValue(
                    "Audio Guard",
                    "Machine.getSoundCard() = '${uiState.activeConfig.toMachine().getSoundCard()}' (null-safe)",
                )
            }
        }

        // Live QEMU Logs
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
                        Icon(Icons.Filled.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("QEMU Output Logs (${logs.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    OutlinedButton(
                        onClick = onClearLogs,
                        modifier = Modifier.height(40.dp),
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (logs.isEmpty()) {
                            "No QEMU logs yet. Press Boot PC to inspect real QEMU invocation and diagnostics."
                        } else {
                            logs.takeLast(45).joinToString("\n")
                        },
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        // Recorded Crash & Error Reports
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.BugReport, contentDescription = null, tint = StatusErrorColor)
                    Text("Recorded Reports (${uiState.crashReports.size})", style = MaterialTheme.typography.titleMedium)
                }
                if (uiState.crashReports.isNotEmpty()) {
                    OutlinedButton(onClick = onClearReports, modifier = Modifier.height(40.dp)) {
                        Text("Clear All")
                    }
                }
            }
        }

        if (uiState.crashReports.isEmpty()) {
            item {
                FluentMicaCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = StatusRunningColor.copy(alpha = 0.35f),
                ) {
                    Text(
                        text = "No crashes or VM boot failures recorded. All VM lifecycle guards are active.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(uiState.crashReports, key = { it.id }) { report ->
                CrashReportCard(
                    report = report,
                    onCopy = {
                        clipboard.setText(AnnotatedString(onBuildReportText(report)))
                        onCopiedNotice("Copied report '${report.title}' to clipboard.")
                    },
                )
            }
        }
    }
}

@Composable
private fun CrashReportCard(
    report: DiagnosticReport,
    onCopy: () -> Unit,
) {
    FluentMicaCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = StatusErrorColor.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = report.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = StatusErrorColor,
                )
                Text(
                    text = "${report.exceptionType} • ${formatTimestamp(report.timestampMillis)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(
                onClick = onCopy,
                modifier = Modifier.height(40.dp),
            ) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy report", modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Copy")
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = report.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        DiagnosticKeyValue("App / Android", "${report.appVersion} • ${report.androidVersion}")
        DiagnosticKeyValue("Device", report.deviceModel)
        DiagnosticKeyValue("VM Config", report.vmConfigSummary)
    }
}

@Composable
private fun DiagnosticKeyValue(key: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "$key:",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(108.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = JetBrainsMonoFamily,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
