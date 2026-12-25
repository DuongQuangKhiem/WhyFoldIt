package com.whyfoldit.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whyfoldit.app.audio.SoundEngine
import com.whyfoldit.app.sensor.FoldTelemetry
import com.whyfoldit.app.ui.theme.NeonCyan
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun PeacockMode(
    telemetry: FoldTelemetry,
    onSimulateAngle: (Float) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var chimedFull by remember { mutableStateOf(false) }

    LaunchedEffect(telemetry.angleDegrees) {
        if (telemetry.angleDegrees > 165f && !chimedFull) {
            chimedFull = true
            SoundEngine.playChime(scope, 1046.5f)
        } else if (telemetry.angleDegrees < 110f) {
            chimedFull = false
        }
    }

    val shimmer = rememberInfiniteTransition(label = "peacock").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Reverse),
        label = "shimmer"
    ).value

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040B14))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column {
                Text("Khổng Tước Xòe Đuôi", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color.White)
                Text(
                    "孔雀开屏 · Mở máy đến 180° để chiêm ngưỡng toàn bộ đuôi công (${telemetry.angleDegrees.toInt()}°)",
                    fontSize = 12.sp,
                    color = NeonCyan
                )
            }
        }

        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val openFraction = (telemetry.angleDegrees / 180f).coerceIn(0.05f, 1f)
            val origin = Offset(size.width / 2f, size.height * 0.88f)
            val maxLen = size.minDimension * 0.78f
            val featherCount = 19
            val maxSpreadRad = (PI * 0.88 * openFraction).toFloat()

            for (layer in 0..1) {
                val count = if (layer == 0) featherCount else featherCount - 4
                val lenScale = if (layer == 0) 1f else 0.74f
                for (i in 0 until count) {
                    val norm = if (count > 1) (i.toFloat() / (count - 1)) * 2f - 1f else 0f
                    val angle = -PI.toFloat() / 2f + norm * (maxSpreadRad / 2f)
                    val len = maxLen * lenScale * (0.85f + 0.15f * cos(norm * 1.4f))
                    val tip = Offset(
                        origin.x + cos(angle) * len,
                        origin.y + sin(angle) * len
                    )

                    // Feather shaft
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF065F46), Color(0xFF10B981), Color(0xFF22D3EE)),
                            start = origin,
                            end = tip
                        ),
                        start = origin,
                        end = tip,
                        strokeWidth = 6f,
                        cap = StrokeCap.Round
                    )

                    // Iridescent eye-spot
                    val eyeR = (22f + shimmer * 5f) * (0.6f + 0.4f * openFraction)
                    drawCircle(
                        color = Color(0xFFF59E0B).copy(alpha = 0.85f),
                        radius = eyeR,
                        center = tip
                    )
                    drawCircle(
                        color = Color(0xFF0EA5E9),
                        radius = eyeR * 0.65f,
                        center = tip
                    )
                    drawCircle(
                        color = Color(0xFF1E1B4B),
                        radius = eyeR * 0.34f,
                        center = tip
                    )
                }
            }

            // Peacock body anchor on hinge
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF38BDF8), Color(0xFF1D4ED8), Color.Transparent),
                    center = origin,
                    radius = 56f
                ),
                radius = 56f,
                center = origin
            )
        }

        if (telemetry.isSimulated) {
            Text("Kéo góc mở bản lề:", fontSize = 12.sp, color = NeonCyan)
            Slider(
                value = telemetry.angleDegrees,
                onValueChange = onSimulateAngle,
                valueRange = 0f..180f
            )
        }
    }
}
