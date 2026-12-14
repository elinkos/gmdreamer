package com.example.ui.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.GameProject
import com.example.domain.model.TunableParam
import com.example.platform.ai.AgentStepLog
import com.example.platform.ai.AgentStepStatus
import com.example.platform.ai.AgentToolName
import com.example.platform.ai.AiChannelProfile
import com.example.platform.ai.GameSkillState
import com.example.ui.components.SpriteThumbnailCanvas
import com.example.ui.theme.LocalStudioColors
import java.util.Locale

private val agentTaskSuggestions = listOf(
    "用 gui.* 加上触屏技能按钮和血条，并用 sys.save 保存最高分",
    "用 update_tilemap 重新设计一层带平台与尖刺的关卡地形",
    "画一个像素 Boss 精灵，加受击闪白(tint)和 Boss 血条战",
    "把敌人AI或工具函数拆分成独立 .lua 模块并优化手机触屏手感"
)

@Composable
fun AiDirectorTab(
    project: GameProject,
    workspaceState: WorkspaceUiState,
    activeAiChannel: AiChannelProfile,
    gameSkillState: GameSkillState,
    onOpenAiChannelSettings: () -> Unit,
    onOpenGameSkills: () -> Unit,
    onToggleGameSkill: (String) -> Unit,
    onSendInstruction: (String) -> Unit,
    onStopAgent: () -> Unit,
    onParamChange: (String, Double) -> Unit,
    onJumpToPlay: () -> Unit
) {
    var instruction by remember { mutableStateOf("") }
    var paramsExpanded by remember { mutableStateOf(false) }
    val studioColors = LocalStudioColors.current
    val listState = rememberLazyListState()
    val keyboardController = LocalSoftwareKeyboardController.current

    val latestStepCount = workspaceState.chatFeed.lastOrNull()?.agentSteps?.size ?: 0
    LaunchedEffect(workspaceState.chatFeed.size, latestStepCount) {
        if (workspaceState.chatFeed.isNotEmpty()) {
            listState.animateScrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Agent Capabilities Header Banner
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "自主开发 Agent 模式",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "自动拆解步骤 · 绘精灵 · 改源码 · 建地图 · 代码自检",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = onJumpToPlay,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .height(36.dp)
                                    .testTag("agent_top_play_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("试玩", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        Surface(
                            onClick = onOpenAiChannelSettings,
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                            border = BorderStroke(1.dp, studioColors.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("agent_channel_switcher_pill")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Hub,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "当前渠道：${activeAiChannel.name} · ${activeAiChannel.shortStatusText}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "切换渠道",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(
                                        imageVector = Icons.Default.ExpandMore,
                                        contentDescription = "切换 AI 渠道",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        // 1-Tap Game Dev Skills Toggle Strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                onClick = onOpenGameSkills,
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.testTag("agent_skills_manage_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Extension,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Skill(${gameSkillState.activeSkills.size})",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                            gameSkillState.allSkills.forEach { skill ->
                                FilterChip(
                                    selected = skill.id in gameSkillState.enabledIds,
                                    onClick = { onToggleGameSkill(skill.id) },
                                    label = { Text(skill.shortLabel, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier
                                        .height(30.dp)
                                        .testTag("agent_skill_chip_${skill.id}")
                                )
                            }
                        }
                    }
                }
            }

            // Collapsible Live Parameter Tuning Section (keeps focus on Agent conversation)
            if (project.tunableParams.isNotEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, studioColors.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { paramsExpanded = !paramsExpanded }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "手感滑块调参 (${project.tunableParams.size} 项)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Icon(
                                    imageVector = if (paramsExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (paramsExpanded) "收起参数" else "展开参数",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            AnimatedVisibility(visible = paramsExpanded) {
                                Column(
                                    modifier = Modifier.padding(top = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    project.tunableParams.forEach { param ->
                                        TunableParamRow(
                                            param = param,
                                            onValueChange = { onParamChange(param.key, it) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Agent Conversation + Live Tool Execution Feed
            itemsIndexed(workspaceState.chatFeed, key = { _, it -> it.id }) { index, entry ->
                if (entry.isUser) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth(0.88f)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "你",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = entry.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                } else {
                    val precedingPrompt = remember(workspaceState.chatFeed, index) {
                        workspaceState.chatFeed
                            .subList(0, index)
                            .lastOrNull { it.isUser }
                            ?.text
                    }
                    AgentResponseCard(
                        entry = entry,
                        borderColor = studioColors.borderSubtle,
                        onJumpToPlay = onJumpToPlay,
                        retryPrompt = precedingPrompt,
                        canRetry = !workspaceState.isAiBusy,
                        onRetry = { prompt ->
                            keyboardController?.hide()
                            onSendInstruction(prompt)
                        }
                    )
                }
            }
        }

        // Running Agent Status Strip + Stop Button
        AnimatedVisibility(visible = workspaceState.isAiBusy) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = workspaceState.aiStatusMessage ?: "AI Agent 正在执行多步任务...",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onStopAgent,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(34.dp)
                                .testTag("agent_stop_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.StopCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("停止", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        // Quick Agent Task Presets + Bottom Composer
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, studioColors.borderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    agentTaskSuggestions.forEach { tip ->
                        SuggestionChip(
                            onClick = { instruction = tip },
                            label = { Text(tip, maxLines = 1) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = instruction,
                        onValueChange = { instruction = it },
                        placeholder = { Text("给 Agent 下达开发任务，如：画个 Boss 并加关卡...") },
                        maxLines = 3,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_refine_input")
                    )

                    Button(
                        onClick = {
                            val text = instruction
                            instruction = ""
                            keyboardController?.hide()
                            onSendInstruction(text)
                        },
                        enabled = instruction.isNotBlank() && !workspaceState.isAiBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("ai_refine_send_button")
                    ) {
                        if (workspaceState.isAiBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "发送给 Agent 执行"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentResponseCard(
    entry: AiChatEntry,
    borderColor: androidx.compose.ui.graphics.Color,
    onJumpToPlay: () -> Unit,
    retryPrompt: String? = null,
    canRetry: Boolean = true,
    onRetry: (String) -> Unit = {}
) {
    val containerColor = if (entry.isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val textColor = if (entry.isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = if (!entry.isError) BorderStroke(1.dp, borderColor) else null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("agent_card_${entry.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = if (entry.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (entry.isRunning) "PocketForge Agent 执行中..." else "PocketForge Agent",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (entry.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
                if (entry.agentSteps.isNotEmpty()) {
                    Text(
                        text = "${entry.agentSteps.size} 步工具调用",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Live Tool Execution Timeline
            if (entry.agentSteps.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    entry.agentSteps.forEach { step ->
                        AgentStepRow(step = step, borderColor = borderColor)
                    }
                }
            }

            // Final summary or live status text
            if (entry.text.isNotBlank()) {
                Text(
                    text = entry.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor
                )
            }

            // Direct Play CTA once Agent finishes modifying the game
            if (entry.showPlayCta && !entry.isRunning) {
                Button(
                    onClick = onJumpToPlay,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("agent_done_play_button")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("立即试玩验证")
                }
            }

            // One-tap Retry CTA when an Agent request fails so mobile users don't have to retype
            if (entry.isError && !entry.isRunning && !retryPrompt.isNullOrBlank()) {
                FilledTonalButton(
                    onClick = { onRetry(retryPrompt) },
                    enabled = canRetry,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("agent_retry_button_${entry.id}")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("一键重试上次指令")
                }
            }
        }
    }
}

@Composable
private fun AgentStepRow(
    step: AgentStepLog,
    borderColor: androidx.compose.ui.graphics.Color
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Tool status icon
            Box(
                modifier = Modifier.padding(top = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                when (step.status) {
                    AgentStepStatus.RUNNING -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    AgentStepStatus.SUCCEEDED -> Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "成功",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    AgentStepStatus.WARNING -> Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = "提示",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    AgentStepStatus.FAILED -> Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = "需修复",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = toolIcon(step.tool),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "步骤 ${step.stepNumber} · ${step.tool.labelZh}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (step.thought.isNotBlank()) {
                    Text(
                        text = step.thought,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = step.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = when (step.status) {
                        AgentStepStatus.FAILED -> MaterialTheme.colorScheme.error
                        AgentStepStatus.WARNING -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.primary
                    }
                )
            }

            // Inline pixel sprite preview when Agent draws a new sprite!
            if (step.previewSprite != null) {
                SpriteThumbnailCanvas(
                    sprite = step.previewSprite,
                    modifier = Modifier.size(44.dp)
                )
            }
        }
    }
}

private fun toolIcon(tool: AgentToolName): ImageVector = when (tool) {
    AgentToolName.INSPECT_PROJECT -> Icons.Default.Search
    AgentToolName.UPDATE_META -> Icons.Default.Settings
    AgentToolName.CREATE_SPRITE -> Icons.Default.Brush
    AgentToolName.DELETE_SPRITE -> Icons.Default.DeleteOutline
    AgentToolName.UPDATE_PARAMS -> Icons.Default.Tune
    AgentToolName.UPDATE_SCENE -> Icons.Default.Layers
    AgentToolName.UPDATE_TILEMAP -> Icons.Default.GridOn
    AgentToolName.WRITE_SHADER -> Icons.Default.AutoFixHigh
    AgentToolName.WRITE_CODE -> Icons.Default.Code
    AgentToolName.WRITE_LUA_MODULE -> Icons.Default.Code
    AgentToolName.DELETE_LUA_MODULE -> Icons.Default.DeleteOutline
    AgentToolName.VERIFY_CODE -> Icons.Default.Verified
    AgentToolName.FINISH -> Icons.Default.CheckCircle
}

@Composable
private fun TunableParamRow(
    param: TunableParam,
    onValueChange: (Double) -> Unit
) {
    val formattedVal = if (param.step >= 1.0) {
        param.value.toInt().toString()
    } else {
        String.format(Locale.US, "%.2f", param.value)
    }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = param.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = formattedVal,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = param.value.toFloat().coerceIn(
                param.min.toFloat(),
                param.max.toFloat().coerceAtLeast(param.min.toFloat() + 0.01f)
            ),
            onValueChange = { raw ->
                val step = if (param.step > 0.0) param.step else 1.0
                val snapped = kotlin.math.round(raw / step) * step
                onValueChange(snapped.coerceIn(param.min, param.max))
            },
            valueRange = param.min.toFloat()..param.max.toFloat().coerceAtLeast(param.min.toFloat() + 0.01f)
        )
    }
}
