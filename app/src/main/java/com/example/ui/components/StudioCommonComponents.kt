package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.EngineType
import com.example.domain.model.GameProject
import com.example.domain.model.PixelSprite
import com.example.platform.preferences.StudioThemeMode
import com.example.ui.theme.LocalStudioColors

@Composable
fun SpriteThumbnailCanvas(
    sprite: PixelSprite,
    modifier: Modifier = Modifier
) {
    val studioColors = LocalStudioColors.current
    val parsedPalette = sprite.palette.map { parseHexColorSafe(it) }

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (studioColors.isDark) Color(0xFF0B1120) else Color(0xFFE2E8F0))
            .border(1.dp, studioColors.borderSubtle, RoundedCornerShape(8.dp))
    ) {
        val gridSize = sprite.size.toInt().coerceIn(8, 32)
        val cellW = size.width / gridSize
        val cellH = size.height / gridSize
        for (y in 0 until minOf(gridSize, sprite.rows.size)) {
            val row = sprite.rows[y]
            for (x in 0 until minOf(gridSize, row.length)) {
                val ch = row[x]
                if (ch in 'A'..'Z') {
                    val idx = ch - 'A'
                    if (idx in parsedPalette.indices) {
                        drawRect(
                            color = parsedPalette[idx],
                            topLeft = Offset(x * cellW, y * cellH),
                            size = Size(cellW + 0.5f, cellH + 0.5f)
                        )
                    }
                }
            }
        }
    }
}

fun parseHexColorSafe(hex: String): Color {
    return try {
        val clean = hex.trim().removePrefix("#")
        val value = clean.toLong(16)
        when (clean.length) {
            6 -> Color(0xFF000000 or value)
            8 -> Color(value)
            else -> Color(0xFF38BDF8)
        }
    } catch (_: Exception) {
        Color(0xFF38BDF8)
    }
}

@Composable
fun ThemeSwitchButton(
    currentTheme: StudioThemeMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, LocalStudioColors.current.borderSubtle),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag("theme_switch_button")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Palette,
                contentDescription = "切换界面主题",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = currentTheme.labelZh,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemePickerSheet(
    currentTheme: StudioThemeMode,
    onSelectTheme: (StudioThemeMode) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "选择工作台视觉主题",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "默认「明晰工作室」在户外强光与手机屏下拥有最高文字对比度。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            StudioThemeMode.entries.forEach { mode ->
                val isSelected = mode == currentTheme
                val previewDots = when (mode) {
                    StudioThemeMode.CRISP_LIGHT -> listOf(Color(0xFFF8FAFC), Color(0xFF1D4ED8), Color(0xFF0F172A))
                    StudioThemeMode.GEEK_DARK -> listOf(Color(0xFF0D1117), Color(0xFF10B981), Color(0xFFF0F6FC))
                    StudioThemeMode.MIDNIGHT_BLUE -> listOf(Color(0xFF0B1120), Color(0xFF38BDF8), Color(0xFFF59E0B))
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else LocalStudioColors.current.borderSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            onSelectTheme(mode)
                            onDismiss()
                        }
                        .testTag("theme_option_${mode.wireValue}")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            previewDots.forEach { dotColor ->
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                        .border(1.dp, Color.Gray.copy(alpha = 0.4f), CircleShape)
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.labelZh,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = mode.subtitleZh,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "已选中",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportProjectSheet(
    project: GameProject,
    onSaveZipToDevice: () -> Unit,
    onShareZip: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.FolderZip,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "导出游戏与桌面工程包",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = project.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val isDefold = project.resolvedEngineType == EngineType.DEFOLD_2D
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, LocalStudioColors.current.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isDefold) "桌面版 Defold 工程 ZIP 包含以下完整文件：" else "ZIP 压缩包内包含以下完整产物：",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (isDefold) {
                        ExportBullet("game.project + input/game.input_binding", "官方工程配置、分辨率、物理重力与键盘/触摸映射")
                        ExportBullet("main/main.collection + main/game.script", "完整 Game Object 集合、工厂组件与官方 Lua 5.1 脚本")
                        ExportBullet("main/prototypes/*.go + main/level.tilemap", "精灵工厂原型与 1-based 瓦片地图 + tiles.tilesource")
                        ExportBullet("assets/sprites.atlas + *.png + sfx_*.wav", "${project.sprites.size} 张透明像素图与真实 PCM WAV 音效文件")
                        ExportBullet("materials/screen.fp/.vp/.material", "硬件着色器与材质定义，亦可再次导入回手机端继续编辑")
                    } else {
                        ExportBullet("index.html + game.js", "独立 HTML5 网页游戏与完整可读源码")
                        ExportBullet("assets/*.png (${project.sprites.size} 个)", "透明 PNG 像素精灵资源文件")
                        ExportBullet("启动游戏(Windows).bat", "在 Windows 电脑双击直接以独立无框桌面窗口运行")
                        ExportBullet("desktop/ Electron 工程", "含 package.json 与 build-exe.bat，可一键打包独立 .exe")
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Computer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (isDefold) {
                            "解压后用官方桌面版 Defold Editor 打开 game.project，按 Ctrl+B 即可直接编译运行（方向键/WASD + 空格/Z/X + 鼠标点击）。"
                        } else {
                            "桌面键盘映射已就绪：方向键/WASD 移动，空格/Z=A键，X=B键，Enter=Start。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onShareZip,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("export_share_zip_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("发送 / 分享")
                }

                Button(
                    onClick = onSaveZipToDevice,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("export_save_zip_button")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("保存 ZIP 到本地")
                }
            }
        }
    }
}

@Composable
private fun ExportBullet(title: String, desc: String) {
    Column {
        Text(
            text = "• $title",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "  $desc",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
