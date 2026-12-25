package com.whyfoldit.app.ui.screens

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whyfoldit.app.audio.SoundEngine
import com.whyfoldit.app.sensor.FoldTelemetry
import com.whyfoldit.app.ui.theme.CyberCard
import com.whyfoldit.app.ui.theme.NeonAmber
import com.whyfoldit.app.ui.theme.NeonCyan
import com.whyfoldit.app.ui.theme.NeonEmerald
import com.whyfoldit.app.ui.theme.NeonPink
import com.whyfoldit.app.ui.theme.NeonViolet
import kotlin.math.abs
import kotlin.random.Random

@Composable
fun EyeRulerMode(
    telemetry: FoldTelemetry,
    onSimulateAngle: (Float) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var targetAngle by remember { mutableIntStateOf(Random.nextInt(35, 155)) }
    var revealedAngle by remember { mutableFloatStateOf(-1f) }
    var bestError by remember { mutableFloatStateOf(999f) }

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
                Text("Đôi Mắt Là Thước Đo", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(
                    "我的眼睛就是尺 · Gập bằng cảm giác, không nhìn số!",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        Surface(
            color = CyberCard,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("MỤC TIÊU CẦN GẬP", fontSize = 12.sp, color = NeonCyan, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("${targetAngle}°", fontSize = 60.sp, fontWeight = FontWeight.ExtraBold, color = NeonViolet)

                Spacer(Modifier.height(16.dp))

                if (revealedAngle < 0f) {
                    Text(
                        "Góc thực tế đang được ẨN.\nHãy gập bản lề theo cảm giác rồi bấm Chốt!",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = {
                            revealedAngle = telemetry.angleDegrees
                            val err = abs(revealedAngle - targetAngle)
                            if (err < bestError) bestError = err
                            SoundEngine.playChime(scope, if (err <= 5f) 1174f else 660f)
                        },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NeonEmerald)
                    ) {
                        Text("CHỐT GÓC NGAY!", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                } else {
                    val err = abs(revealedAngle - targetAngle)
                    val (rank, color) = when {
                        err <= 2f -> "S+ THÁNH ĐO MẮT THẦN!" to NeonEmerald
                        err <= 5f -> "A · QUÁ CHUẨN!" to NeonCyan
                        err <= 12f -> "B · TẠM ỔN" to NeonAmber
                        else -> "C · LỆCH HƠI XA RỒI" to NeonPink
                    }

                    Text("Góc thực tế: ${String.format("%.1f", revealedAngle)}°", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("Sai số: ±${String.format("%.1f", err)}°", fontSize = 16.sp, color = color)
                    Spacer(Modifier.height(8.dp))
                    Text(rank, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = color)

                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = {
                            targetAngle = Random.nextInt(35, 155)
                            revealedAngle = -1f
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Thử thách góc mới")
                    }
                }

                if (bestError < 999f) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Kỷ lục sai số thấp nhất: ±${String.format("%.1f", bestError)}°",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (telemetry.isSimulated) {
            Spacer(Modifier.height(16.dp))
            Text("Mô phỏng góc gập (ẩn số khi chưa chốt):", fontSize = 12.sp, color = NeonCyan)
            Slider(
                value = telemetry.angleDegrees,
                onValueChange = onSimulateAngle,
                valueRange = 0f..180f
            )
        }
    }
}
