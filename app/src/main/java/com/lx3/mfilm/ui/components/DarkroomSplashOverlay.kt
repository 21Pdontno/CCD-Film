package com.lx3.mfilm.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lx3.mfilm.ui.theme.DarkroomColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Refined 1.15s Darkroom Optical Aperture Splash Animation.
 * Mechanical 6-blade iris smoothly opens with warm amber safelight bloom,
 * revealing the crimson shutter dot and serif CCD-Film wordmark.
 */
@Composable
fun DarkroomSplashOverlay(
    onFinished: () -> Unit
) {
    val irisOpen = remember { Animatable(0f) }
    val wordmarkAlpha = remember { Animatable(0f) }
    val wordmarkLift = remember { Animatable(18f) }
    val overallAlpha = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        launch {
            irisOpen.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 680, easing = FastOutSlowInEasing)
            )
        }
        delay(220)
        launch {
            wordmarkAlpha.animateTo(1f, animationSpec = tween(460, easing = FastOutSlowInEasing))
        }
        launch {
            wordmarkLift.animateTo(0f, animationSpec = tween(520, easing = FastOutSlowInEasing))
        }
        delay(720)
        overallAlpha.animateTo(0f, animationSpec = tween(300, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .alpha(overallAlpha.value)
            .background(DarkroomColors.BgGround),
        contentAlignment = Alignment.Center
    ) {
        // Warm darkroom safelight radial glow
        Box(
            modifier = Modifier
                .size(260.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            DarkroomColors.AmberAccent.copy(alpha = 0.14f * irisOpen.value),
                            DarkroomColors.RedDot.copy(alpha = 0.05f * irisOpen.value),
                            Color.Transparent
                        )
                    )
                )
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Precision 6-blade mechanical aperture iris
            Box(
                modifier = Modifier.size(92.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val outerR = size.minDimension * 0.44f
                    val t = irisOpen.value

                    // Outer brushed brass lens barrel ring
                    drawCircle(
                        color = DarkroomColors.BorderHairline,
                        radius = outerR,
                        center = Offset(cx, cy),
                        style = Stroke(width = 2.2f)
                    )
                    drawCircle(
                        color = DarkroomColors.AmberAccent.copy(alpha = 0.45f * t),
                        radius = outerR * 0.86f,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.2f)
                    )

                    // 6 rotating optical aperture blades opening smoothly
                    val bladeRotation = t * 42f
                    val innerHoleR = outerR * (0.14f + 0.42f * t)
                    rotate(degrees = bladeRotation, pivot = Offset(cx, cy)) {
                        for (i in 0 until 6) {
                            val angleRad = Math.toRadians(i * 60.0)
                            val nextRad = Math.toRadians((i * 60.0) + 52.0)
                            val p1 = Offset(
                                cx + (cos(angleRad) * innerHoleR).toFloat(),
                                cy + (sin(angleRad) * innerHoleR).toFloat()
                            )
                            val p2 = Offset(
                                cx + (cos(nextRad) * outerR * 0.82f).toFloat(),
                                cy + (sin(nextRad) * outerR * 0.82f).toFloat()
                            )
                            drawLine(
                                color = DarkroomColors.TextPrimary.copy(alpha = 0.25f + 0.45f * t),
                                start = p1,
                                end = p2,
                                strokeWidth = 2.0f
                            )
                        }
                    }
                }

                // Signature crimson dot breathing at optical center
                Box(
                    modifier = Modifier
                        .size((10f + 4f * irisOpen.value).dp)
                        .clip(CircleShape)
                        .background(DarkroomColors.RedDot)
                )
            }

            Spacer(Modifier.height(22.dp))

            // Editorial Serif Wordmark
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .graphicsLayer(
                        alpha = wordmarkAlpha.value,
                        translationY = wordmarkLift.value
                    )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "CCD-Film",
                        color = DarkroomColors.TextPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Serif,
                        letterSpacing = (1.0f + 1.4f * wordmarkAlpha.value).sp
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "ANALOG  DARKROOM",
                    color = DarkroomColors.TextMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 3.2.sp
                )
            }
        }
    }
}
