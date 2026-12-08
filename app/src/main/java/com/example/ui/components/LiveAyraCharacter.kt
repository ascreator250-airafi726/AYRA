package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AiStatus
import com.example.domain.model.LipSyncState
import com.example.domain.model.Viseme
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusOfflineSlate
import com.example.ui.theme.VibrantMagenta
import kotlin.math.sin

/**
 * Animated Female AI Character preserving the exact reference image appearance
 * while driving real-time audio-amplitude + viseme lip sync, natural blinking,
 * subtle breathing, and state-reactive neon orbital halos.
 */
@Composable
fun LiveAyraCharacter(
    aiStatus: AiStatus,
    lipSyncState: LipSyncState,
    micRms: Float,
    modifier: Modifier = Modifier,
    avatarSize: Dp = 270.dp,
    compactMode: Boolean = false
) {
    val infiniteTransition = rememberInfiniteTransition(label = "ayra_character_anim")

    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "breath"
    )

    val orbitAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (aiStatus) {
                    AiStatus.THINKING, AiStatus.PROCESSING -> 2600
                    AiStatus.LISTENING, AiStatus.SPEAKING -> 4200
                    else -> 8000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit"
    )

    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val activeEnergy by animateFloatAsState(
        targetValue = when (aiStatus) {
            AiStatus.SPEAKING -> lipSyncState.amplitude.coerceIn(0.15f, 1f)
            AiStatus.LISTENING -> micRms.coerceIn(0.12f, 1f)
            AiStatus.THINKING, AiStatus.PROCESSING, AiStatus.CONNECTING -> 0.55f
            AiStatus.READY -> 0.22f
            AiStatus.OFFLINE -> 0.02f
            AiStatus.ERROR -> 0.35f
        },
        animationSpec = tween(75),
        label = "energy"
    )

    val smoothOpenness by animateFloatAsState(
        targetValue = if (lipSyncState.isSpeaking) lipSyncState.openness else 0f,
        animationSpec = tween(48),
        label = "mouth_open"
    )

    val smoothWidth by animateFloatAsState(
        targetValue = lipSyncState.widthScale,
        animationSpec = tween(55),
        label = "mouth_width"
    )

    val isOffline = aiStatus == AiStatus.OFFLINE
    val breathScale = if (isOffline) 1f else 1f + 0.012f * sin(breathPhase)
    val headTilt = if (aiStatus == AiStatus.LISTENING) {
        1.2f * sin(breathPhase)
    } else if (aiStatus == AiStatus.SPEAKING) {
        0.9f * sin(breathPhase * 1.8f) * (0.4f + activeEnergy)
    } else {
        0f
    }

    Box(
        modifier = modifier.size(avatarSize),
        contentAlignment = Alignment.Center
    ) {
        // Outer audio-reactive neon aura + orbital ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val baseRadius = size.minDimension * 0.44f

            val ringAlpha = if (isOffline) 0.25f else (0.55f + 0.4f * activeEnergy).coerceIn(0f, 1f)
            val leftGlow = when (aiStatus) {
                AiStatus.ERROR -> StatusErrorRed
                AiStatus.OFFLINE -> StatusOfflineSlate
                else -> VibrantMagenta
            }
            val rightGlow = when (aiStatus) {
                AiStatus.ERROR -> StatusErrorRed
                AiStatus.OFFLINE -> StatusOfflineSlate
                else -> NeonCyan
            }

            // Soft radial ambient glow
            if (!isOffline) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            NeonPurple.copy(alpha = 0.22f + 0.25f * activeEnergy),
                            ElectricBlue.copy(alpha = 0.14f + 0.18f * activeEnergy),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = baseRadius * (1.28f + 0.16f * activeEnergy)
                    ),
                    radius = baseRadius * 1.32f,
                    center = Offset(cx, cy)
                )
            }

            // Main circular neon ring (matching the reference photo's purple->cyan halo)
            val mainRingRadius = baseRadius * (if (isOffline) 1f else (0.98f + 0.05f * activeEnergy) * pulseScale)
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        rightGlow.copy(alpha = ringAlpha),
                        ElectricBlue.copy(alpha = ringAlpha),
                        leftGlow.copy(alpha = ringAlpha),
                        NeonPurple.copy(alpha = ringAlpha),
                        rightGlow.copy(alpha = ringAlpha)
                    ),
                    center = Offset(cx, cy)
                ),
                radius = mainRingRadius,
                center = Offset(cx, cy),
                style = Stroke(width = size.minDimension * if (compactMode) 0.045f else 0.024f)
            )

            // Secondary thinking / listening orbital arc
            if (!isOffline && !compactMode) {
                rotate(degrees = orbitAngle, pivot = Offset(cx, cy)) {
                    drawArc(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, NeonCyan.copy(alpha = 0.85f), VibrantMagenta.copy(alpha = 0.85f))
                        ),
                        startAngle = 15f,
                        sweepAngle = 135f,
                        useCenter = false,
                        topLeft = Offset(cx - mainRingRadius * 1.07f, cy - mainRingRadius * 1.07f),
                        size = Size(mainRingRadius * 2.14f, mainRingRadius * 2.14f),
                        style = Stroke(width = size.minDimension * 0.012f, cap = StrokeCap.Round)
                    )
                }
            }
        }

        // Character artwork with live breathing + blinking + viseme lip sync overlay
        val imageSize = avatarSize * 0.86f
        Box(
            modifier = Modifier
                .size(imageSize)
                .graphicsLayer {
                    scaleX = breathScale
                    scaleY = breathScale
                    rotationZ = headTilt
                }
                .clip(CircleShape)
                .alpha(if (isOffline) 0.55f else 1f),
            contentAlignment = Alignment.Center
        ) {
            val offlineFilter = if (isOffline) {
                ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.25f) })
            } else null

            Image(
                painter = painterResource(id = R.drawable.ayra_avatar),
                contentDescription = "AYRA AI Female Character",
                contentScale = ContentScale.Crop,
                colorFilter = offlineFilter,
                modifier = Modifier.fillMaxSize()
            )

            // Facial animation overlay (Blinking + Real-Time Viseme Lip Sync)
            // Normalized coordinates derived directly from the cropped 768x768 character bust
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // 1. Natural Eyelid Blink Overlay
                if (lipSyncState.isBlinking && !isOffline) {
                    val leftEyeCenter = Offset(w * 0.4701f, h * 0.3177f)
                    val rightEyeCenter = Offset(w * 0.6003f, h * 0.3099f)
                    val eyeW = w * 0.056f
                    val eyeH = h * 0.024f

                    listOf(leftEyeCenter, rightEyeCenter).forEach { eye ->
                        drawOval(
                            color = Color(0xFFEBC0BA),
                            topLeft = Offset(eye.x - eyeW / 2f, eye.y - eyeH / 2f),
                            size = Size(eyeW, eyeH)
                        )
                        drawLine(
                            color = Color(0xFF28121B),
                            start = Offset(eye.x - eyeW * 0.48f, eye.y + eyeH * 0.1f),
                            end = Offset(eye.x + eyeW * 0.48f, eye.y + eyeH * 0.1f),
                            strokeWidth = (w * 0.006f).coerceAtLeast(1.5f),
                            cap = StrokeCap.Round
                        )
                    }
                }

                // 2. Real-Time Audio + Viseme Lip Sync Overlay
                if (!isOffline && smoothOpenness > 0.03f) {
                    val mouthCx = w * 0.5326f
                    val mouthCy = h * 0.4518f
                    val baseMouthW = w * 0.0755f * smoothWidth
                    val maxMouthH = h * 0.044f * smoothOpenness

                    // Soft skin-tone blend under mouth opening to mask closed lip crease cleanly
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFF0C2BA).copy(alpha = 0.92f),
                                Color(0xFFF0C2BA).copy(alpha = 0.0f)
                            ),
                            center = Offset(mouthCx, mouthCy + maxMouthH * 0.15f),
                            radius = baseMouthW * 0.85f
                        ),
                        topLeft = Offset(mouthCx - baseMouthW * 0.8f, mouthCy - baseMouthW * 0.48f),
                        size = Size(baseMouthW * 1.6f, baseMouthW * 0.96f)
                    )

                    val openHeight = maxMouthH.coerceAtLeast(h * 0.008f)
                    val cornerOffset = when (lipSyncState.viseme) {
                        Viseme.SMILE -> -openHeight * 0.25f
                        Viseme.ROUND -> openHeight * 0.1f
                        else -> 0f
                    }

                    // Inner mouth cavity
                    val cavityPath = Path().apply {
                        moveTo(mouthCx - baseMouthW * 0.44f, mouthCy + cornerOffset)
                        quadraticTo(
                            mouthCx, mouthCy - openHeight * 0.45f,
                            mouthCx + baseMouthW * 0.44f, mouthCy + cornerOffset
                        )
                        quadraticTo(
                            mouthCx, mouthCy + openHeight * 0.95f,
                            mouthCx - baseMouthW * 0.44f, mouthCy + cornerOffset
                        )
                        close()
                    }
                    drawPath(cavityPath, color = Color(0xFF2D0A17))

                    // Subtle upper teeth highlight on wide/smile/slight visemes
                    if (smoothOpenness > 0.28f && lipSyncState.viseme != Viseme.ROUND) {
                        drawOval(
                            color = Color(0xFFFDF2F2).copy(alpha = 0.82f),
                            topLeft = Offset(mouthCx - baseMouthW * 0.26f, mouthCy - openHeight * 0.25f),
                            size = Size(baseMouthW * 0.52f, openHeight * 0.28f)
                        )
                    }

                    // Soft tongue hint when mouth opens wider
                    if (smoothOpenness > 0.42f) {
                        drawOval(
                            color = Color(0xFFB84A5E).copy(alpha = 0.85f),
                            topLeft = Offset(mouthCx - baseMouthW * 0.22f, mouthCy + openHeight * 0.22f),
                            size = Size(baseMouthW * 0.44f, openHeight * 0.36f)
                        )
                    }

                    // Upper lip bow
                    val upperLipPath = Path().apply {
                        moveTo(mouthCx - baseMouthW * 0.50f, mouthCy + cornerOffset)
                        quadraticTo(
                            mouthCx - baseMouthW * 0.18f, mouthCy - openHeight * 0.58f - h * 0.009f,
                            mouthCx, mouthCy - openHeight * 0.42f - h * 0.006f
                        )
                        quadraticTo(
                            mouthCx + baseMouthW * 0.18f, mouthCy - openHeight * 0.58f - h * 0.009f,
                            mouthCx + baseMouthW * 0.50f, mouthCy + cornerOffset
                        )
                        quadraticTo(
                            mouthCx, mouthCy - openHeight * 0.28f,
                            mouthCx - baseMouthW * 0.50f, mouthCy + cornerOffset
                        )
                        close()
                    }
                    drawPath(upperLipPath, color = Color(0xFFD64566))

                    // Lower lip curve
                    val lowerLipPath = Path().apply {
                        moveTo(mouthCx - baseMouthW * 0.48f, mouthCy + cornerOffset)
                        quadraticTo(
                            mouthCx, mouthCy + openHeight * 0.82f,
                            mouthCx + baseMouthW * 0.48f, mouthCy + cornerOffset
                        )
                        quadraticTo(
                            mouthCx, mouthCy + openHeight * 1.15f + h * 0.012f,
                            mouthCx - baseMouthW * 0.48f, mouthCy + cornerOffset
                        )
                        close()
                    }
                    drawPath(lowerLipPath, color = Color(0xFFE8607C))
                }
            }
        }
    }
}
