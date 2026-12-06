package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.MouseInputMode
import com.example.ui.theme.JetBrainsMonoFamily

/**
 * Floating Virtual Mouse control bar kept accessible while the VM is running.
 * Supports Left-Click, Right-Click, Drag-Lock, Scroll Up/Down, and Direct Touch vs Trackpad toggle.
 */
@Composable
fun FloatingMouseControlPanel(
    expanded: Boolean,
    mouseMode: MouseInputMode,
    isDragLocked: Boolean,
    onToggleExpanded: () -> Unit,
    onToggleMouseMode: () -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onToggleDragLock: () -> Unit,
    onScrollUp: () -> Unit,
    onScrollDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AnimatedVisibility(visible = expanded) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xE8101927),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                shadowElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Mode pill: Direct Touch vs Trackpad
                    Surface(
                        onClick = onToggleMouseMode,
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF1A2940),
                        border = BorderStroke(1.dp, Color(0xFF334E73)),
                        modifier = Modifier.testTag("mouse_mode_toggle_button"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (mouseMode == MouseInputMode.DIRECT_TOUCH) {
                                    Icons.Filled.TouchApp
                                } else {
                                    Icons.Filled.Mouse
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = mouseMode.label,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    // Left & Right Click buttons
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MouseActionPill(
                            label = "L-Click",
                            highlighted = false,
                            onClick = onLeftClick,
                            testTag = "mouse_left_click_button",
                        )
                        MouseActionPill(
                            label = "R-Click",
                            highlighted = false,
                            onClick = onRightClick,
                            testTag = "mouse_right_click_button",
                        )
                    }

                    // Drag Lock + Scroll Up/Down
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MouseActionPill(
                            label = if (isDragLocked) "Drag ON" else "Drag",
                            highlighted = isDragLocked,
                            onClick = onToggleDragLock,
                            testTag = "mouse_drag_lock_button",
                        )
                        FilledTonalIconButton(
                            onClick = onScrollUp,
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("mouse_scroll_up_button"),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color(0xFF1D2D44),
                                contentColor = Color.White,
                            ),
                        ) {
                            Icon(Icons.Filled.ArrowUpward, contentDescription = "Mouse scroll up", modifier = Modifier.size(18.dp))
                        }
                        FilledTonalIconButton(
                            onClick = onScrollDown,
                            modifier = Modifier
                                .size(38.dp)
                                .testTag("mouse_scroll_down_button"),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = Color(0xFF1D2D44),
                                contentColor = Color.White,
                            ),
                        ) {
                            Icon(Icons.Filled.ArrowDownward, contentDescription = "Mouse scroll down", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Always-available Floating Mouse Control Button
        Surface(
            onClick = onToggleExpanded,
            shape = CircleShape,
            color = if (expanded) MaterialTheme.colorScheme.primary else Color(0xE8142133),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
            shadowElevation = 6.dp,
            modifier = Modifier
                .size(48.dp)
                .testTag("floating_mouse_button"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = if (isDragLocked) Icons.Filled.OpenWith else Icons.Filled.Mouse,
                    contentDescription = "Toggle virtual mouse controls",
                    tint = if (expanded) Color(0xFF002438) else Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun MouseActionPill(
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) MaterialTheme.colorScheme.primary else Color(0xFF1D2D44),
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) MaterialTheme.colorScheme.primary else Color(0xFF354F73),
        ),
        modifier = Modifier
            .height(38.dp)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = label,
                color = if (highlighted) Color(0xFF002438) else Color.White,
                fontSize = 11.sp,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
