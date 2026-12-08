package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.platform.ai.BuiltInGameSkills
import com.example.platform.ai.GameSkill
import com.example.platform.ai.GameSkillCategory
import com.example.platform.ai.GameSkillState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalStudioColors
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameSkillsSheet(
    skillState: GameSkillState,
    onToggleSkill: (String) -> Unit,
    onApplySkillSet: (Set<String>) -> Unit,
    onSaveCustomSkill: (GameSkill) -> Unit,
    onDeleteCustomSkill: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val studioColors = LocalStudioColors.current

    var expandedPreviewId by remember { mutableStateOf<String?>(null) }
    var editingSkill by remember { mutableStateOf<GameSkill?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(max = 650.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                imageVector = Icons.Default.Extension,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "游戏开发 Skill 扩展",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                editingSkill = GameSkill(
                                    id = "skill_custom_${UUID.randomUUID().toString().take(8)}",
                                    name = "",
                                    shortLabel = "",
                                    summary = "",
                                    category = GameSkillCategory.CUSTOM,
                                    promptInstructions = "",
                                    isBuiltIn = false
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("add_custom_skill_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("新建 Skill", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Text(
                        text = "勾选需要的游戏专业规范（当前已挂载 ${skillState.activeSkills.size} 个），执行 AI Agent 时将自动注入到任意已选模型渠道。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // 1-Tap Skill Combo Presets
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "一键套装:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        BuiltInGameSkills.comboPresets.forEach { combo ->
                            SuggestionChip(
                                onClick = { onApplySkillSet(combo.skillIds) },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                },
                                label = { Text(combo.labelZh, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                        SuggestionChip(
                            onClick = { onApplySkillSet(emptySet()) },
                            label = { Text("全部关闭", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            items(skillState.allSkills, key = { it.id }) { skill ->
                val enabled = skill.id in skillState.enabledIds
                val isPreviewExpanded = expandedPreviewId == skill.id

                Surface(
                    onClick = { onToggleSkill(skill.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (enabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    },
                    border = BorderStroke(
                        width = if (enabled) 1.5.dp else 1.dp,
                        color = if (enabled) MaterialTheme.colorScheme.primary else studioColors.borderSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("game_skill_card_${skill.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (enabled) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = if (enabled) "已启用" else "未启用",
                                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = skill.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = skill.category.labelZh,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = skill.summary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            if (!skill.isBuiltIn) {
                                IconButton(
                                    onClick = { editingSkill = skill },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "编辑自定义 Skill", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onDeleteCustomSkill(skill.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "删除自定义 Skill",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    expandedPreviewId = if (isPreviewExpanded) null else skill.id
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPreviewExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (isPreviewExpanded) "收起 Skill 规范" else "查看 Skill 规范",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        AnimatedVisibility(visible = isPreviewExpanded) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, studioColors.borderSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = skill.promptInstructions,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    val draftTarget = editingSkill
    if (draftTarget != null) {
        CustomSkillEditorDialog(
            initialSkill = draftTarget,
            onSave = { saved ->
                onSaveCustomSkill(saved)
                editingSkill = null
            },
            onDismiss = { editingSkill = null }
        )
    }
}

@Composable
private fun CustomSkillEditorDialog(
    initialSkill: GameSkill,
    onSave: (GameSkill) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initialSkill.id) { mutableStateOf(initialSkill.name) }
    var shortLabel by remember(initialSkill.id) { mutableStateOf(initialSkill.shortLabel) }
    var summary by remember(initialSkill.id) { mutableStateOf(initialSkill.summary) }
    var instructions by remember(initialSkill.id) { mutableStateOf(initialSkill.promptInstructions) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialSkill.name.isBlank()) "新建自定义游戏 Skill" else "编辑自定义 Skill") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Skill 名称") },
                    placeholder = { Text("例如：回合制卡牌规则 / 音游节拍判定") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = shortLabel,
                    onValueChange = { shortLabel = it },
                    label = { Text("快捷标签（2~6字）") },
                    placeholder = { Text("例如：卡牌规则") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("一句话说明") },
                    placeholder = { Text("简要描述该 Skill 会让 AI 遵守什么游戏规范") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text("详细 Skill 规范 / 提示词内容") },
                    placeholder = { Text("写下你希望 AI 遵守的玩法数值、操作手感、代码模块或美术要求...") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim().take(32)
                    val cleanShort = shortLabel.trim().ifBlank { cleanName }.take(10)
                    val cleanSummary = summary.trim().ifBlank { "用户自定义游戏开发 Skill" }.take(80)
                    onSave(
                        initialSkill.copy(
                            name = cleanName,
                            shortLabel = cleanShort,
                            summary = cleanSummary,
                            category = GameSkillCategory.CUSTOM,
                            promptInstructions = instructions.trim().take(2500),
                            isBuiltIn = false
                        )
                    )
                },
                enabled = name.isNotBlank() && instructions.isNotBlank()
            ) {
                Text("保存并启用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
