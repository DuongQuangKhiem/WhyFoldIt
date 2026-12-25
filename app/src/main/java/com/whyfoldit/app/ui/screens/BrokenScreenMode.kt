package com.whyfoldit.app.ui.screens

import android.app.Activity
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.whyfoldit.app.audio.HapticHelper
import com.whyfoldit.app.audio.SoundEngine
import com.whyfoldit.app.sensor.FoldTelemetry
import com.whyfoldit.app.ui.theme.CyberCard
import com.whyfoldit.app.ui.theme.NeonCyan
import com.whyfoldit.app.ui.theme.NeonPink
import com.whyfoldit.app.ui.theme.NeonViolet
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class PrankTrigger(val label: String) {
    SNAP_OPEN("Mở ra là vỡ"),
    FOLD_TRAP("Gập N lần"),
    DELAYED("Hẹn giờ")
}

enum class PrankBackdrop(val label: String) {
    FAKE_HOME("Màn hình chính giả"),
    AMOLED_BLACK("Đen AMOLED"),
    WHITE_SCREEN("Trắng tinh")
}

enum class CrackSeverity(val label: String) {
    HAIRLINE("Nứt kính UTG"),
    OLED_INK("Chảy mực OLED"),
    TOTAL_DEATH("Toang sọc xanh + mực")
}

@Composable
fun BrokenScreenMode(
    telemetry: FoldTelemetry,
    onResetFoldCount: () -> Unit,
    onSimulateAngle: (Float) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var triggerMode by remember { mutableStateOf(PrankTrigger.SNAP_OPEN) }
    var backdrop by remember { mutableStateOf(PrankBackdrop.FAKE_HOME) }
    var severity by remember { mutableStateOf(CrackSeverity.TOTAL_DEATH) }
    var targetFolds by remember { mutableIntStateOf(3) }
    var delaySeconds by remember { mutableIntStateOf(5) }

    var isArmed by remember { mutableStateOf(false) }
    var isBroken by remember { mutableStateOf(false) }
    var crackSeed by remember { mutableIntStateOf(42) }

    // Manage immersive fullscreen when armed
    DisposableEffect(isArmed) {
        val activity = context as? Activity
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isArmed) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            val w = (context as? Activity)?.window ?: return@onDispose
            WindowCompat.getInsetsController(w, w.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Trigger evaluator
    LaunchedEffect(isArmed, telemetry.angleDegrees, telemetry.angularVelocity, telemetry.foldCount) {
        if (!isArmed || isBroken) return@LaunchedEffect

        val shouldBreak = when (triggerMode) {
            PrankTrigger.SNAP_OPEN -> {
                (abs(telemetry.angularVelocity) > 105f && telemetry.angleDegrees > 110f) ||
                    (telemetry.angleDegrees in 135f..180f && abs(telemetry.angularVelocity) > 40f)
            }
            PrankTrigger.FOLD_TRAP -> {
                telemetry.foldCount >= targetFolds
            }
            PrankTrigger.DELAYED -> false
        }

        if (shouldBreak) {
            isBroken = true
            crackSeed = Random.nextInt(10000)
            SoundEngine.playGlassCrack(scope)
            HapticHelper.vibrateImpact(context, 180L)
        }
    }

    LaunchedEffect(isArmed, triggerMode, delaySeconds) {
        if (isArmed && !isBroken && triggerMode == PrankTrigger.DELAYED) {
            delay(delaySeconds * 1000L)
            if (isArmed && !isBroken) {
                isBroken = true
                crackSeed = Random.nextInt(10000)
                SoundEngine.playGlassCrack(scope)
                HapticHelper.vibrateImpact(context, 180L)
            }
        }
    }

    if (!isArmed) {
        // Setup UI
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text(
                        "Vỡ Màn Hình & Chảy Mực",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "碎屏与漏液模拟 · Khớp trục bản lề ${telemetry.deviceProfile.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            SetupSection("1. Điều kiện kích hoạt (Bẫy Troll)") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrankTrigger.entries.forEach { mode ->
                        FilterChip(
                            selected = triggerMode == mode,
                            onClick = { triggerMode = mode },
                            label = { Text(mode.label, fontSize = 12.sp) }
                        )
                    }
                }
                if (triggerMode == PrankTrigger.FOLD_TRAP) {
                    Text("Số lần gập mở để kích hoạt: $targetFolds lần", fontSize = 13.sp)
                    Slider(
                        value = targetFolds.toFloat(),
                        onValueChange = { targetFolds = it.toInt() },
                        valueRange = 1f..10f,
                        steps = 8
                    )
                } else if (triggerMode == PrankTrigger.DELAYED) {
                    Text("Độ trễ sau khi gài bẫy: $delaySeconds giây", fontSize = 13.sp)
                    Slider(
                        value = delaySeconds.toFloat(),
                        onValueChange = { delaySeconds = it.toInt() },
                        valueRange = 2f..15f,
                        steps = 12
                    )
                } else {
                    Text(
                        "Mẹo: Gập nhẹ máy lại rồi đưa cho bạn bè — khi họ mở mạnh màn hình ra là 'RẮC!' ngay lập tức.",
                        fontSize = 12.sp,
                        color = NeonCyan
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            SetupSection("2. Màn hình nền ngụy trang") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrankBackdrop.entries.forEach { bg ->
                        FilterChip(
                            selected = backdrop == bg,
                            onClick = { backdrop = bg },
                            label = { Text(bg.label, fontSize = 12.sp) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            SetupSection("3. Mức độ hỏng tấm nền") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CrackSeverity.entries.forEach { sev ->
                        FilterChip(
                            selected = severity == sev,
                            onClick = { severity = sev },
                            label = { Text(sev.label, fontSize = 12.sp) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = {
                    onResetFoldCount()
                    isBroken = false
                    isArmed = true
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeonPink),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("KÍCH HOẠT BẪY NGAY (FULLSCREEN)", fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(10.dp))

            Button(
                onClick = {
                    isArmed = true
                    isBroken = true
                    crackSeed = Random.nextInt(10000)
                    SoundEngine.playGlassCrack(scope)
                    HapticHelper.vibrateImpact(context, 180L)
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = CyberCard),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Xem thử hiệu ứng vỡ ngay lập tức")
            }

            Spacer(Modifier.height(12.dp))
            Text(
                "🔒 Cách thoát khi đang giả lập vỡ: Nhấn giữ (Long-press) vào màn hình 1.5 giây để tắt bẫy.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        // ARMED / BROKEN FULLSCREEN STAGE
        val infiniteTransition = rememberInfiniteTransition(label = "glitch")
        val glitchPulse by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(180, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "glitchPulse"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onLongPress = {
                            isArmed = false
                            isBroken = false
                        },
                        onDoubleTap = {
                            // Double tap in armed preview can manually trigger if testing
                            if (!isBroken && telemetry.isSimulated) {
                                isBroken = true
                                crackSeed = Random.nextInt(10000)
                                SoundEngine.playGlassCrack(scope)
                                HapticHelper.vibrateImpact(context, 180L)
                            }
                        }
                    )
                }
        ) {
            // 1. Backdrop
            when (backdrop) {
                PrankBackdrop.FAKE_HOME -> FakeFoldableHomeScreen()
                PrankBackdrop.AMOLED_BLACK -> Box(Modifier.fillMaxSize().background(Color.Black))
                PrankBackdrop.WHITE_SCREEN -> Box(Modifier.fillMaxSize().background(Color(0xFFF5F7FA)))
            }

            // 2. Procedural OLED Damage Overlay centered on hinge
            if (isBroken) {
                OledDamageCanvas(
                    telemetry = telemetry,
                    severity = severity,
                    seed = crackSeed,
                    glitchPulse = glitchPulse,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (telemetry.isSimulated) {
                // Subtle test helper bar only in Simulator mode before break
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "Chế độ mô phỏng (${telemetry.angleDegrees.toInt()}°) · Nhấn đúp để làm vỡ · Giữ 1.5s để thoát",
                            color = Color.White,
                            fontSize = 11.sp
                        )
                        Slider(
                            value = telemetry.angleDegrees,
                            onValueChange = onSimulateAngle,
                            valueRange = 0f..180f
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupSection(title: String, content: @Composable () -> Unit) {
    Surface(
        color = CyberCard,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = NeonViolet)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun OledDamageCanvas(
    telemetry: FoldTelemetry,
    severity: CrackSeverity,
    seed: Int,
    glitchPulse: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val rnd = Random(seed)
        val isVertical = telemetry.isVerticalHinge
        val bounds = telemetry.foldBounds

        val creaseX = if (isVertical) {
            if (bounds != null && bounds.width() >= 0 && bounds.centerX() > 0) bounds.centerX().toFloat()
            else size.width / 2f
        } else size.width / 2f

        val creaseY = if (!isVertical) {
            if (bounds != null && bounds.height() >= 0 && bounds.centerY() > 0) bounds.centerY().toFloat()
            else size.height / 2f
        } else size.height / 2f

        // 1. Dead OLED laser pixel lines along the hinge (Total Death & OLED Ink)
        if (severity != CrackSeverity.HAIRLINE) {
            val lineCount = if (severity == CrackSeverity.TOTAL_DEATH) 14 else 4
            for (i in 0 until lineCount) {
                val offset = (rnd.nextFloat() - 0.5f) * 34f
                val alpha = (0.55f + glitchPulse * 0.45f).coerceIn(0f, 1f)
                val color = when (i % 3) {
                    0 -> Color(0xFF00FF66).copy(alpha = alpha)
                    1 -> Color(0xFFFF00AA).copy(alpha = alpha * 0.85f)
                    else -> Color(0xFFFFFFFF).copy(alpha = alpha * 0.7f)
                }
                val strokeW = rnd.nextFloat() * 2.8f + 0.8f
                if (isVertical) {
                    drawLine(
                        color = color,
                        start = Offset(creaseX + offset, 0f),
                        end = Offset(creaseX + offset, size.height),
                        strokeWidth = strokeW
                    )
                } else {
                    drawLine(
                        color = color,
                        start = Offset(0f, creaseY + offset),
                        end = Offset(size.width, creaseY + offset),
                        strokeWidth = strokeW
                    )
                }
            }
        }

        // 2. Organic OLED Ink Bleed Pools ("漏液")
        if (severity == CrackSeverity.OLED_INK || severity == CrackSeverity.TOTAL_DEATH) {
            val blobCount = if (severity == CrackSeverity.TOTAL_DEATH) 18 else 9
            val maxRadius = if (severity == CrackSeverity.TOTAL_DEATH) size.minDimension * 0.24f else size.minDimension * 0.13f

            for (b in 0 until blobCount) {
                val t = (b + 0.5f) / blobCount
                val cx = if (isVertical) creaseX + (rnd.nextFloat() - 0.5f) * 28f else size.width * (0.15f + 0.7f * t)
                val cy = if (isVertical) size.height * (0.1f + 0.8f * t) else creaseY + (rnd.nextFloat() - 0.5f) * 28f
                val r = maxRadius * (0.28f + rnd.nextFloat() * 0.72f)

                // Purple/Blue AMOLED edge bleed halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.Black,
                            Color.Black,
                            Color(0xFF4C1D95).copy(alpha = 0.85f),
                            Color(0xFF00E5FF).copy(alpha = 0.25f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = r * 1.18f
                    ),
                    radius = r * 1.18f,
                    center = Offset(cx, cy)
                )

                // Deep dead-pixel black core
                drawCircle(
                    color = Color.Black,
                    radius = r * 0.82f,
                    center = Offset(cx, cy)
                )
            }

            // Central dark crushed band right on the crease
            if (isVertical) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF2E1065).copy(alpha = 0.7f),
                            Color.Black,
                            Color.Black,
                            Color(0xFF2E1065).copy(alpha = 0.7f),
                            Color.Transparent
                        ),
                        startX = creaseX - 42f,
                        endX = creaseX + 42f
                    ),
                    topLeft = Offset(creaseX - 42f, 0f),
                    size = androidx.compose.ui.geometry.Size(84f, size.height)
                )
            } else {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0xFF2E1065).copy(alpha = 0.7f),
                            Color.Black,
                            Color.Black,
                            Color(0xFF2E1065).copy(alpha = 0.7f),
                            Color.Transparent
                        ),
                        startY = creaseY - 42f,
                        endY = creaseY + 42f
                    ),
                    topLeft = Offset(0f, creaseY - 42f),
                    size = androidx.compose.ui.geometry.Size(size.width, 84f)
                )
            }
        }

        // 3. Multi-branch UTG Glass Spiderweb Cracks
        val impactCount = if (severity == CrackSeverity.HAIRLINE) 3 else 5
        for (imp in 0 until impactCount) {
            val ix = if (isVertical) creaseX + (rnd.nextFloat() - 0.5f) * 10f else size.width * (0.2f + 0.6f * (imp / impactCount.toFloat()))
            val iy = if (isVertical) size.height * (0.18f + 0.64f * (imp / impactCount.toFloat())) else creaseY + (rnd.nextFloat() - 0.5f) * 10f

            val rays = 10 + rnd.nextInt(8)
            for (r in 0 until rays) {
                val baseAngle = rnd.nextFloat() * 2f * Math.PI.toFloat()
                val segments = 5 + rnd.nextInt(5)
                val path = Path().apply { moveTo(ix, iy) }
                var px = ix
                var py = iy
                var curAngle = baseAngle

                for (s in 0 until segments) {
                    val stepLen = 28f + rnd.nextFloat() * 75f
                    curAngle += (rnd.nextFloat() - 0.5f) * 0.55f
                    px += cos(curAngle) * stepLen
                    py += sin(curAngle) * stepLen
                    path.lineTo(px, py)
                }

                // Shadow crack
                drawPath(
                    path = path,
                    color = Color.Black.copy(alpha = 0.75f),
                    style = Stroke(width = 4.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                // Bright glass refraction edge
                drawPath(
                    path = path,
                    color = Color.White.copy(alpha = 0.88f),
                    style = Stroke(width = 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }
}

@Composable
private fun FakeFoldableHomeScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF0F172A), Color(0xFF1E1B4B), Color(0xFF090D16))
                )
            )
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Fake status bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("10:25", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Wifi, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("5G", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.Default.BatteryFull, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }

            Spacer(Modifier.height(28.dp))

            // Big clock widget
            Text("10:25", color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Light)
            Text("Thứ Sáu, 25 tháng 12", color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp)

            Spacer(Modifier.weight(1f))

            // App icons grid
            val apps = listOf(
                Triple("Điện thoại", Icons.Default.Call, Color(0xFF22C55E)),
                Triple("Tin nhắn", Icons.Default.Email, Color(0xFF3B82F6)),
                Triple("Máy ảnh", Icons.Default.CameraAlt, Color(0xFF64748B)),
                Triple("Ảnh", Icons.Default.Photo, Color(0xFFF59E0B)),
                Triple("Trình duyệt", Icons.Default.Language, Color(0xFF06B6D4)),
                Triple("Tệp tin", Icons.Default.Folder, Color(0xFFEAB308)),
                Triple("Cài đặt", Icons.Default.Settings, Color(0xFF8B5CF6)),
                Triple("Cửa hàng", Icons.Default.PlayArrow, Color(0xFFEC4899))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                apps.take(4).forEach { (name, icon, color) ->
                    FakeAppIcon(name, icon, color)
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                apps.drop(4).forEach { (name, icon, color) ->
                    FakeAppIcon(name, icon, color)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FakeAppIcon(name: String, icon: ImageVector, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(color),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(name, color = Color.White, fontSize = 11.sp)
    }
}
