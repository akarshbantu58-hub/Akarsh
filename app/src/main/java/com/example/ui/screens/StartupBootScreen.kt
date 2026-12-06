package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.CreatorInstagramBadge
import com.example.ui.components.LiquidGlassBackdrop
import com.example.ui.components.LiquidGlassProgressBar
import com.example.ui.theme.FluentAzureDeep
import com.example.ui.theme.FluentAzurePrimary
import com.example.ui.theme.FluentVioletTertiary
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay

/**
 * Apple-inspired Liquid Glass startup boot animation with live boot progress bar,
 * "Created by Akarsh" credit, and corner Instagram logo + `_jax_____07` badge.
 */
@Composable
fun StartupBootScreen(
    onBootFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val logoScale = remember { Animatable(0.76f) }
    val logoAlpha = remember { Animatable(0f) }
    val progress = remember { Animatable(0f) }
    var stageLabel by remember { mutableStateOf("Starting WinDroid 11...") }
    var showContent by remember { mutableStateOf(false) }
    var canSkip by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "boot_rings")
    val ringRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ring_rotation",
    )
    val haloPulse by infiniteTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "halo_pulse",
    )

    LaunchedEffect(Unit) {
        showContent = true
        logoAlpha.animateTo(1f, animationSpec = tween(420, easing = FastOutSlowInEasing))
        logoScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow,
            ),
        )
    }

    LaunchedEffect(Unit) {
        delay(220L)
        stageLabel = "Loading Liquid Glass UI..."
        progress.animateTo(0.28f, tween(450, easing = FastOutSlowInEasing))
        canSkip = true

        stageLabel = "Inspecting ARM64 Host & QEMU..."
        progress.animateTo(0.64f, tween(520, easing = FastOutSlowInEasing))

        stageLabel = "Connecting Firebase Cloud Sync..."
        progress.animateTo(0.90f, tween(460, easing = FastOutSlowInEasing))

        stageLabel = "Workstation Ready"
        progress.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
        delay(260L)
        onBootFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                if (canSkip) onBootFinished()
            }
            .testTag("startup_boot_screen"),
    ) {
        LiquidGlassBackdrop()

        // Soft luminous wallpaper veil for authentic Liquid Glass depth
        Image(
            painter = painterResource(id = R.drawable.img_fluent_bloom_1796530519943),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = 0.22f,
            modifier = Modifier.fillMaxSize(),
        )

        // Centered Boot Emblem & Progress Bar
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .safeDrawingPadding()
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Luminous Liquid Glass Emblem Orb
            Box(
                modifier = Modifier
                    .size(134.dp)
                    .scale(logoScale.value)
                    .alpha(logoAlpha.value),
                contentAlignment = Alignment.Center,
            ) {
                // Soft pulsing ambient aura
                Canvas(
                    modifier = Modifier
                        .size(134.dp)
                        .scale(haloPulse),
                ) {
                    if (size.minDimension <= 1f) return@Canvas
                    val radius = (size.minDimension / 2f).coerceAtLeast(1f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                FluentAzurePrimary.copy(alpha = 0.36f),
                                FluentVioletTertiary.copy(alpha = 0.16f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = radius,
                        ),
                        radius = radius,
                    )
                }

                // Rotating Liquid Glass specular ring
                Canvas(modifier = Modifier.size(116.dp)) {
                    if (size.minDimension <= 1f) return@Canvas
                    rotate(degrees = ringRotation) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    FluentAzurePrimary.copy(alpha = 0.85f),
                                    Color.White.copy(alpha = 0.95f),
                                    FluentVioletTertiary.copy(alpha = 0.75f),
                                    Color.Transparent,
                                ),
                            ),
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }

                // Frosted Glass Logo Capsule
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0x45FFFFFF), Color(0x18FFFFFF)),
                            ),
                        )
                        .border(
                            width = 1.2.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(Color(0x88FFFFFF), Color(0x285AC8FA)),
                            ),
                            shape = RoundedCornerShape(26.dp),
                        )
                        .padding(6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_windroid_logo_1796530492931),
                        contentDescription = stringResource(R.string.cd_windroid_logo),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(20.dp)),
                    )
                }
            }

            AnimatedVisibility(
                visible = showContent,
                enter = fadeIn(tween(500)) + slideInVertically(tween(500)) { it / 4 },
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.brand_title),
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp,
                        ),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Windows x64 QEMU Workstation",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFBBD0EA),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // Liquid Glass Boot Progress Bar
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LiquidGlassProgressBar(
                    progress = progress.value,
                    label = stageLabel,
                    showPercentage = true,
                    accentColor = FluentAzurePrimary,
                    secondaryAccent = FluentAzureDeep,
                    height = 10.dp,
                    modifier = Modifier.testTag("boot_progress_bar"),
                )

                // Clean frosted "Created by Akarsh" credit capsule
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0x24FFFFFF))
                        .border(0.8.dp, Color(0x40FFFFFF), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                        .testTag("boot_creator_label"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Created by",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFB5C7DF),
                    )
                    Text(
                        text = "Akarsh",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                        ),
                        color = Color.White,
                    )
                }
            }
        }

        // Bottom-End Corner Instagram Logo & Handle (`_jax_____07`)
        CreatorInstagramBadge(
            showCreatedByPrefix = false,
            compact = false,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .safeDrawingPadding()
                .padding(horizontal = 18.dp, vertical = 18.dp),
        )

        // Subtle Bottom-Start Build Signature
        Text(
            text = "ARM64 • QEMU TCG",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = JetBrainsMonoFamily,
            color = Color(0x88B4C6DF),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 26.dp),
        )
    }
}
