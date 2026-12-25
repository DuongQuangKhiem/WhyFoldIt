package com.whyfoldit.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whyfoldit.app.audio.HapticHelper
import com.whyfoldit.app.audio.SoundEngine
import com.whyfoldit.app.sensor.FoldTelemetry
import com.whyfoldit.app.ui.theme.CyberCard
import com.whyfoldit.app.ui.theme.NeonAmber
import com.whyfoldit.app.ui.theme.NeonCyan
import com.whyfoldit.app.ui.theme.NeonEmerald
import com.whyfoldit.app.ui.theme.NeonPink
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.random.Random

private enum class BombState { PLAYING, DEFUSED, EXPLODED }

@Composable
fun BombDefusalMode(
    telemetry: FoldTelemetry,
    onSimulateAngle: (Float) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var bombState by remember { mutableStateOf(BombState.PLAYING) }
    var stage by remember { mutableIntStateOf(1) }
    var targetAngle by remember { mutableFloatStateOf(75f) }
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var timeLeftSec by remember { mutableIntStateOf(25) }
    var explosionReason by remember { mutableStateOf("") }

    fun resetGame() {
        bombState = BombState.PLAYING
        stage = 1
        targetAngle = listOf(60f, 85f, 115f, 140f).random()
        holdProgress = 0f
        timeLeftSec = 25
        explosionReason = ""
    }

    // Countdown loop
    LaunchedEffect(bombState) {
        while (bombState == BombState.PLAYING) {
            delay(1000L)
            if (bombState != BombState.PLAYING) break
            timeLeftSec -= 1
            SoundEngine.playBeep(scope, if (timeLeftSec <= 5) 1400f else 880f, 0.07f)
            if (timeLeftSec <= 0) {
                bombState = BombState.EXPLODED
                explosionReason = "Hết giờ!"
                SoundEngine.playExplosion(scope)
                HapticHelper.vibrateImpact(context, 400L)
            }
        }
    }

    // Hold & jerk check loop
    LaunchedEffect(bombState, stage) {
        while (bombState == BombState.PLAYING) {
            delay(50L)
            if (telemetry.accelJerk > 14f && !telemetry.isSimulated) {
                bombState = BombState.EXPLODED
                explosionReason = "Rung tay quá mạnh! Bom đã kích nổ."
                SoundEngine.playExplosion(scope)
                HapticHelper.vibrateImpact(context, 400L)
                break
            }

            val diff = abs(telemetry.angleDegrees - targetAngle)
            if (diff <= 7f) {
                holdProgress = (holdProgress + 0.04f).coerceAtMost(1f)
                if (holdProgress >= 1f) {
                    if (stage >= 3) {
                        bombState = BombState.DEFUSED
                        SoundEngine.playChime(scope, 1318.5f)
                        HapticHelper.vibrateImpact(context, 80L)
                    } else {
                        stage += 1
                        holdProgress = 0f
                        targetAngle = listOf(45f, 70f, 100f, 135f, 155f)
                            .filter { abs(it - targetAngle) > 25f }
                            .random()
                        SoundEngine.playBeep(scope, 1200f, 0.14f)
                        HapticHelper.vibrateImpact(context, 60L)
                    }
                }
            } else {
                holdProgress = (holdProgress - 0.03f).coerceAtLeast(0f)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text("Gỡ Bom Gập", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(
                    "折叠拆弹 · Gập nhẹ nhàng đúng góc mục tiêu & giữ 1.2 giây",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        Surface(
            color = CyberCard,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Dây bom: $stage / 3", fontWeight = FontWeight.Bold, color = NeonAmber)
                    Text(
                        "⏱ ${timeLeftSec}s",
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = if (timeLeftSec <= 6) NeonPink else NeonCyan
                    )
                }

                Spacer(Modifier.height(12.dp))

                when (bombState) {
                    BombState.PLAYING -> {
                        Text("Góc cần giữ: ${targetAngle.toInt()}° (±7°)", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Góc hiện tại: ${telemetry.angleDegrees.toInt()}°", fontSize = 14.sp, color = NeonCyan)

                        Spacer(Modifier.height(14.dp))

                        // Angle gauge bar
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            drawRect(Color(0xFF0F172A), size = size)
                            val zoneStart = ((targetAngle - 7f) / 180f) * size.width
                            val zoneWidth = (14f / 180f) * size.width
                            drawRect(
                                color = NeonEmerald.copy(alpha = 0.45f),
                                topLeft = Offset(zoneStart, 0f),
                                size = Size(zoneWidth, size.height)
                            )
                            val curX = (telemetry.angleDegrees / 180f) * size.width
                            drawLine(
                                color = Color.White,
                                start = Offset(curX, 0f),
                                end = Offset(curX, size.height),
                                strokeWidth = 6f
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { holdProgress },
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                            color = NeonEmerald
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (holdProgress > 0f) "Đang cắt dây... giữ nguyên góc!" else "Di chuyển bản lề vào vùng xanh",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    BombState.DEFUSED -> {
                        Text("🎉 GỠ BOM THÀNH CÔNG!", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = NeonEmerald)
                        Spacer(Modifier.height(8.dp))
                        Text("Bản lề của bạn vững như bàn thạch! Còn dư ${timeLeftSec}s.")
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = ::resetGame) { Text("Chơi lại") }
                    }

                    BombState.EXPLODED -> {
                        Text("💥 BÙM!! BOM ĐÃ NỔ", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = NeonPink)
                        Spacer(Modifier.height(8.dp))
                        Text(explosionReason, color = Color.White)
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = ::resetGame,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPink)
                        ) { Text("Thử lại") }
                    }
                }
            }
        }

        if (telemetry.isSimulated && bombState == BombState.PLAYING) {
            Spacer(Modifier.height(16.dp))
            Text("Mô phỏng góc gập:", fontSize = 12.sp, color = NeonCyan)
            Slider(
                value = telemetry.angleDegrees,
                onValueChange = onSimulateAngle,
                valueRange = 0f..180f
            )
        }
    }
}
