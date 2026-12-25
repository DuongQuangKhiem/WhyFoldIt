package com.whyfoldit.app.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whyfoldit.app.sensor.DeviceProfile
import com.whyfoldit.app.sensor.FoldTelemetry
import com.whyfoldit.app.service.HingeOverlayService
import com.whyfoldit.app.ui.theme.CyberCard
import com.whyfoldit.app.ui.theme.NeonCyan
import com.whyfoldit.app.ui.theme.NeonEmerald
import com.whyfoldit.app.ui.theme.NeonPink
import com.whyfoldit.app.ui.theme.NeonViolet
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class PrankTrigger(val label: String, val serviceCode: Int) {
    IMMEDIATE("Hiện ngay lập tức", 0),
    SNAP_OPEN("Mở ra là vỡ", 1),
    FOLD_TRAP("Gập N lần", 2),
    DELAYED("Hẹn giờ", 3)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrokenScreenMode(
    telemetry: FoldTelemetry,
    onResetFoldCount: () -> Unit,
    onSimulateAngle: (Float) -> Unit,
    onToggleSim: (Boolean) -> Unit,
    onSelectProfile: (DeviceProfile) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val overlayRunning by HingeOverlayService.isRunning.collectAsStateWithLifecycle()
    val overlayStatus by HingeOverlayService.statusMessage.collectAsStateWithLifecycle()
    val overlayLog by HingeOverlayService.logLines.collectAsStateWithLifecycle()

    var triggerMode by remember { mutableStateOf(PrankTrigger.SNAP_OPEN) }
    var targetFolds by remember { mutableIntStateOf(3) }
    var delaySeconds by remember { mutableIntStateOf(5) }
    var impactYRatio by remember { mutableFloatStateOf(0.55f) }
    var inkScale by remember { mutableFloatStateOf(1.0f) }
    var lineToRight by remember { mutableStateOf(true) }

    // Preview bleed state (tap ink in preview to test 1mm slow bleed)
    val previewBleedAnim = remember { Animatable(0f) }
    var previewBleedTarget by remember { mutableFloatStateOf(0f) }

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

        onResetFoldCount()
        val intent = Intent(context, HingeOverlayService::class.java).apply {
            action = HingeOverlayService.ACTION_START
            putExtra(HingeOverlayService.EXTRA_TRIGGER_MODE, triggerMode.serviceCode)
            putExtra(HingeOverlayService.EXTRA_TARGET_FOLDS, targetFolds)
            putExtra(HingeOverlayService.EXTRA_DELAY_SEC, delaySeconds)
            putExtra(HingeOverlayService.EXTRA_IMPACT_Y, impactYRatio)
            putExtra(HingeOverlayService.EXTRA_LINE_RIGHT, lineToRight)
            putExtra(HingeOverlayService.EXTRA_INK_SCALE, inkScale)
        }
        ContextCompat.startForegroundService(context, intent)
    }

    fun stopSystemOverlay() {
        val intent = Intent(context, HingeOverlayService::class.java).apply {
            action = HingeOverlayService.ACTION_STOP
        }
        context.startService(intent)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            "WhyFoldIt · 你折它干嘛",
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White
        )
        Text(
            "Overlay Sọc OLED Xanh/Hồng & Mực Đen · Vivo X Fold 5/6 & Galaxy Z Fold 6/7/8",
            fontSize = 12.sp,
            color = NeonCyan
        )

        Spacer(Modifier.height(12.dp))

        // Device & Sensor Telemetry Card
        TelemetryHeaderCard(
            telemetry = telemetry,
            onToggleSim = onToggleSim,
            onSimulateAngle = onSimulateAngle,
            onSelectProfile = onSelectProfile
        )

        Spacer(Modifier.height(12.dp))

        // Primary System Overlay Action
        Surface(
            color = CyberCard,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    "Overlay Trên Màn Hình Thật (Như Nút Home Ảo)",
                    fontWeight = FontWeight.Bold,
                    color = NeonEmerald,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Vết mực đen & sọc xanh/hồng nổi trên màn hình chính và mọi app khác, chạm xuyên qua bình thường. Chạm trực tiếp vào vết mực đen để mực loang chậm thêm 1mm.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Trạng thái: $overlayStatus",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NeonCyan
                )
                Spacer(Modifier.height(10.dp))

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

        SetupSection("Nhật ký chẩn đoán (chụp màn hình gửi lại nếu vẫn lỗi)") {
            if (overlayLog.isEmpty()) {
                Text("Chưa có sự kiện. Bấm BẬT OVERLAY rồi gập/mở máy.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                overlayLog.forEach { line ->
                    Text(line, fontSize = 10.sp, color = Color(0xFFB6F5C9), lineHeight = 13.sp)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Live Interactive Preview Box
        SetupSection("Xem trước (Chạm vào vết mực đen để test loang 1mm)") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1F2937))
                    .pointerInput(impactYRatio, inkScale) {
                        detectTapGestures { offset ->
                            val cx = size.width * 0.5f
                            val cy = size.height * impactYRatio
                            if (hypot(offset.x - cx, offset.y - cy) <= 75f) {
                                previewBleedTarget = (previewBleedTarget + 7f).coerceAtMost(70f)
                                scope.launch {
                                    previewBleedAnim.animateTo(
                                        targetValue = previewBleedTarget,
                                        animationSpec = tween(1600, easing = FastOutSlowInEasing)
                                    )
                                }
                            }
                        }
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val creaseX = size.width * 0.5f
                    val impactY = size.height * impactYRatio
                    val endX = if (lineToRight) size.width else 0f

                    // Hinge subtle guideline
                    drawLine(
                        Color.White.copy(alpha = 0.08f),
                        Offset(creaseX, 0f),
                        Offset(creaseX, size.height),
                        strokeWidth = 2f
                    )

                    // Vertical OLED Green Line (top to bottom)
                    drawLine(Color(0x6600FF55), Offset(creaseX, 0f), Offset(creaseX, size.height), strokeWidth = 10f)
                    drawLine(Color(0xFF14FF5F), Offset(creaseX, 0f), Offset(creaseX, size.height), strokeWidth = 3.5f)

                    // Horizontal Green + Pink OLED Lines
                    val offsets = listOf(-8f, -5f, -2f, 0f, 2.5f, 5.5f, 8.5f)
                    val colors = listOf(
                        Color(0xFF00FF5A),
                        Color(0xFFFF1E91),
                        Color(0xFF12FF69),
                        Color(0xFF0C0C0E),
                        Color(0xFF00F550),
                        Color(0xFFFF37C3),
                        Color(0xFF28FF73)
                    )
                    drawLine(Color(0x5500FF64), Offset(creaseX, impactY), Offset(endX, impactY), strokeWidth = 22f)
                    offsets.forEachIndexed { idx, dy ->
                        drawLine(
                            color = colors[idx],
                            start = Offset(creaseX, impactY + dy),
                            end = Offset(endX, impactY + dy),
                            strokeWidth = 2.6f
                        )
                    }

                    // 100% Opaque Solid Black Ink Bleed
                    val bleed = previewBleedAnim.value
                    val rx = 16f * inkScale + bleed
                    val ry = 30f * inkScale + bleed * 1.25f
                    val path = Path()
                    for (i in 0 until 24) {
                        val ang = (i / 24f) * 2.0 * PI
                        val lobe = 1f + 0.18f * sin(ang * 3.0 + 0.4).toFloat() +
                            0.11f * cos(ang * 5.0 - 0.7).toFloat()
                        val px = creaseX + cos(ang).toFloat() * rx * lobe
                        val py = impactY + sin(ang).toFloat() * ry * lobe
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    path.close()
                    drawPath(path, Color(0xFF0C1018), style = Stroke(3f))
                    drawPath(path, Color.Black)
                }

                if (previewBleedTarget > 0f) {
                    Text(
                        "Reset loang",
                        color = NeonCyan,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clickable {
                                previewBleedTarget = 0f
                                scope.launch { previewBleedAnim.snapTo(0f) }
                            }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Settings
        SetupSection("1. Tùy chỉnh vết mực & đường sọc") {
            Text("Vị trí điểm mực trên bản lề: ${(impactYRatio * 100).toInt()}%", fontSize = 12.sp)
            Slider(
                value = impactYRatio,
                onValueChange = { impactYRatio = it },
                valueRange = 0.2f..0.82f
            )

            Text("Độ lớn vết mực ban đầu: ${String.format("%.1fx", inkScale)}", fontSize = 12.sp)
            Slider(
                value = inkScale,
                onValueChange = { inkScale = it },
                valueRange = 0.6f..1.8f
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = lineToRight,
                    onClick = { lineToRight = true },
                    label = { Text("Sọc ngang sang Phải", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = !lineToRight,
                    onClick = { lineToRight = false },
                    label = { Text("Sọc ngang sang Trái", fontSize = 12.sp) }
                )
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
            when (triggerMode) {
                PrankTrigger.SNAP_OPEN -> {
                    Text(
                        "Bật từ màn hình ngoài hoặc khi máy đang gập — chỉ khi bạn MỞ máy ra (>115°) vết mực & sọc mới xuất hiện trên màn hình trong, đóng máy lại sẽ tự ẩn.",
                        fontSize = 12.sp,
                        color = NeonCyan
                    )
                }
                PrankTrigger.FOLD_TRAP -> {
                    Text("Số lần gập mở để kích hoạt: $targetFolds lần", fontSize = 13.sp)
                    Slider(
                        value = targetFolds.toFloat(),
                        onValueChange = { targetFolds = it.toInt() },
                        valueRange = 1f..10f,
                        steps = 8
                    )
                }
                PrankTrigger.DELAYED -> {
                    Text("Độ trễ sau khi bật: $delaySeconds giây", fontSize = 13.sp)
                    Slider(
                        value = delaySeconds.toFloat(),
                        onValueChange = { delaySeconds = it.toInt() },
                        valueRange = 2f..15f,
                        steps = 12
                    )
                }
                PrankTrigger.IMMEDIATE -> {
                    Text("Hiện vết mực & sọc ngay lập tức sau khi bấm nút Bật Overlay.", fontSize = 12.sp, color = NeonCyan)
                }
            }
        }
    }
}

@Composable
private fun TelemetryHeaderCard(
    telemetry: FoldTelemetry,
    onToggleSim: (Boolean) -> Unit,
    onSimulateAngle: (Float) -> Unit,
    onSelectProfile: (DeviceProfile) -> Unit
) {
    var profileMenuOpen by remember { mutableStateOf(false) }

    Surface(
        color = CyberCard,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PhoneAndroid, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Box {
                            Text(
                                "${telemetry.deviceProfile.displayName} ▾",
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.clickable { profileMenuOpen = true }
                            )
                            DropdownMenu(
                                expanded = profileMenuOpen,
                                onDismissRequest = { profileMenuOpen = false }
                            ) {
                                DeviceProfile.entries.forEach { profile ->
                                    DropdownMenuItem(
                                        text = { Text("${profile.displayName} (${profile.innerResHint})") },
                                        onClick = {
                                            onSelectProfile(profile)
                                            profileMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        if (telemetry.hasHardwareHingeSensor) "Cảm biến góc bản lề: Sẵn sàng" else "Không có cảm biến góc (Dùng mô phỏng)",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${String.format("%.1f", telemetry.angleDegrees)}°",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NeonCyan
                    )
                    Text(
                        telemetry.posture.name,
                        fontSize = 11.sp,
                        color = NeonEmerald,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (telemetry.hasHardwareHingeSensor) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Chế độ mô phỏng góc", fontSize = 12.sp)
                    Switch(checked = telemetry.isSimulated, onCheckedChange = onToggleSim)
                }
            }

            if (telemetry.isSimulated) {
                Slider(
                    value = telemetry.angleDegrees,
                    onValueChange = onSimulateAngle,
                    valueRange = 0f..180f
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
