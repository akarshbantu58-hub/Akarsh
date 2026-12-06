package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.qemu.PcKeyMapper
import com.example.qemu.PcKeySpec
import com.example.ui.theme.JetBrainsMonoFamily

/**
 * Self-contained adjustable PC hardware keyboard overlay for UEFI Boot Manager,
 * BIOS setup, Windows Installer, and Windows desktop. Does not depend on Samsung/Android IME.
 */
@Composable
fun VirtualPcKeyboardOverlay(
    opacity: Float,
    scale: Float,
    onOpacityChange: (Float) -> Unit,
    onScaleChange: (Float) -> Unit,
    onKeyPress: (PcKeySpec, Set<PcKeySpec>) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeModifiers by remember { mutableStateOf(setOf<PcKeySpec>()) }
    var showAdjustControls by remember { mutableStateOf(false) }

    val keyHeight: Dp = (36.dp * scale).coerceIn(28.dp, 48.dp)
    val surfaceBg = Color(0xFF0E1522).copy(alpha = opacity.coerceIn(0.45f, 1f))

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .testTag("virtual_pc_keyboard"),
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        color = surfaceBg,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        shadowElevation = 10.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            // Top bar: UEFI / Windows quick combos + Adjust + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QuickComboChip("Ctrl+Alt+Del") {
                        val ctrl = PcKeyMapper.allKeys["ctrl"]!!
                        val alt = PcKeyMapper.allKeys["alt"]!!
                        val del = PcKeyMapper.allKeys["del"]!!
                        onKeyPress(del, setOf(ctrl, alt))
                    }
                    QuickComboChip("Alt+F4") {
                        val alt = PcKeyMapper.allKeys["alt"]!!
                        val f4 = PcKeyMapper.allKeys["f4"]!!
                        onKeyPress(f4, setOf(alt))
                    }
                    QuickComboChip("UEFI F2") {
                        onKeyPress(PcKeyMapper.allKeys["f2"]!!, emptySet())
                    }
                    QuickComboChip("Boot F12") {
                        onKeyPress(PcKeyMapper.allKeys["f12"]!!, emptySet())
                    }
                    QuickComboChip("Alt+Tab") {
                        val alt = PcKeyMapper.allKeys["alt"]!!
                        val tab = PcKeyMapper.allKeys["tab"]!!
                        onKeyPress(tab, setOf(alt))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showAdjustControls = !showAdjustControls },
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = "Adjust keyboard size and opacity",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("close_virtual_keyboard"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Hide virtual keyboard",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (showAdjustControls) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Size", color = Color.White, fontSize = 11.sp)
                    Slider(
                        value = scale,
                        onValueChange = onScaleChange,
                        valueRange = 0.78f..1.25f,
                        modifier = Modifier.weight(1f),
                    )
                    Text("Opacity", color = Color.White, fontSize = 11.sp)
                    Slider(
                        value = opacity,
                        onValueChange = onOpacityChange,
                        valueRange = 0.50f..1.0f,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Function Key Row (Esc, F1..F12, Del)
            KeyboardRow(
                keys = PcKeyMapper.functionRow,
                keyHeight = (keyHeight * 0.85f).coerceAtLeast(26.dp),
                activeModifiers = activeModifiers,
                onTapKey = { spec ->
                    onKeyPress(spec, activeModifiers)
                    activeModifiers = emptySet()
                },
            )

            // Number Row (1..0, -, =, Backspace)
            KeyboardRow(
                keys = PcKeyMapper.numberRow,
                keyHeight = keyHeight,
                activeModifiers = activeModifiers,
                onTapKey = { spec ->
                    onKeyPress(spec, activeModifiers)
                    activeModifiers = emptySet()
                },
            )

            // Top Alpha Row (Tab, Q..P, /)
            KeyboardRow(
                keys = PcKeyMapper.topAlphaRow,
                keyHeight = keyHeight,
                activeModifiers = activeModifiers,
                onTapKey = { spec ->
                    onKeyPress(spec, activeModifiers)
                    activeModifiers = emptySet()
                },
            )

            // Home Alpha Row (A..L, ;, Enter)
            KeyboardRow(
                keys = PcKeyMapper.homeAlphaRow,
                keyHeight = keyHeight,
                activeModifiers = activeModifiers,
                onTapKey = { spec ->
                    onKeyPress(spec, activeModifiers)
                    activeModifiers = emptySet()
                },
            )

            // Bottom Alpha Row (Shift, Z..M, ., Up)
            KeyboardRow(
                keys = PcKeyMapper.bottomAlphaRow,
                keyHeight = keyHeight,
                activeModifiers = activeModifiers,
                onTapKey = { spec ->
                    if (spec.isModifier) {
                        activeModifiers = if (activeModifiers.contains(spec)) {
                            activeModifiers - spec
                        } else {
                            activeModifiers + spec
                        }
                    } else {
                        onKeyPress(spec, activeModifiers)
                        activeModifiers = emptySet()
                    }
                },
            )

            // Control & Arrow Row (Ctrl, Win, Alt, Space, Left, Down, Right)
            KeyboardRow(
                keys = PcKeyMapper.controlRow,
                keyHeight = keyHeight,
                activeModifiers = activeModifiers,
                onTapKey = { spec ->
                    if (spec.isModifier) {
                        if (spec.id == "win" && activeModifiers.contains(spec)) {
                            // Tapping Win twice sends standalone Windows key press (Start menu)
                            activeModifiers = activeModifiers - spec
                            onKeyPress(spec, emptySet())
                        } else {
                            activeModifiers = if (activeModifiers.contains(spec)) {
                                activeModifiers - spec
                            } else {
                                activeModifiers + spec
                            }
                        }
                    } else {
                        onKeyPress(spec, activeModifiers)
                        activeModifiers = emptySet()
                    }
                },
            )
        }
    }
}

@Composable
private fun KeyboardRow(
    keys: List<PcKeySpec>,
    keyHeight: Dp,
    activeModifiers: Set<PcKeySpec>,
    onTapKey: (PcKeySpec) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        keys.forEach { spec ->
            val isActive = activeModifiers.contains(spec)
            Surface(
                shape = RoundedCornerShape(7.dp),
                color = when {
                    isActive -> MaterialTheme.colorScheme.primary
                    spec.isModifier -> Color(0xFF1F2E46)
                    else -> Color(0xFF172234)
                },
                border = BorderStroke(
                    width = 0.8.dp,
                    color = if (isActive) MaterialTheme.colorScheme.primary else Color(0xFF2D3F5C),
                ),
                modifier = Modifier
                    .weight(spec.weight)
                    .height(keyHeight)
                    .clickable { onTapKey(spec) }
                    .testTag("pc_key_${spec.id}"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = spec.label,
                        color = if (isActive) Color(0xFF002438) else Color(0xFFF2F6FC),
                        fontSize = if (spec.label.length > 2) 10.sp else 12.sp,
                        fontWeight = if (spec.isModifier || isActive) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = JetBrainsMonoFamily,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickComboChip(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFF1A2940),
        border = BorderStroke(1.dp, Color(0xFF31496B)),
    ) {
        Text(
            text = label,
            color = Color(0xFFCDEEFF),
            fontSize = 11.sp,
            fontFamily = JetBrainsMonoFamily,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
        )
    }
}
