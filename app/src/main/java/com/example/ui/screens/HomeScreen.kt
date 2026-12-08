package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.AiStatus
import com.example.domain.model.LipSyncState
import com.example.ui.components.LiveAyraCharacter
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.PowerGold
import com.example.ui.theme.StatusErrorRed
import com.example.ui.theme.StatusListeningCyan
import com.example.ui.theme.StatusOfflineSlate
import com.example.ui.theme.StatusReadyGreen
import com.example.ui.theme.StatusSpeakingBlue
import com.example.ui.theme.StatusThinkingPurple
import com.example.ui.theme.SurfaceCardDark
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VibrantMagenta

@Composable
fun HomeScreen(
    aiStatus: AiStatus,
    powerEnabled: Boolean,
    lipSyncState: LipSyncState,
    micRms: Float,
    partialTranscript: String,
    liveCaption: String,
    statusBanner: String?,
    onTogglePower: () -> Unit,
    onMicClick: () -> Unit,
    onDismissBanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColor = when (aiStatus) {
        AiStatus.READY -> StatusReadyGreen
        AiStatus.CONNECTING -> NeonCyan
        AiStatus.LISTENING -> StatusListeningCyan
        AiStatus.THINKING, AiStatus.PROCESSING -> StatusThinkingPurple
        AiStatus.SPEAKING -> StatusSpeakingBlue
        AiStatus.OFFLINE -> StatusOfflineSlate
        AiStatus.ERROR -> StatusErrorRed
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(DeepNavyBg, MidnightNavy, DeepNavyBg)
                )
            )
    ) {
        val compactHeight = maxHeight < 680.dp
        val avatarSize = if (compactHeight) 220.dp else minOf(maxWidth * 0.72f, 290.dp)

        // Ambient neon light horizon behind center character & mic (matches reference image)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NeonPurple.copy(alpha = if (powerEnabled) 0.16f else 0.04f),
                        ElectricBlue.copy(alpha = if (powerEnabled) 0.11f else 0.02f),
                        Color.Transparent
                    ),
                    center = Offset(cx, size.height * 0.36f),
                    radius = size.width * 0.65f
                ),
                radius = size.width * 0.65f,
                center = Offset(cx, size.height * 0.36f)
            )
            // Subtle horizontal neon glow horizon beneath character
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NeonCyan.copy(alpha = if (powerEnabled) 0.22f else 0.05f),
                        Color.Transparent
                    ),
                    center = Offset(cx, size.height * 0.56f),
                    radius = size.width * 0.52f
                ),
                topLeft = Offset(cx - size.width * 0.48f, size.height * 0.53f),
                size = Size(size.width * 0.96f, 36.dp.toPx())
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // TOP BAR: Logo + "AYRA AI" on left, Dynamic Status Pill + Power Button on right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ayra_logo),
                        contentDescription = "AYRA AI Logo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = 1.2.dp,
                                brush = Brush.linearGradient(listOf(NeonPurple, NeonCyan)),
                                shape = RoundedCornerShape(12.dp)
                            )
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = TextPrimary)) { append("AYRA ") }
                            withStyle(SpanStyle(color = NeonPurple)) { append("AI") }
                        },
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Dynamic AI Status Indicator Pill
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = SurfaceCardDark.copy(alpha = 0.85f),
                        border = BorderStroke(1.2.dp, statusColor.copy(alpha = 0.8f)),
                        modifier = Modifier.testTag("ai_status_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Text(
                                text = aiStatus.labelBn,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = statusColor,
                                maxLines = 1
                            )
                        }
                    }

                    // Power Button (top-right yellow/gold icon matching reference)
                    IconButton(
                        onClick = onTogglePower,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (powerEnabled) PowerGold.copy(alpha = 0.10f)
                                else StatusOfflineSlate.copy(alpha = 0.14f)
                            )
                            .testTag("power_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = if (powerEnabled) "Power Off" else "Power On",
                            tint = if (powerEnabled) PowerGold else StatusOfflineSlate,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.35f))

            // CENTER: Live Animated Female AI Character with Lip Sync
            LiveAyraCharacter(
                aiStatus = aiStatus,
                lipSyncState = lipSyncState,
                micRms = micRms,
                avatarSize = avatarSize
            )

            // Subtle transient caption only during active speech / transcript / error
            val captionToShow = when {
                !statusBanner.isNullOrBlank() -> statusBanner
                aiStatus == AiStatus.LISTENING && partialTranscript.isNotBlank() -> partialTranscript
                aiStatus == AiStatus.SPEAKING && liveCaption.isNotBlank() -> liveCaption
                else -> ""
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compactHeight) 44.dp else 54.dp),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = captionToShow.isNotBlank(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = SurfaceCardDark.copy(alpha = 0.78f),
                        border = BorderStroke(
                            1.dp,
                            if (!statusBanner.isNullOrBlank()) statusColor.copy(alpha = 0.55f)
                            else NeonCyan.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .widthIn(max = 360.dp)
                            .clickable(enabled = !statusBanner.isNullOrBlank()) { onDismissBanner() }
                    ) {
                        Text(
                            text = captionToShow,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (!statusBanner.isNullOrBlank()) statusColor else TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.15f))

            // LOWER-CENTER: Large Animated Microphone Button with Concentric Soundwave Arcs
            AnimatedMicOrbButton(
                aiStatus = aiStatus,
                powerEnabled = powerEnabled,
                micRms = micRms,
                speakingAmplitude = lipSyncState.amplitude,
                onClick = onMicClick
            )

            Spacer(modifier = Modifier.weight(0.35f))
        }
    }
}

@Composable
private fun AnimatedMicOrbButton(
    aiStatus: AiStatus,
    powerEnabled: Boolean,
    micRms: Float,
    speakingAmplitude: Float,
    onClick: () -> Unit
) {
    val isListening = aiStatus == AiStatus.LISTENING
    val isSpeaking = aiStatus == AiStatus.SPEAKING
    val infiniteTransition = rememberInfiniteTransition(label = "mic_wave")

    val wavePulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "wave_pulse"
    )

    val dynamicLevel by animateFloatAsState(
        targetValue = when {
            !powerEnabled -> 0f
            isListening -> (0.35f + micRms * 0.65f)
            isSpeaking -> (0.30f + speakingAmplitude * 0.70f)
            else -> 0.18f + 0.12f * wavePulse
        },
        animationSpec = tween(70),
        label = "mic_level"
    )

    Box(
        modifier = Modifier
            .width(230.dp)
            .height(126.dp),
        contentAlignment = Alignment.Center
    ) {
        // Concentric cyan soundwave arcs on left & right + reflection base ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height * 0.44f
            val baseR = 46.dp.toPx()

            // Reflection ripple disc below mic button
            drawOval(
                color = NeonCyan.copy(alpha = if (powerEnabled) 0.25f + 0.2f * dynamicLevel else 0.06f),
                topLeft = Offset(cx - 72.dp.toPx(), size.height * 0.80f),
                size = Size(144.dp.toPx(), 18.dp.toPx()),
                style = Stroke(width = 1.6.dp.toPx())
            )

            if (powerEnabled) {
                for (i in 1..3) {
                    val r = baseR + i * (11.dp.toPx() + 5.dp.toPx() * dynamicLevel)
                    val alpha = ((0.75f - i * 0.18f) * (0.45f + 0.55f * dynamicLevel)).coerceIn(0f, 1f)
                    // Right wave arc
                    drawArc(
                        color = NeonCyan.copy(alpha = alpha),
                        startAngle = -38f,
                        sweepAngle = 76f,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    // Left wave arc
                    drawArc(
                        color = NeonCyan.copy(alpha = alpha),
                        startAngle = 142f,
                        sweepAngle = 76f,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }

        // Main Glowing Circular Mic Button
        val buttonSize = 86.dp + (if (isListening) (6.dp * dynamicLevel) else 0.dp)
        Surface(
            modifier = Modifier
                .padding(bottom = 12.dp)
                .size(buttonSize)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .testTag("home_mic_button"),
            shape = CircleShape,
            color = Color.Transparent,
            shadowElevation = if (powerEnabled) 14.dp else 2.dp,
            border = BorderStroke(
                width = 2.8.dp,
                brush = if (powerEnabled) {
                    Brush.linearGradient(listOf(VibrantMagenta, NeonPurple, NeonCyan))
                } else {
                    Brush.linearGradient(listOf(StatusOfflineSlate, StatusOfflineSlate))
                }
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        if (powerEnabled) {
                            Brush.radialGradient(
                                colors = listOf(
                                    if (isListening) NeonCyan.copy(alpha = 0.85f) else NeonPurple.copy(alpha = 0.85f),
                                    ElectricBlue.copy(alpha = 0.90f),
                                    Color(0xFF1A155A)
                                )
                            )
                        } else {
                            Brush.radialGradient(listOf(Color(0xFF1A2138), Color(0xFF0E1324)))
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = if (isListening) "শোনা বন্ধ করুন" else "কথা বলুন",
                    tint = if (powerEnabled) Color.White else StatusOfflineSlate,
                    modifier = Modifier.size(38.dp)
                )
            }
        }
    }
}
