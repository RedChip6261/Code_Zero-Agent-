package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.core.AgentState
import com.example.ui.theme.AmberActing
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.CyanSoft
import com.example.ui.theme.GoldConfirm
import com.example.ui.theme.IndigoThinking
import com.example.ui.theme.TealSpeaking
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun AgentOrb(
    state: AgentState,
    amplitude: Float,
    modifier: Modifier = Modifier
) {
    val primaryColor by animateColorAsState(
        targetValue = when (state) {
            AgentState.IDLE -> CyanSoft
            AgentState.CONNECTING -> IndigoThinking
            AgentState.LISTENING -> CyanPrimary
            AgentState.THINKING -> IndigoThinking
            AgentState.SPEAKING -> TealSpeaking
            AgentState.ACTING -> AmberActing
            AgentState.OFFLINE -> Color(0xFF64748B)
            AgentState.AWAITING_CONFIRMATION -> GoldConfirm
            AgentState.ERROR -> CoralAlert
        },
        animationSpec = tween(420),
        label = "orbPrimary"
    )
    val secondaryColor by animateColorAsState(
        targetValue = when (state) {
            AgentState.LISTENING -> TealSpeaking
            AgentState.THINKING -> CyanPrimary
            AgentState.SPEAKING -> CyanSoft
            AgentState.ACTING -> CyanPrimary
            AgentState.ERROR -> AmberActing
            else -> IndigoThinking
        },
        animationSpec = tween(520),
        label = "orbSecondary"
    )

    val smoothAmp by animateFloatAsState(
        targetValue = amplitude.coerceIn(0.05f, 1f),
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 260f),
        label = "orbAmp"
    )

    val infinite = rememberInfiniteTransition(label = "orbPulse")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    AgentState.THINKING, AgentState.ACTING -> 2200
                    AgentState.LISTENING, AgentState.SPEAKING -> 3000
                    else -> 5400
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbPhase"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbBreathe"
    )

    Box(
        modifier = modifier
            .sizeIn(minWidth = 180.dp, minHeight = 180.dp, maxWidth = 280.dp, maxHeight = 280.dp)
            .aspectRatio(1f),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f
            val ampBoost = if (state == AgentState.IDLE) 0.03f else smoothAmp * 0.16f
            val coreR = maxR * (0.44f + ampBoost) * breathe

            // Outer ambient halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.28f),
                        secondaryColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR
                ),
                radius = maxR,
                center = center
            )

            // Subtle concentric orbital wave rings
            val ringCount = if (state == AgentState.LISTENING || state == AgentState.SPEAKING) 3 else 2
            for (i in 1..ringCount) {
                val r = coreR + maxR * (0.11f * i) + sin(phase + i * 1.4f) * (maxR * 0.025f * (1f + smoothAmp))
                drawCircle(
                    color = primaryColor.copy(alpha = (0.34f / i).coerceAtLeast(0.09f)),
                    radius = r.coerceAtMost(maxR * 0.96f),
                    center = center,
                    style = Stroke(width = (2.5f - i * 0.4f).coerceAtLeast(1f))
                )
            }

            // Active harmonic arcs when thinking, acting, listening, or speaking
            val sweepDeg = if (state == AgentState.IDLE) 60f else 110f + smoothAmp * 70f
            val startDeg = Math.toDegrees(phase.toDouble()).toFloat()
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(Color.Transparent, primaryColor, secondaryColor, Color.Transparent),
                    center = center
                ),
                startAngle = startDeg,
                sweepAngle = sweepDeg,
                useCenter = false,
                topLeft = Offset(center.x - coreR * 1.24f, center.y - coreR * 1.24f),
                size = androidx.compose.ui.geometry.Size(coreR * 2.48f, coreR * 2.48f),
                style = Stroke(width = 5f, cap = StrokeCap.Round)
            )
            drawArc(
                color = secondaryColor.copy(alpha = 0.65f),
                startAngle = startDeg + 180f,
                sweepAngle = sweepDeg * 0.6f,
                useCenter = false,
                topLeft = Offset(center.x - coreR * 1.38f, center.y - coreR * 1.38f),
                size = androidx.compose.ui.geometry.Size(coreR * 2.76f, coreR * 2.76f),
                style = Stroke(width = 2.5f, cap = StrokeCap.Round)
            )

            // Main luminous obsidian-cyan core sphere
            val highlight = Offset(
                center.x + cos(phase) * coreR * 0.22f,
                center.y - coreR * 0.24f + sin(phase) * coreR * 0.14f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.85f),
                        primaryColor.copy(alpha = 0.92f),
                        secondaryColor.copy(alpha = 0.55f),
                        Color(0xFF0A101C)
                    ),
                    center = highlight,
                    radius = coreR * 1.25f
                ),
                radius = coreR,
                center = center
            )

            // Inner specular rim
            drawCircle(
                color = Color.White.copy(alpha = 0.26f),
                radius = coreR,
                center = center,
                style = Stroke(width = 2f)
            )
        }
    }
}
