package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.MouseInputMode
import com.example.model.VmStatus
import com.example.qemu.PcKeyMapper
import com.example.qemu.PcKeySpec
import com.example.ui.components.FloatingMouseControlPanel
import com.example.ui.components.FluentMicaCard
import com.example.ui.components.LiquidGlassProgressBar
import com.example.ui.components.VirtualPcKeyboardOverlay
import com.example.ui.components.VmStatusPill
import com.example.ui.components.formatUptime
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusErrorColor
import com.example.ui.theme.StatusPausedColor
import com.example.viewmodel.WinDroidUiState
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Live QEMU Virtual Machine display & control workspace.
 * - Renders actual guest frames received over RFB 3.8 from QEMU (`framebuffer`).
 * - Never fakes a Windows boot screen when QEMU is stopped or errors out; instead shows
 *   real runtime diagnostics, generated QEMU arguments, and live stderr/stdout logs.
 * - Supports external USB/Bluetooth keyboard events, floating virtual PC keyboard,
 *   and touchscreen virtual mouse controls.
 */
@Composable
fun VmDisplayScreen(
    uiState: WinDroidUiState,
    framebuffer: Bitmap?,
    displayResolution: Pair<Int, Int>,
    isDisplayConnected: Boolean,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onStartVm: () -> Unit,
    onPauseVm: () -> Unit,
    onResumeVm: () -> Unit,
    onRestartVm: () -> Unit,
    onShutdownVm: () -> Unit,
    onForceStopVm: () -> Unit,
    onOpenVmSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onSendPcKey: (PcKeySpec, Set<PcKeySpec>) -> Unit,
    onSendHardwareKey: (PcKeySpec, Boolean) -> Unit,
    onMoveCursorRelative: (Float, Float) -> Unit,
    onMoveCursorAbsolute: (Float, Float, Boolean) -> Unit,
    onMouseClick: (Boolean) -> Unit,
    onToggleDragLock: () -> Unit,
    onMouseScroll: (Boolean) -> Unit,
    onToggleMouseMode: () -> Unit,
    onKeyboardOpacityChange: (Float) -> Unit,
    onKeyboardScaleChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val engine = uiState.engineState
    val status = engine?.status ?: VmStatus.STOPPED
    var showKeyboard by remember { mutableStateOf(false) }
    var showMouseControls by remember { mutableStateOf(false) }
    var showConsoleOverlay by remember { mutableStateOf(false) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(status) {
        if (status == VmStatus.RUNNING) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060A10))
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { composeKeyEvent ->
                val native = composeKeyEvent.nativeKeyEvent
                val mapped = PcKeyMapper.fromAndroidKeyCode(native.keyCode)
                if (mapped != null) {
                    when (composeKeyEvent.type) {
                        KeyEventType.KeyDown -> {
                            onSendHardwareKey(mapped, true)
                            true
                        }
                        KeyEventType.KeyUp -> {
                            onSendHardwareKey(mapped, false)
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
    ) {
        // VM Control Bar (hidden in fullscreen until toggled back via floating button)
        AnimatedVisibility(visible = !isFullscreen) {
            Surface(
                color = Color(0xCC0E1626),
                border = BorderStroke(0.75.dp, Color(0x38FFFFFF)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VmStatusPill(status = status)
                            Text(
                                text = uiState.activeConfig.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                            )
                        }
                        Text(
                            text = "${displayResolution.first}×${displayResolution.second} • ${formatUptime(engine?.uptimeSeconds ?: 0L)}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = JetBrainsMonoFamily,
                            color = Color(0xFF9BB0C9),
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    // Scrollable complete VM control toolbar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VmControlChip(
                            label = stringResource(R.string.vm_ctrl_start),
                            icon = Icons.Filled.PlayArrow,
                            enabled = status == VmStatus.STOPPED || status == VmStatus.ERROR,
                            accent = Color(0xFF2ECC71),
                            onClick = onStartVm,
                            testTag = "vm_ctrl_start",
                        )
                        VmControlChip(
                            label = stringResource(R.string.vm_ctrl_pause),
                            icon = Icons.Filled.Pause,
                            enabled = status == VmStatus.RUNNING,
                            onClick = onPauseVm,
                            testTag = "vm_ctrl_pause",
                        )
                        VmControlChip(
                            label = stringResource(R.string.vm_ctrl_resume),
                            icon = Icons.Filled.PlayArrow,
                            enabled = status == VmStatus.PAUSED,
                            accent = Color(0xFF4CC2FF),
                            onClick = onResumeVm,
                            testTag = "vm_ctrl_resume",
                        )
                        VmControlChip(
                            label = stringResource(R.string.vm_ctrl_restart),
                            icon = Icons.Filled.RestartAlt,
                            enabled = status == VmStatus.RUNNING || status == VmStatus.PAUSED,
                            onClick = onRestartVm,
                            testTag = "vm_ctrl_restart",
                        )
                        VmControlChip(
                            label = stringResource(R.string.vm_ctrl_shutdown),
                            icon = Icons.Filled.PowerSettingsNew,
                            enabled = status == VmStatus.RUNNING || status == VmStatus.PAUSED || status == VmStatus.STARTING,
                            onClick = onShutdownVm,
                            testTag = "vm_ctrl_shutdown",
                        )
                        VmControlChip(
                            label = stringResource(R.string.vm_ctrl_force_stop),
                            icon = Icons.Filled.Dangerous,
                            enabled = status != VmStatus.STOPPED,
                            accent = StatusErrorColor,
                            onClick = onForceStopVm,
                            testTag = "vm_ctrl_force_stop",
                        )
                        VmControlChip(
                            label = stringResource(R.string.vm_ctrl_fullscreen),
                            icon = Icons.Filled.Fullscreen,
                            enabled = true,
                            onClick = onToggleFullscreen,
                            testTag = "vm_ctrl_fullscreen",
                        )
                        VmControlChip(
                            label = stringResource(R.string.vm_ctrl_keyboard),
                            icon = Icons.Filled.Keyboard,
                            enabled = true,
                            highlighted = showKeyboard,
                            onClick = { showKeyboard = !showKeyboard },
                            testTag = "vm_ctrl_keyboard",
                        )
                        VmControlChip(
                            label = stringResource(R.string.vm_ctrl_mouse),
                            icon = Icons.Filled.Mouse,
                            enabled = true,
                            highlighted = showMouseControls,
                            onClick = { showMouseControls = !showMouseControls },
                            testTag = "vm_ctrl_mouse",
                        )
                        VmControlChip(
                            label = "Console",
                            icon = Icons.Filled.Terminal,
                            enabled = true,
                            highlighted = showConsoleOverlay,
                            onClick = { showConsoleOverlay = !showConsoleOverlay },
                            testTag = "vm_ctrl_console",
                        )
                        VmControlChip(
                            label = stringResource(R.string.vm_ctrl_settings),
                            icon = Icons.Filled.Tune,
                            enabled = true,
                            onClick = onOpenVmSettings,
                            testTag = "vm_ctrl_settings",
                        )
                    }
                }
            }
        }

        // Main VM Display Stage + Floating Input Overlays
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { canvasSize = it },
        ) {
            if (framebuffer != null && isDisplayConnected && (status == VmStatus.RUNNING || status == VmStatus.PAUSED)) {
                // Live QEMU RFB Framebuffer Surface with Touchscreen Pointer Handling
                val guestW = displayResolution.first.coerceAtLeast(1)
                val guestH = displayResolution.second.coerceAtLeast(1)
                val mouseMode = uiState.settings.mouseInputMode

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("qemu_framebuffer_canvas")
                        .pointerInput(mouseMode, guestW, guestH, canvasSize) {
                            detectTapGestures(
                                onTap = { offset ->
                                    if (mouseMode == MouseInputMode.DIRECT_TOUCH) {
                                        val mapped = mapCanvasToGuest(offset, canvasSize, guestW, guestH)
                                        onMoveCursorAbsolute(mapped.x, mapped.y, false)
                                    }
                                    onMouseClick(false)
                                },
                                onLongPress = { offset ->
                                    if (mouseMode == MouseInputMode.DIRECT_TOUCH) {
                                        val mapped = mapCanvasToGuest(offset, canvasSize, guestW, guestH)
                                        onMoveCursorAbsolute(mapped.x, mapped.y, false)
                                    }
                                    onMouseClick(true)
                                },
                            )
                        }
                        .pointerInput(mouseMode, guestW, guestH, canvasSize) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                if (mouseMode == MouseInputMode.DIRECT_TOUCH) {
                                    val mapped = mapCanvasToGuest(change.position, canvasSize, guestW, guestH)
                                    onMoveCursorAbsolute(mapped.x, mapped.y, true)
                                } else {
                                    onMoveCursorRelative(dragAmount.x * 1.35f, dragAmount.y * 1.35f)
                                }
                            }
                        },
                ) {
                    if (framebuffer.isRecycled || framebuffer.width <= 0 || framebuffer.height <= 0 || size.width <= 0f || size.height <= 0f) {
                        return@Canvas
                    }
                    val scale = min(size.width / framebuffer.width, size.height / framebuffer.height)
                    val dstW = (framebuffer.width * scale).roundToInt().coerceAtLeast(1)
                    val dstH = (framebuffer.height * scale).roundToInt().coerceAtLeast(1)
                    val dstX = ((size.width - dstW) / 2f).roundToInt()
                    val dstY = ((size.height - dstH) / 2f).roundToInt()

                    drawImage(
                        image = framebuffer.asImageBitmap(),
                        dstOffset = IntOffset(dstX, dstY),
                        dstSize = IntSize(dstW, dstH),
                    )

                    // Subtle virtual pointer reticle in Trackpad mode
                    if (mouseMode == MouseInputMode.TOUCHPAD) {
                        val cx = dstX + (uiState.cursorX / guestW) * dstW
                        val cy = dstY + (uiState.cursorY / guestH) * dstH
                        drawCircle(
                            color = Color(0xCC4CC2FF),
                            radius = 6f,
                            center = Offset(cx, cy),
                        )
                    }
                }
            } else {
                // Authentic non-simulated VM Stage: displays exact status, real QEMU error, or boot readiness
                VmHonestStagePanel(
                    uiState = uiState,
                    onStartVm = onStartVm,
                    onOpenVmSettings = onOpenVmSettings,
                    onOpenDiagnostics = onOpenDiagnostics,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Optional Live QEMU Console Log Overlay
            if (showConsoleOverlay) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xE80A0F18),
                    border = BorderStroke(1.dp, Color(0xFF2B3E5A)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                        .fillMaxWidth(0.92f)
                        .height(210.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .padding(10.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = "QEMU Live Console & Input Feed",
                            color = Color(0xFF4CC2FF),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (!engine?.lastInputEvent.isNullOrBlank()) {
                            Text(
                                text = "Last Input: ${engine?.lastInputEvent}",
                                color = Color(0xFF9BE7B8),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        val logs = engine?.logs.orEmpty()
                        Text(
                            text = if (logs.isEmpty()) "No QEMU process output yet." else logs.takeLast(35).joinToString("\n"),
                            color = Color(0xFFD6E2F0),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                        )
                    }
                }
            }

            // Exit Fullscreen floating button when in Fullscreen mode
            if (isFullscreen) {
                Surface(
                    onClick = onToggleFullscreen,
                    shape = CircleShape,
                    color = Color(0xDD142133),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .size(48.dp)
                        .testTag("exit_fullscreen_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.CloseFullscreen,
                            contentDescription = "Exit fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Floating Keyboard Toggle Button (Bottom-Start)
            if (!showKeyboard) {
                Surface(
                    onClick = { showKeyboard = true },
                    shape = CircleShape,
                    color = Color(0xE8142133),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                        .size(48.dp)
                        .testTag("floating_keyboard_button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Keyboard,
                            contentDescription = "Open virtual PC keyboard",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            // Floating Mouse Controls (Bottom-End)
            FloatingMouseControlPanel(
                expanded = showMouseControls,
                mouseMode = uiState.settings.mouseInputMode,
                isDragLocked = uiState.isDragLocked,
                onToggleExpanded = { showMouseControls = !showMouseControls },
                onToggleMouseMode = onToggleMouseMode,
                onLeftClick = { onMouseClick(false) },
                onRightClick = { onMouseClick(true) },
                onToggleDragLock = onToggleDragLock,
                onScrollUp = { onMouseScroll(true) },
                onScrollDown = { onMouseScroll(false) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(14.dp),
            )
        }

        // Docked Adjustable Virtual PC Keyboard Overlay
        AnimatedVisibility(visible = showKeyboard) {
            VirtualPcKeyboardOverlay(
                opacity = uiState.settings.keyboardOpacity,
                scale = uiState.settings.keyboardScale,
                onOpacityChange = onKeyboardOpacityChange,
                onScaleChange = onKeyboardScaleChange,
                onKeyPress = onSendPcKey,
                onClose = { showKeyboard = false },
            )
        }
    }
}

@Composable
private fun VmHonestStagePanel(
    uiState: WinDroidUiState,
    onStartVm: () -> Unit,
    onOpenVmSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val engine = uiState.engineState
    val status = engine?.status ?: VmStatus.STOPPED
    val runtime = engine?.runtimeStatus

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FluentMicaCard(
            borderColor = when (status) {
                VmStatus.ERROR -> StatusErrorColor.copy(alpha = 0.65f)
                VmStatus.STARTING -> Color(0xFF5AC8FA).copy(alpha = 0.72f)
                else -> Color(0x45FFFFFF)
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (status == VmStatus.ERROR) Icons.Filled.WarningAmber else Icons.Filled.Terminal,
                        contentDescription = null,
                        tint = if (status == VmStatus.ERROR) StatusErrorColor else Color(0xFF5AC8FA),
                    )
                    Column {
                        Text(
                            text = when (status) {
                                VmStatus.STOPPED -> "Display Idle — VM Powered Off"
                                VmStatus.STARTING -> "Initializing QEMU x86_64 Engine..."
                                VmStatus.RUNNING -> "Waiting for Guest Display Framebuffer (RFB)..."
                                VmStatus.PAUSED -> "Virtual Machine Paused"
                                VmStatus.ERROR -> engine?.statusMessage ?: "VM Boot Error"
                            },
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Host ABI: ${runtime?.hostAbi ?: "unknown"} • Target Guest: x86_64 (TCG)",
                            color = Color(0xFF93A8C4),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                        )
                    }
                }

                // Live VM Boot / Framebuffer Connection Progress Bar
                if (status == VmStatus.STARTING || status == VmStatus.RUNNING) {
                    LiquidGlassProgressBar(
                        progress = 0f,
                        indeterminate = true,
                        label = if (status == VmStatus.STARTING) {
                            "Booting QEMU x86_64 Virtual Machine..."
                        } else {
                            "Waiting for RFB 3.8 Framebuffer Stream..."
                        },
                        height = 9.dp,
                        modifier = Modifier.testTag("vm_boot_progress_bar"),
                    )
                } else {
                    val hostTotalRam = (uiState.hardware?.totalRamMb ?: 4096).coerceAtLeast(1024)
                    val ramShare = (uiState.activeConfig.ramMb.toFloat() / hostTotalRam.toFloat()).coerceIn(0f, 1f)
                    LiquidGlassProgressBar(
                        progress = ramShare,
                        label = "Configured VM Memory Allocation",
                        valueText = "${uiState.activeConfig.ramMb} MB / $hostTotalRam MB",
                        height = 8.dp,
                    )
                }

                if (!engine?.lastError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xAA2A1219),
                        border = BorderStroke(1.dp, StatusErrorColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = engine?.lastError.orEmpty(),
                            color = Color(0xFFFFD6DC),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                } else if (runtime != null) {
                    Text(
                        text = runtime.summary,
                        color = if (runtime.isReadyForBoot) Color(0xFF9BE7B8) else StatusPausedColor,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                if (!engine?.lastCommand.isNullOrBlank()) {
                    Text(
                        text = "QEMU Launch Arguments",
                        color = Color(0xFF8AB4E8),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF090E17),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = engine?.lastCommand.orEmpty(),
                            color = Color(0xFFC2D4E8),
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (status == VmStatus.STOPPED || status == VmStatus.ERROR) {
                        Button(
                            onClick = onStartVm,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("stage_boot_pc_button"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Boot PC")
                        }
                    }
                    FilledTonalButton(
                        onClick = onOpenVmSettings,
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("VM Config")
                    }
                    OutlinedButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Filled.BugReport, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Logs")
                    }
                }
            }
        }
    }
}

@Composable
private fun VmControlChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    highlighted: Boolean = false,
    accent: Color = Color(0xFF4CC2FF),
) {
    Surface(
        onClick = { if (enabled) onClick() },
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = when {
            highlighted -> accent.copy(alpha = 0.25f)
            enabled -> Color(0xFF172437)
            else -> Color(0xFF101824)
        },
        border = BorderStroke(
            width = 1.dp,
            color = when {
                highlighted -> accent
                enabled -> Color(0xFF2B3F5E)
                else -> Color(0xFF1B2638)
            },
        ),
        modifier = Modifier
            .height(40.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) (if (highlighted) accent else Color.White) else Color(0xFF566882),
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                color = if (enabled) Color.White else Color(0xFF566882),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

private fun mapCanvasToGuest(
    touch: Offset,
    canvasSize: IntSize,
    guestW: Int,
    guestH: Int,
): Offset {
    if (canvasSize.width <= 0 || canvasSize.height <= 0) return Offset.Zero
    val scale = min(canvasSize.width.toFloat() / guestW, canvasSize.height.toFloat() / guestH)
    val dstW = guestW * scale
    val dstH = guestH * scale
    val dstX = (canvasSize.width - dstW) / 2f
    val dstY = (canvasSize.height - dstH) / 2f
    val gx = ((touch.x - dstX) / scale).coerceIn(0f, (guestW - 1).toFloat())
    val gy = ((touch.y - dstY) / scale).coerceIn(0f, (guestH - 1).toFloat())
    return Offset(gx, gy)
}
