package com.example.ui.studio

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.example.domain.model.GameOrientation
import com.example.domain.model.GameProject
import com.example.domain.model.PixelSprite
import com.example.domain.model.Scene2DData
import com.example.domain.runtime.ShaderPreset
import com.example.platform.ai.AiChannelProfile
import com.example.platform.ai.GameSkillState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioWorkspaceScreen(
    project: GameProject,
    workspaceState: WorkspaceUiState,
    activeAiChannel: AiChannelProfile,
    gameSkillState: GameSkillState,
    onBack: () -> Unit,
    onSelectTab: (StudioTab) -> Unit,
    onOpenThemePicker: () -> Unit,
    onOpenAiChannelSettings: () -> Unit,
    onOpenGameSkills: () -> Unit,
    onToggleGameSkill: (String) -> Unit,
    onOpenExport: () -> Unit,
    onClearBanner: () -> Unit,
    onUpdateTitleAndOrientation: (String, GameOrientation) -> Unit,
    onSendAiInstruction: (String) -> Unit,
    onStopAgent: () -> Unit,
    onParamChange: (String, Double) -> Unit,
    onUpdateScene2D: (Scene2DData, Boolean) -> Unit,
    onApplyShaderPreset: (ShaderPreset) -> Unit,
    onRestartRuntime: () -> Unit,
    onRuntimeLog: (String, String) -> Unit,
    onFixRuntimeErrorWithAi: (String) -> Unit,
    onGenerateSpriteWithAi: (String) -> Unit,
    onSelectSprite: (String) -> Unit,
    onAddPresetSprite: (PixelSprite) -> Unit,
    onImportSpriteFromGallery: () -> Unit,
    onUpdateSprite: (PixelSprite) -> Unit,
    onDeleteSprite: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onShaderCodeChange: (String) -> Unit,
    onAddLuaModule: (String) -> String?,
    onUpdateLuaModule: (String, String) -> Unit,
    onDeleteLuaModule: (String) -> Unit,
    onUndoCode: () -> Unit,
    onRedoCode: () -> Unit,
    onSaveCode: () -> Unit
) {
    var showEditMetaDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var isPlayFullscreen by remember { mutableStateOf(false) }
    var activeCodeFileSlot by remember(project.id) { mutableStateOf(CodeFileSlot.MAIN_SCRIPT) }
    val hideChromeForFullscreen = isPlayFullscreen && workspaceState.activeTab == StudioTab.PLAY

    BackHandler(enabled = !hideChromeForFullscreen, onBack = onBack)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                if (!hideChromeForFullscreen) {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        navigationIcon = {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("workspace_back_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回项目列表")
                            }
                        },
                        title = {
                            Surface(
                                onClick = { showEditMetaDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                color = androidx.compose.ui.graphics.Color.Transparent
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(end = 4.dp, top = 4.dp, bottom = 4.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = project.resolvedEngineType.shortBadge,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = project.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = onOpenAiChannelSettings,
                                modifier = Modifier.testTag("workspace_ai_channel_button")
                            ) {
                                Icon(
                                    Icons.Default.Hub,
                                    contentDescription = "AI 渠道与模型配置",
                                    tint = if (activeAiChannel.isConfigured) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            if (useRail) {
                                IconButton(
                                    onClick = onOpenThemePicker,
                                    modifier = Modifier.testTag("workspace_theme_button")
                                ) {
                                    Icon(Icons.Default.Palette, contentDescription = "切换主题")
                                }
                                IconButton(
                                    onClick = onOpenExport,
                                    modifier = Modifier.testTag("workspace_export_button")
                                ) {
                                    Icon(Icons.Default.FolderZip, contentDescription = "导出工程包", tint = MaterialTheme.colorScheme.primary)
                                }
                            } else {
                                Box {
                                    IconButton(
                                        onClick = { showOverflowMenu = true },
                                        modifier = Modifier.testTag("workspace_more_button")
                                    ) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "更多操作")
                                    }
                                    DropdownMenu(
                                        expanded = showOverflowMenu,
                                        onDismissRequest = { showOverflowMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("编辑名称与方向") },
                                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                            onClick = {
                                                showOverflowMenu = false
                                                showEditMetaDialog = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("AI 技能与提示词") },
                                            leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null) },
                                            onClick = {
                                                showOverflowMenu = false
                                                onOpenGameSkills()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("切换主题") },
                                            leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                                            onClick = {
                                                showOverflowMenu = false
                                                onOpenThemePicker()
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("导出工程包") },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.FolderZip,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                onOpenExport()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            },
            bottomBar = {
                if (!useRail && !hideChromeForFullscreen) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        StudioTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = workspaceState.activeTab == tab,
                                onClick = {
                                    if (tab != StudioTab.PLAY) isPlayFullscreen = false
                                    onSelectTab(tab)
                                },
                                icon = { Icon(tabIcon(tab), contentDescription = tab.labelZh) },
                                label = { Text(tab.labelZh, maxLines = 1) },
                                modifier = Modifier.testTag("tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        StudioTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = workspaceState.activeTab == tab,
                                onClick = { onSelectTab(tab) },
                                icon = { Icon(tabIcon(tab), contentDescription = tab.labelZh) },
                                label = { Text(tab.labelZh) }
                            )
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    val bannerText = workspaceState.bannerMessage ?: workspaceState.saveError
                    AnimatedVisibility(visible = bannerText != null) {
                        val isErr = workspaceState.saveError != null
                        Surface(
                            color = if (isErr) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = bannerText.orEmpty(),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onClearBanner) { Text("知道了") }
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (workspaceState.activeTab) {
                            StudioTab.AI_DIRECTOR -> AiDirectorTab(
                                project = project,
                                workspaceState = workspaceState,
                                activeAiChannel = activeAiChannel,
                                gameSkillState = gameSkillState,
                                onOpenAiChannelSettings = onOpenAiChannelSettings,
                                onOpenGameSkills = onOpenGameSkills,
                                onToggleGameSkill = onToggleGameSkill,
                                onSendInstruction = onSendAiInstruction,
                                onStopAgent = onStopAgent,
                                onParamChange = onParamChange,
                                onJumpToPlay = { onSelectTab(StudioTab.PLAY) }
                            )
                            StudioTab.SCENE_EDITOR -> SceneEditorTab(
                                project = project,
                                onUpdateScene = onUpdateScene2D,
                                onApplyShaderPreset = onApplyShaderPreset,
                                onOpenShaderInCode = {
                                    activeCodeFileSlot = CodeFileSlot.SHADER
                                    onSelectTab(StudioTab.CODE_LITE)
                                },
                                onAskAiForShader = { prompt ->
                                    onSelectTab(StudioTab.AI_DIRECTOR)
                                    onSendAiInstruction(prompt)
                                },
                                onJumpToPlay = { onSelectTab(StudioTab.PLAY) }
                            )
                            StudioTab.PLAY -> PlayTab(
                                project = project,
                                workspaceState = workspaceState,
                                onRestart = onRestartRuntime,
                                onLog = onRuntimeLog,
                                onAskAiToFixError = onFixRuntimeErrorWithAi,
                                onParamChange = onParamChange,
                                onFullscreenChange = { isPlayFullscreen = it }
                            )
                            StudioTab.SPRITE_LAB -> SpriteLabTab(
                                project = project,
                                workspaceState = workspaceState,
                                onGenerateSpriteWithAi = onGenerateSpriteWithAi,
                                onImportSpriteFromGallery = onImportSpriteFromGallery,
                                onSelectSprite = onSelectSprite,
                                onAddPresetSprite = onAddPresetSprite,
                                onUpdateSprite = onUpdateSprite,
                                onDeleteSprite = onDeleteSprite,
                                onShowMessage = { onClearBanner() }
                            )
                            StudioTab.CODE_LITE -> CodeLiteTab(
                                project = project,
                                activeFileSlot = activeCodeFileSlot,
                                onSelectFileSlot = { activeCodeFileSlot = it },
                                canUndo = workspaceState.undoStack.isNotEmpty(),
                                canRedo = workspaceState.redoStack.isNotEmpty(),
                                isSaving = workspaceState.isSaving,
                                onCodeChange = onCodeChange,
                                onShaderCodeChange = onShaderCodeChange,
                                onAddLuaModule = onAddLuaModule,
                                onUpdateLuaModule = onUpdateLuaModule,
                                onDeleteLuaModule = onDeleteLuaModule,
                                onUndo = onUndoCode,
                                onRedo = onRedoCode,
                                onSaveAndPlay = {
                                    onSaveCode()
                                    onSelectTab(StudioTab.PLAY)
                                },
                                onAskAgentToFix = onFixRuntimeErrorWithAi,
                                onAskAiToEditCode = { prompt ->
                                    onSelectTab(StudioTab.AI_DIRECTOR)
                                    onSendAiInstruction(prompt)
                                },
                                onCopied = {}
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditMetaDialog) {
        var draftTitle by remember(project.title) { mutableStateOf(project.title) }
        var draftOrientation by remember(project.orientation) { mutableStateOf(project.gameOrientation) }

        AlertDialog(
            onDismissRequest = { showEditMetaDialog = false },
            title = { Text("编辑项目信息") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = draftTitle,
                        onValueChange = { draftTitle = it },
                        label = { Text("游戏名称") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GameOrientation.entries.forEach { ori ->
                            FilterChip(
                                selected = draftOrientation == ori,
                                onClick = { draftOrientation = ori },
                                label = { Text(ori.labelZh) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateTitleAndOrientation(draftTitle, draftOrientation)
                    showEditMetaDialog = false
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showEditMetaDialog = false }) { Text("取消") }
            }
        )
    }
}

private fun tabIcon(tab: StudioTab) = when (tab) {
    StudioTab.AI_DIRECTOR -> Icons.Default.AutoAwesome
    StudioTab.SCENE_EDITOR -> Icons.Default.AccountTree
    StudioTab.PLAY -> Icons.Default.PlayArrow
    StudioTab.SPRITE_LAB -> Icons.Default.Brush
    StudioTab.CODE_LITE -> Icons.Default.Code
}
