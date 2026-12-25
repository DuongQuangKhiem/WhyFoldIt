package com.whyfoldit.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CrisisAlert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whyfoldit.app.sensor.DeviceProfile
import com.whyfoldit.app.sensor.FoldTelemetry
import com.whyfoldit.app.ui.theme.CyberCard
import com.whyfoldit.app.ui.theme.NeonAmber
import com.whyfoldit.app.ui.theme.NeonCyan
import com.whyfoldit.app.ui.theme.NeonEmerald
import com.whyfoldit.app.ui.theme.NeonPink
import com.whyfoldit.app.ui.theme.NeonViolet

enum class AppMode {
    HOME,
    BROKEN_SCREEN,
    ACCORDION,
    PEACOCK,
    BOMB_DEFUSAL,
    EYE_RULER
}

private data class ModeCardData(
    val mode: AppMode,
    val title: String,
    val subtitle: String,
    val desc: String,
    val icon: ImageVector,
    val accent: Color
)

@Composable
fun HomeScreen(
    telemetry: FoldTelemetry,
    onSelectMode: (AppMode) -> Unit,
    onToggleSim: (Boolean) -> Unit,
    onSimulateAngle: (Float) -> Unit,
    onSelectProfile: (DeviceProfile) -> Unit
) {
    val cards = remember {
        listOf(
            ModeCardData(
                AppMode.BROKEN_SCREEN,
                "Vỡ Màn Hình & Chảy Mực",
                "碎屏与漏液 · Troll bạn bè cực gắt",
                "Giả lập gãy tấm nền UTG, loang mực đen & sọc xanh ngay trục bản lề khi mở máy.",
                Icons.Default.BrokenImage,
                NeonPink
            ),
            ModeCardData(
                AppMode.ACCORDION,
                "Đàn Accordion Gập",
                "折叠手风琴 · Kéo hơi bằng bản lề",
                "Gập ra mở vào để kéo hơi đàn và bấm hợp âm phát nhạc theo thời gian thực.",
                Icons.Default.MusicNote,
                NeonAmber
            ),
            ModeCardData(
                AppMode.PEACOCK,
                "Khổng Tước Xòe Đuôi",
                "孔雀开屏 · Hiệu ứng mở màn 180°",
                "Lông công rực rỡ xòe ra theo góc mở của màn hình gập.",
                Icons.Default.Palette,
                NeonEmerald
            ),
            ModeCardData(
                AppMode.BOMB_DEFUSAL,
                "Gỡ Bom Gập",
                "折叠拆弹 · Cân bằng tay & góc bản lề",
                "Giữ đúng góc mục tiêu trong vùng xanh, tránh rung tay trước khi hết giờ.",
                Icons.Default.CrisisAlert,
                NeonViolet
            ),
            ModeCardData(
                AppMode.EYE_RULER,
                "Đôi Mắt Là Thước Đo",
                "我的眼睛就是尺 · Đo góc bằng cảm giác",
                "Thử tài gập màn hình trúng góc ngẫu nhiên mà không nhìn số đo.",
                Icons.Default.Straighten,
                NeonCyan
            )
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isWideInnerScreen = maxWidth >= 600.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            // Header
            Text(
                "WhyFoldIt · 你折它干嘛",
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Text(
                "Bản Android Foldable tối ưu cho Vivo X Fold 5/6 & Galaxy Z Fold 6/7/8",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(14.dp))

            // Telemetry & Device Card
            TelemetryCard(
                telemetry = telemetry,
                onToggleSim = onToggleSim,
                onSimulateAngle = onSimulateAngle,
                onSelectProfile = onSelectProfile
            )

            Spacer(Modifier.height(16.dp))

            if (isWideInnerScreen) {
                // Adaptive 2-column grid for unfolded inner screens
                cards.chunked(2).forEach { rowCards ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowCards.forEach { card ->
                            ModeCard(
                                data = card,
                                modifier = Modifier.weight(1f),
                                onClick = { onSelectMode(card.mode) }
                            )
                        }
                        if (rowCards.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            } else {
                // Single column for cover screen
                cards.forEach { card ->
                    ModeCard(
                        data = card,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelectMode(card.mode) }
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun TelemetryCard(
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
                        "Sensor: ${if (telemetry.hasHardwareHingeSensor) "Hardware TYPE_HINGE_ANGLE" else "Không có cảm biến góc (Dùng mô phỏng)"}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${String.format("%.1f", telemetry.angleDegrees)}°",
                        fontSize = 24.sp,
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
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Chế độ mô phỏng (Test trên màn ngoài)", fontSize = 12.sp)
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
private fun ModeCard(
    data: ModeCardData,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = CyberCard,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(data.accent.copy(alpha = 0.16f), Color.Transparent)
                    )
                )
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(data.accent.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(data.icon, contentDescription = null, tint = data.accent, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(data.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                Text(data.subtitle, fontSize = 12.sp, color = data.accent, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text(data.desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 16.sp)
            }
        }
    }
}
