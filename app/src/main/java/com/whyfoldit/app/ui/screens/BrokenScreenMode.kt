package com.whyfoldit.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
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
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whyfoldit.app.audio.HapticHelper
import com.whyfoldit.app.audio.SoundEngine
import com.whyfoldit.app.sensor.FoldTelemetry
import com.whyfoldit.app.service.HingeOverlayService
import com.whyfoldit.app.ui.theme.CyberCard
import com.whyfoldit.app.ui.theme.NeonCyan
import com.whyfoldit.app.ui.theme.NeonEmerald
import com.whyfoldit.app.ui.theme.NeonPink
import com.whyfoldit.app.ui.theme.NeonViolet
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class PrankTrigger(val label: String, val serviceCode: Int) {
    IMMEDIATE("Hiện ngay lập tức", 0),
    SNAP_OPEN("Mở ra là vỡ", 1),
    FOLD_TRAP("Gập N lần", 2),
    DELAYED("Hẹn giờ", 3)
}

enum class PrankBackdrop(val label: String) {
    FAKE_HOME("Màn hình chính giả"),
    AMOLED_BLACK("Đen AMOLED"),
    WHITE_SCREEN("Trắng tinh")
}

enum class CrackSeverity(val label: String, val serviceCode: Int) {
    SAMPLE_L_GLOW("Mẫu L (Sọc sáng + Mực đen)", 0),
    HAIRLINE("Nứt kính UTG", 1),
    OLED_INK("Chảy mực OLED", 2),
    TOTAL_DEATH("Toang sọc xanh + mực", 3)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrokenScreenMode(
    telemetry: FoldTelemetry,
    onResetFoldCount: () -> Unit,
    onSimulateAngle: (Float) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val overlayRunning by HingeOverlayService.isRunning.collectAsStateWithLifecycle()

    var triggerMode by remember { mutableStateOf(PrankTrigger.IMMEDIATE) }
    var backdrop by remember { mutableStateOf(PrankBackdrop.FAKE_HOME) }
    var severity by remember { mutableStateOf(CrackSeverity.SAMPLE_L_GLOW) }
    var targetFolds by remember { mutableIntStateOf(3) }
    var delaySeconds by remember { mutableIntStateOf(5) }
    var impactYRatio by remember { mutableFloatStateOf(0.56f) }
    var lineToRight by remember { mutableStateOf(true) }

    var isArmed by remember { mutableStateOf(false) }
    var isBroken by remember { mutableStateOf(false) }
    var crackSeed by remember { mutableIntStateOf(42) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun launchSystemOverlay() {
        if (!Settings.canDrawOverlays(context)) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            context.startActivity(permIntent)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val intent = Intent(context, HingeOverlayService::class.java).apply {
            action = HingeOverlayService.ACTION_START
            putExtra(HingeOverlayService.EXTRA_TRIGGER_MODE, triggerMode.serviceCode)
            putExtra(HingeOverlayService.EXTRA_SEVERITY, severity.serviceCode)
            putExtra(HingeOverlayService.EXTRA_TARGET_FOLDS, targetFolds)
            putExtra(HingeOverlayService.EXTRA_DELAY_SEC, delaySeconds)
            putExtra(HingeOverlayService.EXTRA_IMPACT_Y, impactYRatio)
            putExtra(HingeOverlayService.EXTRA_LINE_RIGHT, lineToRight)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopSystemOverlay() {
        val intent = Intent(context, HingeOverlayService::class.java).apply {
            action = HingeOverlayService.ACTION_STOP
        }
        context.startService(intent)
    }

    // Manage immersive fullscreen when armed in-app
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

    // Trigger evaluator for in-app mode
    LaunchedEffect(isArmed, telemetry.angleDegrees, telemetry.angularVelocity, telemetry.foldCount) {
        if (!isArmed || isBroken) return@LaunchedEffect

        val shouldBreak = when (triggerMode) {
            PrankTrigger.IMMEDIATE -> true
            PrankTrigger.SNAP_OPEN -> {
                (abs(telemetry.angularVelocity) > 105f && telemetry.angleDegrees > 110f) ||
                    (telemetry.angleDegrees in 135f..180f && abs(telemetry.angularVelocity) > 40f)
            }
            PrankTrigger.FOLD_TRAP -> telemetry.foldCount >= targetFolds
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
                        "Nằm đè lên màn hình thật (giống nút Home ảo) · Vẫn lướt app bình thường",
                        style = MaterialTheme.typography.bodySmall,
                        color = NeonCyan
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Primary Action: System Overlay (Float over real home screen & apps)
            Surface(
                color = CyberCard,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "Chế độ Overlay Toàn Hệ Thống (Khuyên dùng)",
                        fontWeight = FontWeight.Bold,
                        color = NeonEmerald,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Vết mực đen & sọc sáng sẽ nổi trên màn hình chính và mọi app khác, chạm xuyên qua bình thường. Kéo thanh thông báo xuống để tắt.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))

                    if (!overlayRunning) {
                        Button(
                            onClick = ::launchSystemOverlay,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NeonPink),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Layers, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (Settings.canDrawOverlays(context))
                                    "BẬT OVERLAY LÊN MÀN HÌNH THẬT"
                                else
                                    "CẤP QUYỀN HIỂN THỊ TRÊN ỨNG DỤNG KHÁC",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Button(
                            onClick = ::stopSystemOverlay,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("TẮT OVERLAY ĐANG CHẠY", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            SetupSection("1. Kiểu vết hỏng OLED") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CrackSeverity.entries.forEach { sev ->
                        FilterChip(
                            selected = severity == sev,
                            onClick = { severity = sev },
                            label = { Text(sev.label, fontSize = 12.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Vị trí điểm mực vỡ trên bản lề: ${(impactYRatio * 100).toInt()}%", fontSize = 12.sp)
                Slider(
                    value = impactYRatio,
                    onValueChange = { impactYRatio = it },
                    valueRange = 0.2f..0.82f
                )
                if (severity == CrackSeverity.SAMPLE_L_GLOW) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = lineToRight,
                            onClick = { lineToRight = true },
                            label = { Text("Sọc sáng sang Phải (như mẫu)", fontSize = 12.sp) }
                        )
                        FilterChip(
                            selected = !lineToRight,
                            onClick = { lineToRight = false },
                            label = { Text("Sọc sáng sang Trái", fontSize = 12.sp) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            SetupSection("2. Điều kiện kích hoạt") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Text("Độ trễ sau khi bật: $delaySeconds giây", fontSize = 13.sp)
                    Slider(
                        value = delaySeconds.toFloat(),
                        onValueChange = { delaySeconds = it.toInt() },
                        valueRange = 2f..15f,
                        steps = 12
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            SetupSection("3. Xem thử nhanh trong App (Không cần quyền Overlay)") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrankBackdrop.entries.forEach { bg ->
                        FilterChip(
                            selected = backdrop == bg,
                            onClick = { backdrop = bg },
                            label = { Text(bg.label, fontSize = 12.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        onResetFoldCount()
                        isBroken = true
                        isArmed = true
                        crackSeed = Random.nextInt(10000)
                        SoundEngine.playGlassCrack(scope)
                        HapticHelper.vibrateImpact(context, 160L)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = NeonViolet),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Xem thử hiệu ứng Fullscreen trong App")
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "🔒 Nhấn giữ màn hình 1.5 giây để thoát chế độ xem thử.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        // In-app preview stage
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
                        }
                    )
                }
        ) {
            when (backdrop) {
                PrankBackdrop.FAKE_HOME -> FakeFoldableHomeScreen()
                PrankBackdrop.AMOLED_BLACK -> Box(Modifier.fillMaxSize().background(Color.Black))
                PrankBackdrop.WHITE_SCREEN -> Box(Modifier.fillMaxSize().background(Color(0xFFF5F7FA)))
            }

            if (isBroken) {
                OledDamageCanvas(
                    telemetry = telemetry,
                    severity = severity,
                    impactYRatio = impactYRatio,
                    lineToRight = lineToRight,
                    seed = crackSeed,
                    glitchPulse = glitchPulse,
                    modifier = Modifier.fillMaxSize()
                )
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
    impactYRatio: Float,
    lineToRight: Boolean,
    seed: Int,
    glitchPulse: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val bounds = telemetry.foldBounds
        val creaseX = if (bounds != null && bounds.centerX() > 0) bounds.centerX().toFloat() else size.width / 2f
        val impactY = size.height * impactYRatio.coerceIn(0.15f, 0.85f)

        if (severity == CrackSeverity.SAMPLE_L_GLOW) {
            val endX = if (lineToRight) size.width else 0f

            // Vertical bright line down along hinge
            drawLine(
                color = Color(0xFFFFF8E1).copy(alpha = 0.55f),
                start = Offset(creaseX, impactY),
                end = Offset(creaseX, size.height),
                strokeWidth = 24f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFFFFDF5),
                start = Offset(creaseX, impactY),
                end = Offset(creaseX, size.height),
                strokeWidth = 7f
            )

            // Horizontal double-white glowing bar
            drawLine(
                color = Color(0xFFE0F7FA).copy(alpha = 0.6f),
                start = Offset(creaseX, impactY),
                end = Offset(endX, impactY),
                strokeWidth = 36f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White,
                start = Offset(creaseX, impactY - 6.5f),
                end = Offset(endX, impactY - 6.5f),
                strokeWidth = 8.5f
            )
            drawLine(
                color = Color(0xFF5A5F6E).copy(alpha = 0.7f),
                start = Offset(creaseX, impactY),
                end = Offset(endX, impactY),
                strokeWidth = 3.5f
            )
            drawLine(
                color = Color.White,
                start = Offset(creaseX, impactY + 6.5f),
                end = Offset(endX, impactY + 6.5f),
                strokeWidth = 8.5f
            )

            // Dark OLED bruise halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xE60A0A10), Color(0x8C2D1C46), Color.Transparent),
                    center = Offset(creaseX, impactY),
                    radius = 88f
                ),
                radius = 88f,
                center = Offset(creaseX, impactY)
            )

            // Jagged black ink-bleed blob
            val rx = 30f
            val ry = 60f
            val inkPath = Path().apply {
                moveTo(creaseX, impactY - ry)
                lineTo(creaseX + rx * 0.55f, impactY - ry * 0.48f)
                lineTo(creaseX + rx, impactY - ry * 0.1f)
                lineTo(creaseX + rx * 0.85f, impactY + ry * 0.35f)
                lineTo(creaseX + rx * 0.3f, impactY + ry * 0.78f)
                lineTo(creaseX - rx * 0.1f, impactY + ry)
                lineTo(creaseX - rx * 0.65f, impactY + ry * 0.52f)
                lineTo(creaseX - rx * 0.95f, impactY + ry * 0.05f)
                lineTo(creaseX - rx * 0.6f, impactY - ry * 0.55f)
                close()
            }
            drawPath(inkPath, color = Color(0xFF06060A))
            drawCircle(
                color = Color(0x50A0AFC8),
                radius = 7f,
                center = Offset(creaseX + 5f, impactY - 8f)
            )
            return@Canvas
        }

        // Classic Crease Damage fallback
        val rnd = Random(seed)
        if (severity != CrackSeverity.HAIRLINE) {
            val lineCount = if (severity == CrackSeverity.TOTAL_DEATH) 14 else 4
            for (i in 0 until lineCount) {
                val offset = (rnd.nextFloat() - 0.5f) * 34f
                val alpha = (0.55f + glitchPulse * 0.45f).coerceIn(0f, 1f)
                val color = when (i % 3) {
                    0 -> Color(0xFF00FF66).copy(alpha = alpha)
                    1 -> Color(0xFFFF00AA).copy(alpha = alpha * 0.85f)
                    else -> Color.White.copy(alpha = alpha * 0.7f)
                }
                drawLine(color, Offset(creaseX + offset, 0f), Offset(creaseX + offset, size.height), strokeWidth = 2.5f)
            }
        }
        if (severity == CrackSeverity.OLED_INK || severity == CrackSeverity.TOTAL_DEATH) {
            val blobCount = if (severity == CrackSeverity.TOTAL_DEATH) 16 else 8
            val maxR = size.minDimension * 0.2f
            for (b in 0 until blobCount) {
                val cy = size.height * (0.1f + 0.8f * (b + 0.5f) / blobCount)
                val cx = creaseX + (rnd.nextFloat() - 0.5f) * 24f
                val r = maxR * (0.3f + rnd.nextFloat() * 0.7f)
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color.Black, Color(0xFF4C1D95), Color.Transparent), Offset(cx, cy), r * 1.15f),
                    radius = r * 1.15f,
                    center = Offset(cx, cy)
                )
                drawCircle(Color.Black, radius = r * 0.8f, center = Offset(cx, cy))
            }
        }
        for (r in 0 until 12) {
            var px = creaseX
            var py = impactY
            var ang = rnd.nextFloat() * 2f * Math.PI.toFloat()
            val path = Path().apply { moveTo(px, py) }
            for (s in 0 until 6) {
                val step = 30f + rnd.nextFloat() * 70f
                ang += (rnd.nextFloat() - 0.5f) * 0.55f
                px += cos(ang) * step
                py += sin(ang) * step
                path.lineTo(px, py)
            }
            drawPath(path, Color.White.copy(alpha = 0.85f), style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun FakeFoldableHomeScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(Color(0xFF0F172A), Color(0xFF1E1B4B), Color(0xFF090D16))))
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("10:45", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Wifi, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("5G", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.Default.BatteryFull, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(28.dp))
            Text("10:45", color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Light)
            Text("Thứ Sáu, 25 tháng 12", color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp)
            Spacer(Modifier.weight(1f))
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                apps.take(4).forEach { (name, icon, color) -> FakeAppIcon(name, icon, color) }
            }
            Spacer(Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                apps.drop(4).forEach { (name, icon, color) -> FakeAppIcon(name, icon, color) }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FakeAppIcon(name: String, icon: ImageVector, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(color),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(name, color = Color.White, fontSize = 11.sp)
    }
}
