package com.whyfoldit.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whyfoldit.app.audio.SoundEngine
import com.whyfoldit.app.sensor.FoldTelemetry
import com.whyfoldit.app.ui.theme.CyberCard
import com.whyfoldit.app.ui.theme.NeonAmber
import com.whyfoldit.app.ui.theme.NeonCyan
import com.whyfoldit.app.ui.theme.NeonViolet
import kotlin.math.abs

private data class AccordionChord(val label: String, val freqs: List<Float>)

private val CHORDS = listOf(
    AccordionChord("C Maj", listOf(261.63f, 329.63f, 392.00f)),
    AccordionChord("F Maj", listOf(349.23f, 440.00f, 523.25f)),
    AccordionChord("G Maj", listOf(392.00f, 493.88f, 587.33f)),
    AccordionChord("A Min", listOf(220.00f, 261.63f, 329.63f)),
    AccordionChord("D Min", listOf(293.66f, 349.23f, 440.00f)),
    AccordionChord("E Min", listOf(329.63f, 392.00f, 493.88f))
)

@Composable
fun AccordionMode(
    telemetry: FoldTelemetry,
    onSimulateAngle: (Float) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var selectedChordIdx by remember { mutableIntStateOf(0) }
    var lastSoundTimeMs by remember { mutableLongStateOf(0L) }

    // Pump bellows when hinge moves
    LaunchedEffect(telemetry.angleDegrees) {
        val vel = abs(telemetry.angularVelocity)
        val now = System.currentTimeMillis()
        if (vel > 12f && now - lastSoundTimeMs > 110L) {
            lastSoundTimeMs = now
            val intensity = (vel / 180f).coerceIn(0.18f, 0.85f)
            SoundEngine.playAccordionChord(scope, CHORDS[selectedChordIdx].freqs, intensity)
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
                Text("Đàn Accordion Gập", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text(
                    "折叠手风琴 · Gập mở bản lề để kéo hơi đàn (${telemetry.angleDegrees.toInt()}°)",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Main Accordion Visual + Left/Right Keys
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left Bass Chords
            Column(
                modifier = Modifier
                    .weight(0.28f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CHORDS.take(3).forEachIndexed { idx, chord ->
                    ChordButton(
                        label = chord.label,
                        selected = selectedChordIdx == idx,
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedChordIdx = idx
                        SoundEngine.playAccordionChord(scope, chord.freqs, 0.55f)
                    }
                }
            }

            // Center Bellows Visualizer
            Box(
                modifier = Modifier
                    .weight(0.44f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(18.dp))
                    .background(CyberCard),
                contentAlignment = Alignment.Center
            ) {
                val expansion = (telemetry.angleDegrees / 180f).coerceIn(0.12f, 1f)
                Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    val pleats = 9
                    val activeW = size.width * expansion
                    val startX = (size.width - activeW) / 2f
                    val pleatW = activeW / pleats

                    val pathTop = Path()
                    for (i in 0 until pleats) {
                        val x1 = startX + i * pleatW
                        val xMid = x1 + pleatW / 2f
                        val x2 = x1 + pleatW
                        drawRect(
                            color = if (i % 2 == 0) Color(0xFF2B2B40) else Color(0xFF1F1F30),
                            topLeft = Offset(x1, size.height * 0.12f),
                            size = Size(pleatW, size.height * 0.76f)
                        )
                        pathTop.moveTo(x1, size.height * 0.12f)
                        pathTop.lineTo(xMid, size.height * 0.06f)
                        pathTop.lineTo(x2, size.height * 0.12f)
                    }
                    drawPath(pathTop, color = NeonAmber, style = Stroke(width = 3f))
                    drawLine(
                        color = NeonCyan,
                        start = Offset(size.width / 2f, 0f),
                        end = Offset(size.width / 2f, size.height),
                        strokeWidth = 2f
                    )
                }
                Text(
                    "${CHORDS[selectedChordIdx].label}\n${telemetry.angleDegrees.toInt()}°",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            }

            // Right Chords
            Column(
                modifier = Modifier
                    .weight(0.28f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CHORDS.drop(3).forEachIndexed { idx, chord ->
                    val realIdx = idx + 3
                    ChordButton(
                        label = chord.label,
                        selected = selectedChordIdx == realIdx,
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedChordIdx = realIdx
                        SoundEngine.playAccordionChord(scope, chord.freqs, 0.55f)
                    }
                }
            }
        }

        if (telemetry.isSimulated) {
            Spacer(Modifier.height(10.dp))
            Text("Mô phỏng kéo hơi bản lề:", fontSize = 12.sp, color = NeonCyan)
            Slider(
                value = telemetry.angleDegrees,
                onValueChange = onSimulateAngle,
                valueRange = 0f..180f
            )
        }
    }
}

@Composable
private fun ChordButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) NeonViolet else CyberCard,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(label, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}
