package com.example

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.domain.model.GameProject
import com.example.platform.ai.AiChannelProfile
import com.example.platform.ai.AiChannelState
import com.example.platform.ai.ExternalAiClient
import com.example.platform.ai.FirebaseGameAiService
import com.example.platform.ai.GameSkillState
import com.example.platform.export.AndroidExporter
import com.example.platform.firebase.FirestoreProjectRepository
import com.example.platform.firebase.attemptAutoSignIn
import com.example.platform.firebase.authStateFlow
import com.example.platform.firebase.configureAppCheck
import com.example.platform.firebase.getFirebaseAuthOrNull
import com.example.platform.firebase.signOutUser
import com.example.platform.local.GUEST_USER_ID
import com.example.platform.local.LocalProjectRepository
import com.example.platform.preferences.AiChannelPreferences
import com.example.platform.preferences.GameSkillPreferences
import com.example.platform.preferences.StudioThemeMode
import com.example.platform.preferences.ThemePreferences
import com.example.ui.auth.AuthScreen
import com.example.ui.components.AiChannelSettingsSheet
import com.example.ui.components.ExportProjectSheet
import com.example.ui.components.GameSkillsSheet
import com.example.ui.components.ThemePickerSheet
import com.example.ui.hub.ProjectsHubScreen
import com.example.ui.studio.StudioViewModel
import com.example.ui.studio.StudioWorkspaceScreen
import com.example.ui.theme.PocketForgeTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Step 1: Configure App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            PocketForgeRoot()
        }
    }
}

@Composable
fun PocketForgeRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val themePrefs = remember(context) { ThemePreferences(context.applicationContext) }
    val aiChannelPrefs = remember(context) { AiChannelPreferences(context.applicationContext) }
    val gameSkillPrefs = remember(context) { GameSkillPreferences(context.applicationContext) }
    val externalAiClient = remember { ExternalAiClient() }
    val currentTheme by themePrefs.themeMode.collectAsStateWithLifecycle(
        initialValue = StudioThemeMode.CRISP_LIGHT
    )
    val aiChannelState by aiChannelPrefs.channelState.collectAsStateWithLifecycle(
        initialValue = AiChannelState()
    )
    val gameSkillState by gameSkillPrefs.skillState.collectAsStateWithLifecycle(
        initialValue = GameSkillState()
    )
    var showThemePicker by remember { mutableStateOf(false) }
    var showAiChannelSheet by remember { mutableStateOf(false) }
    var showGameSkillsSheet by remember { mutableStateOf(false) }
    var showAuthScreen by remember { mutableStateOf(false) }

    val credentialManager = remember(context) { CredentialManager.create(context) }
    val localRepo = remember(context) { LocalProjectRepository(context.applicationContext) }

    val auth = remember(context) { getFirebaseAuthOrNull(context) }
    val currentUser by remember(auth) {
        auth?.authStateFlow() ?: flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = auth?.currentUser)

    // Non-blocking silent sign-in attempt on startup for returning Google users
    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = {},
            onUnauthenticated = {},
            scope = scope
        )
    }

    // Automatically migrate any user-created/edited local guest projects once signed in
    LaunchedEffect(currentUser?.uid) {
        val uid = currentUser?.uid ?: return@LaunchedEffect
        showAuthScreen = false
        val pending = localRepo.getCustomProjectsForMigration()
        if (pending.isNotEmpty()) {
            val dbId = context.applicationContext.getString(R.string.firestore_database_id)
            val cloudRepo = FirestoreProjectRepository(FirebaseFirestore.getInstance(dbId))
            val migratedIds = mutableSetOf<String>()
            for (proj in pending) {
                val res = cloudRepo.createProject(proj.copy(id = "", userId = uid))
                if (res.isSuccess) {
                    migratedIds.add(proj.id)
                }
            }
            if (migratedIds.isNotEmpty()) {
                localRepo.removeMigratedProjects(migratedIds)
                Toast.makeText(
                    context,
                    "已将 ${migratedIds.size} 个本地项目同步到你的云端账号",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    PocketForgeTheme(themeMode = currentTheme) {
        val user = currentUser
        if (showAuthScreen && user == null) {
            AuthScreen(
                currentTheme = currentTheme,
                onOpenThemePicker = { showThemePicker = true },
                onAuthSuccess = { showAuthScreen = false },
                onContinueWithoutLogin = { showAuthScreen = false }
            )
        } else {
            val effectiveUid = user?.uid ?: GUEST_USER_ID
            val isGuestMode = user == null
            key(effectiveUid) {
                StudioApp(
                    currentUserId = effectiveUid,
                    isGuestMode = isGuestMode,
                    userEmail = user?.email,
                    localRepo = localRepo,
                    aiChannelPrefs = aiChannelPrefs,
                    gameSkillPrefs = gameSkillPrefs,
                    externalAiClient = externalAiClient,
                    activeAiChannel = aiChannelState.activeChannel,
                    gameSkillState = gameSkillState,
                    currentTheme = currentTheme,
                    onOpenThemePicker = { showThemePicker = true },
                    onOpenAiChannelSettings = { showAiChannelSheet = true },
                    onOpenGameSkills = { showGameSkillsSheet = true },
                    onToggleGameSkill = { skillId ->
                        scope.launch { gameSkillPrefs.toggleSkill(skillId) }
                    },
                    onOpenSignIn = { showAuthScreen = true }
                )
            }
        }

        if (showThemePicker) {
            ThemePickerSheet(
                currentTheme = currentTheme,
                onSelectTheme = { mode ->
                    scope.launch { themePrefs.setThemeMode(mode) }
                },
                onDismiss = { showThemePicker = false }
            )
        }

        if (showAiChannelSheet) {
            AiChannelSettingsSheet(
                channelState = aiChannelState,
                externalClient = externalAiClient,
                onSelectChannel = { id ->
                    scope.launch {
                        aiChannelPrefs.setActiveChannel(id)
                        val picked = aiChannelState.allChannels.firstOrNull { it.id == id }
                        if (picked != null) {
                            Toast.makeText(context, "已切换 AI 渠道：${picked.name}", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onSaveChannel = { profile ->
                    scope.launch {
                        aiChannelPrefs.upsertChannel(profile, activate = true)
                        Toast.makeText(context, "已保存并启用渠道：${profile.name}", Toast.LENGTH_SHORT).show()
                    }
                },
                onDeleteChannel = { id ->
                    scope.launch {
                        aiChannelPrefs.deleteChannel(id)
                        Toast.makeText(context, "已移除该自定义 AI 渠道", Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { showAiChannelSheet = false }
            )
        }

        if (showGameSkillsSheet) {
            GameSkillsSheet(
                skillState = gameSkillState,
                onToggleSkill = { skillId ->
                    scope.launch { gameSkillPrefs.toggleSkill(skillId) }
                },
                onApplySkillSet = { ids ->
                    scope.launch {
                        gameSkillPrefs.setEnabledSkills(ids)
                        val msg = if (ids.isEmpty()) "已关闭全部游戏 Skill" else "已挂载 ${ids.size} 个游戏开发 Skill"
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
                onSaveCustomSkill = { skill ->
                    scope.launch {
                        gameSkillPrefs.upsertCustomSkill(skill, autoEnable = true)
                        Toast.makeText(context, "已保存并启用自定义 Skill：${skill.name}", Toast.LENGTH_SHORT).show()
                    }
                },
                onDeleteCustomSkill = { id ->
                    scope.launch {
                        gameSkillPrefs.deleteCustomSkill(id)
                        Toast.makeText(context, "已删除自定义 Skill", Toast.LENGTH_SHORT).show()
                    }
                },
                onDismiss = { showGameSkillsSheet = false }
            )
        }
    }
}

@Composable
private fun StudioApp(
    currentUserId: String,
    isGuestMode: Boolean,
    userEmail: String?,
    localRepo: LocalProjectRepository,
    aiChannelPrefs: AiChannelPreferences,
    gameSkillPrefs: GameSkillPreferences,
    externalAiClient: ExternalAiClient,
    activeAiChannel: AiChannelProfile,
    gameSkillState: GameSkillState,
    currentTheme: StudioThemeMode,
    onOpenThemePicker: () -> Unit,
    onOpenAiChannelSettings: () -> Unit,
    onOpenGameSkills: () -> Unit,
    onToggleGameSkill: (String) -> Unit,
    onOpenSignIn: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val exporter = remember(context) { AndroidExporter(context.applicationContext) }

    val studioViewModel: StudioViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val repo = if (isGuestMode) {
                    localRepo
                } else {
                    val dbId = app.getString(R.string.firestore_database_id)
                    FirestoreProjectRepository(FirebaseFirestore.getInstance(dbId))
                }
                StudioViewModel(
                    repository = repo,
                    aiService = FirebaseGameAiService(
                        activeChannelProvider = { aiChannelPrefs.currentActiveChannel() },
                        activeSkillsProvider = { gameSkillPrefs.currentActiveSkills() },
                        externalClient = externalAiClient
                    ),
                    currentUserId = currentUserId,
                    isCloudMode = !isGuestMode
                )
            }
        }
    )

    val projectsState by studioViewModel.projectsState.collectAsStateWithLifecycle()
    val workspaceState by studioViewModel.workspace.collectAsStateWithLifecycle()

    var exportTargetProject by remember { mutableStateOf<GameProject?>(null) }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { destinationUri ->
        val project = exportTargetProject
        if (destinationUri != null && project != null) {
            scope.launch {
                val res = exporter.writeProjectZipToUri(project, destinationUri)
                Toast.makeText(
                    context,
                    if (res.isSuccess) "已导出 Defold 2D ZIP 工程包！" else "导出失败：${res.exceptionOrNull()?.message}",
                    Toast.LENGTH_LONG
                ).show()
                exportTargetProject = null
            }
        }
    }

    val openDefoldZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { sourceUri ->
        if (sourceUri != null) {
            scope.launch {
                val res = exporter.importDefoldZipFromUri(sourceUri, currentUserId)
                res.onSuccess { report ->
                    studioViewModel.importDefoldProject(report)
                    Toast.makeText(context, report.summaryZh, Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    Toast.makeText(context, "导入失败：${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val pickSpriteMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { imageUri ->
        if (imageUri != null) {
            scope.launch {
                val res = exporter.importSpriteFromImageUri(imageUri)
                res.onSuccess { sprite ->
                    studioViewModel.addImportedSprite(sprite)
                    Toast.makeText(context, "已导入精灵「${sprite.name}」并自动抠除纯色背景", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, "图片导入失败：${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val activeProject = workspaceState.activeProject
    if (activeProject == null) {
        ProjectsHubScreen(
            projectsState = projectsState,
            workspaceState = workspaceState,
            currentTheme = currentTheme,
            activeAiChannel = activeAiChannel,
            gameSkillState = gameSkillState,
            isGuestMode = isGuestMode,
            userEmail = userEmail,
            onOpenThemePicker = onOpenThemePicker,
            onOpenAiChannelSettings = onOpenAiChannelSettings,
            onOpenGameSkills = onOpenGameSkills,
            onToggleGameSkill = onToggleGameSkill,
            onOpenSignIn = onOpenSignIn,
            onSignOut = {
                signOutUser(credentialManager, scope)
            },
            onCreateWithAi = studioViewModel::createGameWithAi,
            onCreateFromTemplate = { factory ->
                studioViewModel.createFromTemplate(factory, openOnPlay = false)
            },
            onImportDefoldZip = {
                openDefoldZipLauncher.launch(
                    arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                )
            },
            onOpenProject = studioViewModel::openProject,
            onExportProject = { exportTargetProject = it },
            onDeleteProject = studioViewModel::deleteProject
        )
    } else {
        StudioWorkspaceScreen(
            project = activeProject,
            workspaceState = workspaceState,
            activeAiChannel = activeAiChannel,
            gameSkillState = gameSkillState,
            onBack = studioViewModel::closeProject,
            onSelectTab = studioViewModel::selectTab,
            onOpenThemePicker = onOpenThemePicker,
            onOpenAiChannelSettings = onOpenAiChannelSettings,
            onOpenGameSkills = onOpenGameSkills,
            onToggleGameSkill = onToggleGameSkill,
            onOpenExport = { exportTargetProject = activeProject },
            onClearBanner = studioViewModel::clearBanner,
            onUpdateTitleAndOrientation = studioViewModel::updateTitleAndOrientation,
            onSendAiInstruction = { studioViewModel.refineCurrentGameWithAi(it) },
            onStopAgent = studioViewModel::stopAgent,
            onParamChange = studioViewModel::updateTunableParam,
            onUpdateScene2D = studioViewModel::updateScene2D,
            onApplyShaderPreset = studioViewModel::applyShaderPreset,
            onRestartRuntime = studioViewModel::restartRuntime,
            onRuntimeLog = studioViewModel::addRuntimeLog,
            onFixRuntimeErrorWithAi = { err ->
                studioViewModel.refineCurrentGameWithAi(
                    instruction = "请使用工具检查报错日志并彻底修复当前游戏脚本或 Shader 报错，自检通过后完成。",
                    runtimeError = err,
                    switchToAgentTab = true
                )
            },
            onGenerateSpriteWithAi = studioViewModel::generateSpriteWithAi,
            onSelectSprite = studioViewModel::selectSprite,
            onAddPresetSprite = studioViewModel::addPresetSprite,
            onImportSpriteFromGallery = {
                pickSpriteMediaLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onUpdateSprite = studioViewModel::updateSprite,
            onDeleteSprite = studioViewModel::deleteSprite,
            onCodeChange = { studioViewModel.updateCode(it) },
            onShaderCodeChange = { studioViewModel.updateShaderCode(it) },
            onAddLuaModule = studioViewModel::addLuaModule,
            onUpdateLuaModule = studioViewModel::updateLuaModule,
            onDeleteLuaModule = studioViewModel::deleteLuaModule,
            onUndoCode = studioViewModel::undoCode,
            onRedoCode = studioViewModel::redoCode,
            onSaveCode = studioViewModel::saveActiveProject
        )
    }

    if (exportTargetProject != null) {
        val target = exportTargetProject!!
        ExportProjectSheet(
            project = target,
            onSaveZipToDevice = {
                createDocumentLauncher.launch(exporter.suggestedFileName(target))
            },
            onShareZip = {
                scope.launch {
                    val uriRes = exporter.createShareableZipUri(target)
                    uriRes.onSuccess { uri ->
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, "${target.title} - PocketForge 导出包")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "分享游戏工程包"))
                        exportTargetProject = null
                    }.onFailure { err ->
                        Toast.makeText(context, "打包分享失败：${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = { exportTargetProject = null }
        )
    }
}
