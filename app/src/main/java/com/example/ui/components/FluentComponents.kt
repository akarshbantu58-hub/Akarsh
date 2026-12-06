package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.VmStatus
import com.example.ui.theme.FluentAzureDeep
import com.example.ui.theme.FluentAzurePrimary
import com.example.ui.theme.FluentVioletTertiary
import com.example.ui.theme.GlassDarkBorderBottom
import com.example.ui.theme.GlassDarkBorderTop
import com.example.ui.theme.GlassDarkFillBottom
import com.example.ui.theme.GlassDarkFillMid
import com.example.ui.theme.GlassDarkFillTop
import com.example.ui.theme.GlassLightBorderBottom
import com.example.ui.theme.GlassLightBorderTop
import com.example.ui.theme.GlassLightFillBottom
import com.example.ui.theme.GlassLightFillMid
import com.example.ui.theme.GlassLightFillTop
import com.example.ui.theme.InstagramBlue
import com.example.ui.theme.InstagramOrange
import com.example.ui.theme.InstagramPink
import com.example.ui.theme.InstagramPurple
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalIsDarkLiquidTheme
import com.example.ui.theme.StatusErrorColor
import com.example.ui.theme.StatusPausedColor
import com.example.ui.theme.StatusRunningColor
import com.example.ui.theme.StatusStartingColor
import com.example.ui.theme.StatusStoppedColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Ambient luminous Liquid Glass backdrop with softly drifting refracted light orbs.
 */
@Composable
fun LiquidGlassBackdrop(
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkLiquidTheme.current
    val infiniteTransition = rememberInfiniteTransition(label = "liquid_backdrop")
    val drift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orb_drift",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val bgGradient = if (isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF070C18),
                    Color(0xFF0A1121),
                    Color(0xFF050810),
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFEAF2FC),
                    Color(0xFFF3F7FD),
                    Color(0xFFE5EEF9),
                ),
            )
        }
        drawRect(brush = bgGradient)

        // Luminous top-left cyan glass refraction orb
        val orb1Radius = (size.minDimension * 0.72f).coerceAtLeast(1f)
        val orb1Center = Offset(
            x = size.width * (0.18f + 0.08f * drift),
            y = size.height * (0.14f + 0.04f * drift),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (isDark) {
                    listOf(Color(0x424CC2FF), Color(0x140A84FF), Color.Transparent)
                } else {
                    listOf(Color(0x405AC8FA), Color(0x18007AFF), Color.Transparent)
                },
                center = orb1Center,
                radius = orb1Radius,
            ),
            radius = orb1Radius,
            center = orb1Center,
        )

        // Luminous mid-right crystalline violet/indigo orb
        val orb2Radius = (size.minDimension * 0.68f).coerceAtLeast(1f)
        val orb2Center = Offset(
            x = size.width * (0.86f - 0.06f * drift),
            y = size.height * (0.42f - 0.05f * drift),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (isDark) {
                    listOf(Color(0x369E8CFF), Color(0x12515BD4), Color.Transparent)
                } else {
                    listOf(Color(0x308E8BFF), Color(0x12A5C8FF), Color.Transparent)
                },
                center = orb2Center,
                radius = orb2Radius,
            ),
            radius = orb2Radius,
            center = orb2Center,
        )

        // Subtle bottom-left teal shimmer orb
        val orb3Radius = (size.minDimension * 0.62f).coerceAtLeast(1f)
        val orb3Center = Offset(
            x = size.width * (0.28f + 0.05f * (1f - drift)),
            y = size.height * (0.86f - 0.04f * drift),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (isDark) {
                    listOf(Color(0x2B30D158), Color(0x104CC2FF), Color.Transparent)
                } else {
                    listOf(Color(0x2864D2FF), Color(0x105AC8FA), Color.Transparent)
                },
                center = orb3Center,
                radius = orb3Radius,
            ),
            radius = orb3Radius,
            center = orb3Center,
        )
    }
}

/**
 * Apple-inspired Liquid Glass surface card with translucent layered fill,
 * top specular refraction sheen, and luminous gradient hairline border.
 */
@Composable
fun FluentMicaCard(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.Unspecified,
    borderColor: Color = Color.Unspecified,
    contentPadding: Dp = 16.dp,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val isDark = LocalIsDarkLiquidTheme.current
    val glassFillBrush = if (containerColor != Color.Unspecified) {
        Brush.verticalGradient(
            colors = listOf(
                containerColor.copy(alpha = (containerColor.alpha * 0.92f).coerceIn(0.45f, 0.96f)),
                containerColor.copy(alpha = (containerColor.alpha * 0.78f).coerceIn(0.35f, 0.90f)),
            ),
        )
    } else if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xCC162033),
                Color(0xB3101828),
                Color(0xBF0E1626),
            ),
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                GlassLightFillTop,
                GlassLightFillMid,
                GlassLightFillBottom,
            ),
        )
    }

    val specularSheen = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(GlassDarkFillTop, GlassDarkFillMid, GlassDarkFillBottom),
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(Color(0x70FFFFFF), Color(0x18FFFFFF), Color.Transparent),
        )
    }

    val rimBrush = if (borderColor != Color.Unspecified) {
        Brush.linearGradient(
            colors = listOf(
                borderColor.copy(alpha = 0.75f),
                borderColor.copy(alpha = 0.28f),
                borderColor.copy(alpha = 0.45f),
            ),
        )
    } else if (isDark) {
        Brush.linearGradient(
            colors = listOf(GlassDarkBorderTop, GlassDarkBorderBottom, Color(0x3664D2FF)),
        )
    } else {
        Brush.linearGradient(
            colors = listOf(GlassLightBorderTop, GlassLightBorderBottom, Color(0x99FFFFFF)),
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(glassFillBrush)
            .background(specularSheen)
            .border(width = 1.dp, brush = rimBrush, shape = shape),
    ) {
        // Subtle Apple Liquid Glass top specular edge highlight
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = if (isDark) 0.32f else 0.85f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

/**
 * Clean Apple-like Liquid Glass Progress Bar with spring-animated fill,
 * specular glass sheen, optional percentage pill, and indeterminate shimmer mode.
 */
@Composable
fun LiquidGlassProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    label: String? = null,
    valueText: String? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    secondaryAccent: Color = FluentVioletTertiary,
    height: Dp = 10.dp,
    indeterminate: Boolean = false,
    showPercentage: Boolean = false,
) {
    val isDark = LocalIsDarkLiquidTheme.current
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "liquid_progress",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "liquid_progress_shimmer")
    val shimmerOffset by infiniteTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_offset",
    )

    val trackBg = if (isDark) Color(0x28FFFFFF) else Color(0x240A1E3D)
    val trackBorder = if (isDark) Color(0x36FFFFFF) else Color(0x55FFFFFF)

    Column(modifier = modifier.fillMaxWidth()) {
        if (label != null || valueText != null || showPercentage) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (label != null) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                val rightText = valueText ?: if (showPercentage && !indeterminate) {
                    "${(clamped * 100).roundToInt()}%"
                } else {
                    ""
                }
                if (rightText.isNotEmpty()) {
                    Text(
                        text = rightText,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMonoFamily,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(modifier = Modifier.height(7.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(CircleShape)
                .background(trackBg)
                .border(0.75.dp, trackBorder, CircleShape),
        ) {
            if (indeterminate) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (size.width <= 1f || size.height <= 1f) return@Canvas
                    val segWidth = (size.width * 0.42f).coerceAtLeast(1f)
                    val startX = (size.width + segWidth) * shimmerOffset - segWidth
                    val clampedStart = startX.coerceIn(0f, size.width)
                    val clampedEnd = (startX + segWidth).coerceIn(0f, size.width)
                    val drawWidth = clampedEnd - clampedStart
                    if (drawWidth > 1f) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.15f),
                                    accentColor,
                                    secondaryAccent,
                                    accentColor.copy(alpha = 0.15f),
                                ),
                                startX = startX,
                                endX = startX + segWidth,
                            ),
                            topLeft = Offset(clampedStart, 0f),
                            size = Size(width = drawWidth, height = size.height),
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                        )
                    }
                }
            } else {
                val fillFraction = animatedProgress.coerceIn(0f, 1f)
                if (fillFraction > 0.005f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fillFraction)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        accentColor,
                                        accentColor.copy(alpha = 0.88f),
                                        secondaryAccent.copy(alpha = 0.92f),
                                    ),
                                ),
                            )
                            .drawBehind {
                                if (size.width <= 4f || size.height <= 2f) return@drawBehind
                                // Top specular glass highlight along the progress pill
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.36f),
                                    topLeft = Offset(2f, 1f),
                                    size = Size((size.width - 4f).coerceAtLeast(0f), size.height * 0.38f),
                                    cornerRadius = CornerRadius(size.height / 2f, size.height / 2f),
                                )
                            },
                    )
                }
            }
        }
    }
}

@Composable
fun HardwareMetricBar(
    label: String,
    valueText: String,
    progress: Float,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    LiquidGlassProgressBar(
        progress = progress,
        label = label,
        valueText = valueText,
        accentColor = accentColor,
        secondaryAccent = if (accentColor == MaterialTheme.colorScheme.primary) FluentAzureDeep else FluentAzurePrimary,
        height = 9.dp,
        modifier = modifier,
    )
}

/**
 * Custom crisp vector-drawn Instagram logo icon using the iconic rounded-square gradient.
 */
@Composable
fun InstagramLogoIcon(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        if (this.size.width <= 1f || this.size.height <= 1f) return@Canvas
        val w = this.size.width
        val h = this.size.height
        val corner = w * 0.27f
        val gradient = Brush.linearGradient(
            colors = listOf(
                InstagramOrange,
                InstagramPink,
                InstagramPurple,
                InstagramBlue,
            ),
            start = Offset(0f, h),
            end = Offset(w, 0f),
        )
        // Gradient rounded square background
        drawRoundRect(
            brush = gradient,
            cornerRadius = CornerRadius(corner, corner),
            size = this.size,
        )
        // Outer white camera outline
        val strokeW = (w * 0.085f).coerceAtLeast(1.4f)
        val inset = w * 0.19f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(inset, inset),
            size = Size(w - inset * 2f, h - inset * 2f),
            cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
            style = Stroke(width = strokeW),
        )
        // Inner lens circle
        drawCircle(
            color = Color.White,
            radius = w * 0.155f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(width = strokeW),
        )
        // Top-right flash dot
        drawCircle(
            color = Color.White,
            radius = w * 0.048f,
            center = Offset(w * 0.69f, h * 0.31f),
        )
    }
}

/**
 * Corner Liquid Glass Creator Attribution Pill showing "Created by Akarsh"
 * paired with the Instagram logo and handle `_jax_____07`.
 */
@Composable
fun CreatorInstagramBadge(
    modifier: Modifier = Modifier,
    showCreatedByPrefix: Boolean = true,
    compact: Boolean = false,
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkLiquidTheme.current
    val shape = CircleShape

    val pillBg = if (isDark) {
        Brush.horizontalGradient(
            colors = listOf(Color(0xBA141E30), Color(0xCC19253B)),
        )
    } else {
        Brush.horizontalGradient(
            colors = listOf(Color(0xE0FFFFFF), Color(0xCCF2F7FF)),
        )
    }
    val borderBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isDark) 0.36f else 0.92f),
            InstagramPink.copy(alpha = 0.48f),
            FluentAzurePrimary.copy(alpha = 0.42f),
        ),
    )

    Row(
        modifier = modifier
            .clip(shape)
            .background(pillBg)
            .border(1.dp, borderBrush, shape)
            .clickable {
                runCatching {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.instagram.com/_jax_____07/"),
                    )
                    context.startActivity(intent)
                }
            }
            .padding(
                horizontal = if (compact) 11.dp else 14.dp,
                vertical = if (compact) 7.dp else 9.dp,
            )
            .testTag("creator_instagram_badge"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InstagramLogoIcon(size = if (compact) 18.dp else 21.dp)
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            if (showCreatedByPrefix) {
                Text(
                    text = "Created by Akarsh",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "_jax_____07",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Medium,
                ),
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
fun WinDroidLogoBadge(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.55f),
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                ),
            ),
        ),
        color = Color(0xFF0C192C),
        shadowElevation = 4.dp,
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_windroid_logo_1796530492931),
            contentDescription = stringResource(R.string.cd_windroid_logo),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
fun VmStatusPill(
    status: VmStatus,
    modifier: Modifier = Modifier,
) {
    val targetColor = statusColor(status)
    val animatedColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = spring(),
        label = "vm_status_color",
    )

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = animatedColor.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, animatedColor.copy(alpha = 0.48f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(animatedColor),
            )
            Text(
                text = status.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = animatedColor,
            )
        }
    }
}

fun statusColor(status: VmStatus): Color = when (status) {
    VmStatus.RUNNING -> StatusRunningColor
    VmStatus.STARTING -> StatusStartingColor
    VmStatus.PAUSED -> StatusPausedColor
    VmStatus.ERROR -> StatusErrorColor
    VmStatus.STOPPED -> StatusStoppedColor
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

fun formatTimestamp(millis: Long): String {
    val sdf = SimpleDateFormat("MMM dd, HH:mm:ss", Locale.US)
    return sdf.format(Date(millis))
}

fun formatUptime(seconds: Long): String {
    val hrs = seconds / 3600
    val mins = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hrs > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
