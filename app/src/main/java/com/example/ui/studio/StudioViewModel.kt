package com.example.ui.studio

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.export.DefoldImportReport
import com.example.domain.model.EngineStarterTemplates
import com.example.domain.model.EngineType
import com.example.domain.model.GameOrientation
import com.example.domain.model.GameProject
import com.example.domain.model.PixelSprite
import com.example.domain.model.Scene2DCodec
import com.example.domain.model.Scene2DData
import com.example.domain.model.TunableParam
import com.example.domain.runtime.GameCodeVerifier
import com.example.domain.runtime.ShaderCompiler
import com.example.domain.runtime.ShaderPreset
import com.example.platform.ai.AgentStepLog
import com.example.platform.ai.AgentStepStatus
import com.example.platform.ai.AgentToolHost
import com.example.platform.ai.AgentToolResult
import com.example.platform.ai.GameAiService
import com.example.platform.ai.ScenePatchRequest
import com.example.platform.firebase.ProjectRepository
import com.example.platform.local.LocalProjectRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "StudioViewModel"

sealed interface ProjectsUiState {
    data object Loading : ProjectsUiState
    data class Success(val projects: List<GameProject>) : ProjectsUiState
    data class Error(val message: String) : ProjectsUiState
}

enum class StudioTab(val labelZh: String) {
    AI_DIRECTOR("AI"),
    SCENE_EDITOR("场景"),
    PLAY("试玩"),
    SPRITE_LAB("精灵"),
    CODE_LITE("源码")
}

data class AiChatEntry(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isError: Boolean = false,
    val agentSteps: List<AgentStepLog> = emptyList(),
    val isRunning: Boolean = false,
    val showPlayCta: Boolean = false
)

data class RuntimeLogEntry(
    val level: String,
    val message: String
)

data class WorkspaceUiState(
    val activeProject: GameProject? = null,
    val activeTab: StudioTab = StudioTab.AI_DIRECTOR,
    val isAiBusy: Boolean = false,
    val aiStatusMessage: String? = null,
    val aiError: String? = null,
    val isSpriteAiBusy: Boolean = false,
    val spriteAiError: String? = null,
    val isSaving: Boolean = false,
    val saveError: String? = null,
    val bannerMessage: String? = null,
    val chatFeed: List<AiChatEntry> = emptyList(),
    val runtimeLogs: List<RuntimeLogEntry> = emptyList(),
    val latestRuntimeError: String? = null,
    val runtimeRunToken: Long = 0L,
    val undoStack: List<String> = emptyList(),
    val redoStack: List<String> = emptyList(),
    val selectedSpriteId: String? = null
)

class StudioViewModel(
    private val repository: ProjectRepository,
    private val aiService: GameAiService,
    private val currentUserId: String,
    private val isCloudMode: Boolean = true
) : ViewModel() {

    private var hasSeededStarter = false
    private var paramSaveJob: Job? = null
    private var sceneSaveJob: Job? = null
    private var agentJob: Job? = null

    val projectsState: StateFlow<ProjectsUiState> = repository.observeProjects(currentUserId)
        .map<List<GameProject>, ProjectsUiState> { list ->
            if (list.isEmpty() && !hasSeededStarter) {
                hasSeededStarter = true
                seedStarterProjectIfNeeded()
            }
            val currentActive = _workspace.value.activeProject
            if (currentActive != null) {
                val updatedFromStore = list.firstOrNull { it.id == currentActive.id }
                if (updatedFromStore != null &&
                    !_workspace.value.isSaving &&
                    !_workspace.value.isAiBusy &&
                    paramSaveJob == null &&
                    sceneSaveJob == null
                ) {
                    _workspace.update { state ->
                        if (state.activeProject?.id == updatedFromStore.id &&
                            state.activeProject.code == updatedFromStore.code &&
                            state.activeProject.shaderCode == updatedFromStore.shaderCode &&
                            state.activeProject.sceneJson == updatedFromStore.sceneJson &&
                            state.activeProject.title == updatedFromStore.title
                        ) {
                            state.copy(activeProject = updatedFromStore)
                        } else state
                    }
                }
            }
            ProjectsUiState.Success(list)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing projects", rootError)
            emit(ProjectsUiState.Error(rootError.message ?: if (isCloudMode) "无法读取云端项目列表" else "无法读取本地项目列表"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = ProjectsUiState.Loading
        )

    private val _workspace = MutableStateFlow(WorkspaceUiState())
    val workspace: StateFlow<WorkspaceUiState> = _workspace.asStateFlow()

    private fun seedStarterProjectIfNeeded() {
        viewModelScope.launch {
            val shooterStarter = EngineStarterTemplates.defoldStarPulse(currentUserId)
            val dungeonStarter = EngineStarterTemplates.defoldDungeonKnight(currentUserId)
            if (repository is LocalProjectRepository) {
                repository.seedStartersIfEmpty(listOf(shooterStarter, dungeonStarter))
            } else {
                repository.createProject(shooterStarter)
            }
        }
    }

    fun importDefoldProject(report: DefoldImportReport) {
        viewModelScope.launch {
            _workspace.update { it.copy(isSaving = true, saveError = null) }
            val result = repository.createProject(report.project)
            result.onSuccess { created ->
                _workspace.update { it.copy(isSaving = false) }
                openProject(created, StudioTab.SCENE_EDITOR)
                _workspace.update { it.copy(bannerMessage = report.summaryZh) }
            }.onFailure { err ->
                _workspace.update { it.copy(isSaving = false, saveError = err.message ?: "保存导入的 Defold 工程失败") }
            }
        }
    }

    fun openProject(project: GameProject, initialTab: StudioTab = StudioTab.AI_DIRECTOR) {
        agentJob?.cancel()
        agentJob = null
        _workspace.value = WorkspaceUiState(
            activeProject = project,
            activeTab = initialTab,
            chatFeed = listOf(
                AiChatEntry(
                    id = "welcome_${project.id}",
                    isUser = false,
                    text = project.aiSummary.ifBlank {
                        "AI Agent 已就绪（当前引擎：${project.resolvedEngineType.labelZh}）！你可以直接让我加关卡、画像素精灵、布置动态光照或编写 GPU Shader。"
                    }
                )
            ),
            runtimeRunToken = System.currentTimeMillis(),
            selectedSpriteId = project.sprites.firstOrNull()?.id
        )
    }

    fun closeProject() {
        agentJob?.cancel()
        agentJob = null
        paramSaveJob?.cancel()
        paramSaveJob = null
        sceneSaveJob?.cancel()
        sceneSaveJob = null
        _workspace.value = WorkspaceUiState()
    }

    fun selectTab(tab: StudioTab) {
        _workspace.update { it.copy(activeTab = tab) }
    }

    fun clearBanner() {
        _workspace.update { it.copy(bannerMessage = null, saveError = null, aiError = null, spriteAiError = null) }
    }

    fun stopAgent() {
        val job = agentJob ?: return
        job.cancel()
        agentJob = null
        _workspace.update { state ->
            val updatedFeed = state.chatFeed.map { entry ->
                if (entry.isRunning) {
                    val finishedSteps = entry.agentSteps.map { step ->
                        if (step.status == AgentStepStatus.RUNNING) {
                            step.copy(status = AgentStepStatus.WARNING, detail = "已由用户手动停止")
                        } else step
                    }
                    entry.copy(
                        isRunning = false,
                        text = "已手动停止当前 Agent 任务（此前已完成的修改均已自动保存）。",
                        agentSteps = finishedSteps
                    )
                } else entry
            }
            state.copy(isAiBusy = false, aiStatusMessage = null, chatFeed = updatedFeed)
        }
    }

    fun createFromTemplate(templateFactory: (String) -> GameProject, openOnPlay: Boolean = false) {
        viewModelScope.launch {
            _workspace.update { it.copy(isSaving = true, saveError = null) }
            val result = repository.createProject(templateFactory(currentUserId))
            result.onSuccess { created ->
                _workspace.update { it.copy(isSaving = false) }
                openProject(created, if (openOnPlay) StudioTab.PLAY else StudioTab.SCENE_EDITOR)
            }.onFailure { err ->
                _workspace.update { it.copy(isSaving = false, saveError = err.message ?: "创建项目失败") }
            }
        }
    }

    fun createGameWithAi(
        prompt: String,
        orientation: GameOrientation,
        engineType: EngineType = EngineType.DEFOLD_2D
    ) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) return
        viewModelScope.launch {
            _workspace.update {
                it.copy(
                    isSaving = true,
                    aiError = null,
                    aiStatusMessage = "正在初始化 Defold 2D 工程并启动 AI Agent..."
                )
            }
            val starterCode = """
function init(self)
    msg.post(".", "acquire_input_focus")
end

function update(self, dt)
end
            """.trimIndent()
            val shellProject = GameProject(
                userId = currentUserId,
                title = cleanPrompt.take(14).ifBlank { "Defold 2D 游戏" },
                description = cleanPrompt.take(380),
                orientation = orientation.wireValue,
                engineType = engineType.wireValue,
                code = starterCode,
                shaderCode = ShaderCompiler.presetSource(ShaderPreset.NONE, engineType),
                sceneJson = Scene2DCodec.toJson(Scene2DCodec.defaultSceneFor(orientation)),
                aiSummary = "正在由 AI Agent 构建纯正 Defold 2D 工程...",
                tunableParams = emptyList(),
                sprites = emptyList()
            )
            val createdRes = repository.createProject(shellProject)
            createdRes.onSuccess { created ->
                _workspace.value = WorkspaceUiState(
                    activeProject = created,
                    activeTab = StudioTab.AI_DIRECTOR,
                    chatFeed = emptyList(),
                    runtimeRunToken = System.currentTimeMillis()
                )
                launchAgentTask(cleanPrompt, isNewGameFromScratch = true, preferredOrientation = orientation, runtimeError = null)
            }.onFailure { err ->
                _workspace.update {
                    it.copy(isSaving = false, aiStatusMessage = null, aiError = err.message ?: "创建工程失败")
                }
            }
        }
    }

    fun refineCurrentGameWithAi(
        instruction: String,
        runtimeError: String? = null,
        switchToAgentTab: Boolean = false
    ) {
        val project = _workspace.value.activeProject ?: return
        val cleanInstruction = instruction.trim()
        if (cleanInstruction.isBlank()) return
        if (switchToAgentTab) {
            _workspace.update { it.copy(activeTab = StudioTab.AI_DIRECTOR) }
        }
        launchAgentTask(cleanInstruction, isNewGameFromScratch = false, preferredOrientation = project.gameOrientation, runtimeError = runtimeError)
    }

    private fun launchAgentTask(
        instruction: String,
        isNewGameFromScratch: Boolean,
        preferredOrientation: GameOrientation,
        runtimeError: String?
    ) {
        agentJob?.cancel()
        val userEntryId = "u_${System.currentTimeMillis()}"
        val agentEntryId = "agent_${System.currentTimeMillis() + 1}"

        val userEntry = AiChatEntry(
            id = userEntryId,
            isUser = true,
            text = if (runtimeError != null) "自动诊断并修复报错：$runtimeError" else instruction
        )
        val runningAgentEntry = AiChatEntry(
            id = agentEntryId,
            isUser = false,
            text = if (isNewGameFromScratch) "收到！正在自主搭建 2D 场景、绘制精灵、编写脚本与着色器并自检..." else "收到！正在分析当前工程并制定多步开发计划...",
            isRunning = true
        )

        _workspace.update { state ->
            state.copy(
                isAiBusy = true,
                aiError = null,
                aiStatusMessage = "AI Agent 正在思考规划...",
                chatFeed = state.chatFeed + userEntry + runningAgentEntry
            )
        }

        val toolHost = buildAgentToolHost()

        agentJob = viewModelScope.launch {
            val result = aiService.runAgentSession(
                userGoal = instruction,
                isNewGameFromScratch = isNewGameFromScratch,
                preferredOrientation = preferredOrientation,
                runtimeError = runtimeError,
                toolHost = toolHost,
                onStepUpdate = { stepLog ->
                    _workspace.update { state ->
                        val updatedFeed = state.chatFeed.map { entry ->
                            if (entry.id == agentEntryId) {
                                val exists = entry.agentSteps.any { it.id == stepLog.id }
                                val nextSteps = if (exists) {
                                    entry.agentSteps.map { if (it.id == stepLog.id) stepLog else it }
                                } else {
                                    entry.agentSteps + stepLog
                                }
                                entry.copy(agentSteps = nextSteps)
                            } else entry
                        }
                        state.copy(
                            aiStatusMessage = "第 ${stepLog.stepNumber} 步 · ${stepLog.tool.labelZh}：${stepLog.detail}",
                            chatFeed = updatedFeed
                        )
                    }
                }
            )

            result.onSuccess { runResult ->
                val currentProj = _workspace.value.activeProject
                if (currentProj != null) {
                    val finalized = currentProj.copy(aiSummary = runResult.summary.take(500))
                    repository.updateProject(finalized)
                    _workspace.update { it.copy(activeProject = finalized) }
                }
                _workspace.update { state ->
                    val updatedFeed = state.chatFeed.map { entry ->
                        if (entry.id == agentEntryId) {
                            entry.copy(
                                isRunning = false,
                                text = runResult.summary,
                                showPlayCta = runResult.modifiedProject || isNewGameFromScratch
                            )
                        } else entry
                    }
                    state.copy(
                        isAiBusy = false,
                        aiStatusMessage = null,
                        chatFeed = updatedFeed,
                        latestRuntimeError = null,
                        runtimeLogs = emptyList(),
                        runtimeRunToken = System.currentTimeMillis(),
                        bannerMessage = if (runtimeError != null) "AI Agent 已修复报错并自检通过！" else "AI Agent 已完成全部 ${runResult.stepsExecuted} 步操作，点击「立即试玩」体验！"
                    )
                }
            }.onFailure { err ->
                val errMsg = err.message ?: "AI Agent 执行失败"
                _workspace.update { state ->
                    val updatedFeed = state.chatFeed.map { entry ->
                        if (entry.id == agentEntryId) {
                            entry.copy(isRunning = false, isError = true, text = "Agent 执行中断：$errMsg")
                        } else entry
                    }
                    state.copy(isAiBusy = false, aiStatusMessage = null, aiError = errMsg, chatFeed = updatedFeed)
                }
            }
            agentJob = null
        }
    }

    private fun buildAgentToolHost(): AgentToolHost = object : AgentToolHost {
        override fun currentProjectSnapshot(): GameProject =
            _workspace.value.activeProject ?: throw IllegalStateException("当前未打开任何工程")

        override fun inspectProjectSummary(): AgentToolResult {
            val state = _workspace.value
            val p = state.activeProject ?: return AgentToolResult("未打开工程", "无活跃工程", AgentStepStatus.FAILED)
            val scene = p.parsedScene2D()
            val lines = p.code.lines().size
            val recentLogs = state.runtimeLogs.takeLast(8).joinToString("\n") { "[${it.level}] ${it.message}" }.ifBlank { "无" }
            val obs = buildString {
                appendLine("引擎: ${p.resolvedEngineType.labelZh} (${p.engineType})")
                appendLine("项目: ${p.title} (${p.orientation})")
                appendLine("主脚本行数: $lines, Shader启用: ${scene.world.shaderEnabled}")
                appendLine("Lua 模块 (${scene.luaModules.size}): ${scene.luaModules.keys.joinToString(", ").ifBlank { "无" }}")
                appendLine("瓦片地图: ${scene.tileMap.cols}x${scene.tileMap.rows} (tileSize=${scene.tileMap.tileSize})")
                appendLine("场景节点 (${scene.nodes.size}): ${scene.nodes.joinToString(", ") { "${it.name}(${it.type.wireValue}@${it.x.toInt()},${it.y.toInt()})" }}")
                appendLine("精灵 (${p.sprites.size}): ${p.sprites.joinToString(", ") { it.name }}")
                appendLine("滑块 (${p.tunableParams.size}): ${p.tunableParams.joinToString(", ") { "${it.key}=${it.value}" }}")
                appendLine("最近报错: ${state.latestRuntimeError ?: "无"}")
                appendLine("最近日志:\n$recentLogs")
            }
            return AgentToolResult(obs, "已读取 ${p.resolvedEngineType.shortBadge} 场景树、模块与源码", AgentStepStatus.SUCCEEDED)
        }

        override suspend fun updateMeta(title: String?, description: String?, orientation: GameOrientation?): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            val updated = current.copy(
                title = title?.take(80) ?: current.title,
                description = description?.take(400) ?: current.description,
                orientation = orientation?.wireValue ?: current.orientation
            )
            persistAgentMutation(updated)
            return AgentToolResult("已更新设定：${updated.title} (${updated.orientation})", "设定为「${updated.title}」", AgentStepStatus.SUCCEEDED)
        }

        override suspend fun createSprite(spriteName: String, spritePrompt: String): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            if (current.sprites.size >= 24 && current.sprites.none { it.name == spriteName }) {
                return AgentToolResult("精灵数量已达上限 24", "精灵已达上限", AgentStepStatus.WARNING)
            }
            return aiService.generatePixelSprite(spritePrompt, forcedName = spriteName).fold(
                onSuccess = { sprite ->
                    val existingIdx = current.sprites.indexOfFirst { it.name == sprite.name }
                    val nextSprites = if (existingIdx >= 0) {
                        current.sprites.mapIndexed { idx, old -> if (idx == existingIdx) sprite.copy(id = old.id) else old }
                    } else current.sprites + sprite
                    persistAgentMutation(current.copy(sprites = nextSprites), selectSpriteId = sprite.id)
                    AgentToolResult(
                        "已生成 16x16 像素精灵 `${sprite.name}`。",
                        "已生成 16×16 透明精灵 `${sprite.name}`",
                        AgentStepStatus.SUCCEEDED,
                        previewSprite = sprite
                    )
                },
                onFailure = { err ->
                    AgentToolResult("生成精灵失败：${err.message}", "绘制失败：${err.message}", AgentStepStatus.WARNING)
                }
            )
        }

        override suspend fun deleteSprite(spriteName: String): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            val next = current.sprites.filterNot { it.name == spriteName }
            persistAgentMutation(current.copy(sprites = next), selectSpriteId = next.firstOrNull()?.id)
            return AgentToolResult("已删除 `$spriteName`", "已移除精灵 `$spriteName`", AgentStepStatus.SUCCEEDED)
        }

        override suspend fun updateScene(patch: ScenePatchRequest): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            val scene = current.parsedScene2D()
            val nextWorld = scene.world.copy(
                gravity = patch.gravity ?: scene.world.gravity,
                ambientLight = patch.ambientLight?.coerceIn(0.15, 1.0) ?: scene.world.ambientLight,
                bgColorHex = patch.bgColorHex ?: scene.world.bgColorHex
            )
            val mutableNodes = scene.nodes.toMutableList()
            for (incoming in patch.upsertNodes) {
                val idx = mutableNodes.indexOfFirst { it.name.equals(incoming.name, ignoreCase = true) }
                if (idx >= 0) mutableNodes[idx] = incoming.copy(id = mutableNodes[idx].id)
                else if (mutableNodes.size < 36) mutableNodes.add(incoming)
            }
            val nextScene = scene.copy(world = nextWorld, nodes = mutableNodes)
            persistAgentMutation(current.withScene2D(nextScene))
            return AgentToolResult(
                "已更新 2D 场景树（共 ${mutableNodes.size} 个节点，gravity=${nextWorld.gravity}，ambientLight=${nextWorld.ambientLight}）。",
                "已更新 ${mutableNodes.size} 个 2D 场景节点与光照",
                AgentStepStatus.SUCCEEDED
            )
        }

        override suspend fun updateTileMap(rows: List<String>): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            val scene = current.parsedScene2D()
            val tm = scene.tileMap
            val normalizedRows = (0 until tm.rows).map { r ->
                val raw = rows.getOrNull(r).orEmpty()
                buildString(tm.cols) {
                    for (c in 0 until tm.cols) {
                        val ch = raw.getOrNull(c) ?: '.'
                        append(if (ch in setOf('.', '1', '2', '3', '4', '5')) ch else '.')
                    }
                }
            }
            val nextScene = scene.copy(tileMap = tm.copy(grid = normalizedRows))
            persistAgentMutation(current.withScene2D(nextScene))
            return AgentToolResult(
                "已更新瓦片地图（${tm.cols}×${tm.rows}），已同步生效。",
                "已重绘 ${tm.cols}×${tm.rows} 关卡瓦片地形",
                AgentStepStatus.SUCCEEDED
            )
        }

        override suspend fun writeShader(shaderCode: String, enabled: Boolean): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            val scene = current.parsedScene2D()
            val nextScene = scene.copy(
                world = scene.world.copy(shaderEnabled = enabled, shaderPreset = "custom")
            )
            val updated = current.copy(shaderCode = shaderCode.take(30_000)).withScene2D(nextScene)
            persistAgentMutation(updated)
            return AgentToolResult(
                "已写入 ${current.resolvedEngineType.mainShaderPath}（${shaderCode.lines().size} 行）并启用 WebGL GPU 渲染。",
                "已更新 ${current.resolvedEngineType.mainShaderPath}",
                AgentStepStatus.SUCCEEDED
            )
        }

        override suspend fun updateParams(params: List<TunableParam>): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            val updated = current.copy(tunableParams = params.take(16))
            persistAgentMutation(updated)
            return AgentToolResult(
                "已配置 ${updated.tunableParams.size} 项滑块。",
                "已配置 ${updated.tunableParams.size} 项滑块：${updated.tunableParams.joinToString("、") { it.label }}",
                AgentStepStatus.SUCCEEDED
            )
        }

        override suspend fun writeLuaModule(modulePath: String, sourceCode: String): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            val cleanedKey = modulePath.trim()
                .removePrefix("/")
                .removeSuffix(".lua")
                .replace('\\', '/')
                .replace('/', '.')
                .replace(Regex("[^a-zA-Z0-9_.]"), "_")
                .trim('.')
                .ifBlank { return AgentToolResult("模块路径非法", "模块路径非法", AgentStepStatus.FAILED) }
            val finalKey = if ('.' in cleanedKey) cleanedKey else "main.$cleanedKey"
            val scene = current.parsedScene2D()
            val nextScene = scene.copy(luaModules = scene.luaModules + (finalKey to sourceCode.take(40_000)))
            persistAgentMutation(current.withScene2D(nextScene))
            val displayPath = "${finalKey.replace('.', '/')}.lua"
            return AgentToolResult(
                "已写入 Lua 模块 `$displayPath`（可通过 require(\"$finalKey\") 引入）。请记得调用 verify_code 自检。",
                "已写入模块 $displayPath（${sourceCode.lines().size} 行）",
                AgentStepStatus.SUCCEEDED
            )
        }

        override suspend fun deleteLuaModule(modulePath: String): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            val cleanedKey = modulePath.trim()
                .removePrefix("/")
                .removeSuffix(".lua")
                .replace('\\', '/')
                .replace('/', '.')
                .trim('.')
            val scene = current.parsedScene2D()
            val matchKey = scene.luaModules.keys.firstOrNull { it == cleanedKey || it == "main.$cleanedKey" }
                ?: return AgentToolResult("未找到模块 $modulePath", "未找到模块", AgentStepStatus.WARNING)
            val nextScene = scene.copy(luaModules = scene.luaModules - matchKey)
            persistAgentMutation(current.withScene2D(nextScene))
            return AgentToolResult(
                "已删除 Lua 模块 `$matchKey`。",
                "已删除模块 ${matchKey.replace('.', '/')}.lua",
                AgentStepStatus.SUCCEEDED
            )
        }

        override suspend fun writeCode(code: String, summaryNote: String): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            val updated = current.copy(code = code.take(120_000))
            _workspace.update { state ->
                state.copy(undoStack = (state.undoStack + current.code).takeLast(15), redoStack = emptyList())
            }
            persistAgentMutation(updated)
            return AgentToolResult(
                "已写入 ${current.resolvedEngineType.mainScriptPath}（${code.lines().size} 行）。请调用 verify_code 自检。",
                "已更新 ${current.resolvedEngineType.mainScriptPath}（${code.lines().size} 行）",
                AgentStepStatus.SUCCEEDED
            )
        }

        override fun verifyCode(): AgentToolResult {
            val current = _workspace.value.activeProject ?: return AgentToolResult("工程不存在", "工程不存在", AgentStepStatus.FAILED)
            val report = GameCodeVerifier.verify(current)
            val detail = when {
                report.passed && report.warnings.isEmpty() -> "自检通过（语法、着色器与精灵引用均正常）"
                report.passed -> "核心检查通过（${report.warnings.size} 条建议）"
                else -> "发现 ${report.errors.size} 处问题，Agent 正在自动修复..."
            }
            val status = when {
                report.passed && report.warnings.isEmpty() -> AgentStepStatus.SUCCEEDED
                report.passed -> AgentStepStatus.WARNING
                else -> AgentStepStatus.FAILED
            }
            return AgentToolResult(report.toAgentObservation(), detail, status)
        }
    }

    private suspend fun persistAgentMutation(updated: GameProject, selectSpriteId: String? = null): Result<Unit> {
        _workspace.update { state ->
            state.copy(
                activeProject = updated,
                selectedSpriteId = selectSpriteId ?: state.selectedSpriteId,
                runtimeRunToken = System.currentTimeMillis()
            )
        }
        return repository.updateProject(updated)
    }

    fun updateScene2D(newScene: Scene2DData, immediateReload: Boolean = false) {
        val project = _workspace.value.activeProject ?: return
        val updated = project.withScene2D(newScene)
        _workspace.update {
            it.copy(
                activeProject = updated,
                runtimeRunToken = if (immediateReload) System.currentTimeMillis() else it.runtimeRunToken
            )
        }
        sceneSaveJob?.cancel()
        sceneSaveJob = viewModelScope.launch {
            delay(350L)
            repository.updateProject(updated)
            sceneSaveJob = null
        }
    }

    fun applyShaderPreset(preset: ShaderPreset) {
        val project = _workspace.value.activeProject ?: return
        val engine = project.resolvedEngineType
        val scene = project.parsedScene2D()
        val enabled = preset != ShaderPreset.NONE
        val shaderSrc = ShaderCompiler.presetSource(preset, engine)
        val nextScene = scene.copy(
            world = scene.world.copy(shaderEnabled = enabled, shaderPreset = preset.wireId)
        )
        val updated = project.copy(shaderCode = shaderSrc).withScene2D(nextScene)
        saveProjectImmediate(updated)
    }

    fun updateShaderCode(newShaderCode: String, enabled: Boolean? = null) {
        val project = _workspace.value.activeProject ?: return
        val scene = project.parsedScene2D()
        val nextScene = if (enabled != null) {
            scene.copy(world = scene.world.copy(shaderEnabled = enabled, shaderPreset = "custom"))
        } else {
            scene
        }
        val updated = project.copy(shaderCode = newShaderCode.take(30_000)).withScene2D(nextScene)
        _workspace.update { it.copy(activeProject = updated) }
    }

    fun generateSpriteWithAi(prompt: String) {
        val project = _workspace.value.activeProject ?: return
        val clean = prompt.trim()
        if (clean.isBlank()) return
        if (project.sprites.size >= 24) {
            _workspace.update { it.copy(spriteAiError = "当前项目最多支持 24 个精灵素材。") }
            return
        }
        viewModelScope.launch {
            _workspace.update { it.copy(isSpriteAiBusy = true, spriteAiError = null) }
            aiService.generatePixelSprite(clean).onSuccess { sprite ->
                val uniqueName = ensureUniqueSpriteName(sprite.name, project.sprites)
                val finalSprite = sprite.copy(name = uniqueName)
                val updated = project.copy(sprites = project.sprites + finalSprite)
                val saveRes = repository.updateProject(updated)
                _workspace.update { state ->
                    state.copy(
                        activeProject = updated,
                        isSpriteAiBusy = false,
                        selectedSpriteId = finalSprite.id,
                        runtimeRunToken = System.currentTimeMillis(),
                        saveError = saveRes.exceptionOrNull()?.message,
                        bannerMessage = "AI 已生成像素精灵「$uniqueName」"
                    )
                }
            }.onFailure { err ->
                _workspace.update { it.copy(isSpriteAiBusy = false, spriteAiError = err.message ?: "AI 生成精灵失败") }
            }
        }
    }

    private fun ensureUniqueSpriteName(base: String, existing: List<PixelSprite>): String {
        val names = existing.map { it.name }.toSet()
        if (base !in names) return base
        var idx = 2
        while ("${base}_$idx" in names) idx++
        return "${base}_$idx"
    }

    fun selectSprite(spriteId: String) { _workspace.update { it.copy(selectedSpriteId = spriteId) } }

    fun addPresetSprite(preset: PixelSprite) {
        val project = _workspace.value.activeProject ?: return
        if (project.sprites.size >= 24) return
        val newSprite = preset.copy(id = "spr_${System.currentTimeMillis()}", name = ensureUniqueSpriteName(preset.name, project.sprites))
        saveProjectImmediate(project.copy(sprites = project.sprites + newSprite), selectSpriteId = newSprite.id)
    }

    fun updateSprite(sprite: PixelSprite) {
        val project = _workspace.value.activeProject ?: return
        saveProjectImmediate(project.copy(sprites = project.sprites.map { if (it.id == sprite.id) sprite else it }))
    }

    fun deleteSprite(spriteId: String) {
        val project = _workspace.value.activeProject ?: return
        val newList = project.sprites.filterNot { it.id == spriteId }
        saveProjectImmediate(project.copy(sprites = newList), selectSpriteId = newList.firstOrNull()?.id)
    }

    fun updateTunableParam(key: String, newValue: Double) {
        val project = _workspace.value.activeProject ?: return
        val updated = project.copy(
            tunableParams = project.tunableParams.map { p ->
                if (p.key == key) p.copy(value = newValue.coerceIn(p.min, p.max)) else p
            }
        )
        _workspace.update { it.copy(activeProject = updated) }
        paramSaveJob?.cancel()
        paramSaveJob = viewModelScope.launch {
            delay(500L)
            repository.updateProject(updated)
            paramSaveJob = null
        }
    }

    fun updateCode(newCode: String, recordUndo: Boolean = true) {
        val project = _workspace.value.activeProject ?: return
        if (newCode == project.code) return
        val updated = project.copy(code = newCode)
        _workspace.update { state ->
            state.copy(
                activeProject = updated,
                undoStack = if (recordUndo) (state.undoStack + project.code).takeLast(20) else state.undoStack,
                redoStack = if (recordUndo) emptyList() else state.redoStack
            )
        }
    }

    fun undoCode() {
        val state = _workspace.value
        val project = state.activeProject ?: return
        val prev = state.undoStack.lastOrNull() ?: return
        _workspace.update {
            it.copy(
                activeProject = project.copy(code = prev),
                undoStack = it.undoStack.dropLast(1),
                redoStack = (it.redoStack + project.code).takeLast(20)
            )
        }
    }

    fun redoCode() {
        val state = _workspace.value
        val project = state.activeProject ?: return
        val next = state.redoStack.lastOrNull() ?: return
        _workspace.update {
            it.copy(
                activeProject = project.copy(code = next),
                redoStack = it.redoStack.dropLast(1),
                undoStack = (it.undoStack + project.code).takeLast(20)
            )
        }
    }

    fun updateTitleAndOrientation(title: String, orientation: GameOrientation) {
        val project = _workspace.value.activeProject ?: return
        saveProjectImmediate(
            project.copy(
                title = title.trim().ifBlank { project.title }.take(80),
                orientation = orientation.wireValue
            )
        )
    }

    fun addLuaModule(rawPath: String): String? {
        val project = _workspace.value.activeProject ?: return null
        val cleanedKey = rawPath.trim()
            .removePrefix("/")
            .removeSuffix(".lua")
            .replace('\\', '/')
            .replace('/', '.')
            .replace(Regex("[^a-zA-Z0-9_.]"), "_")
            .trim('.')
            .ifBlank { return null }
        val finalKey = if ('.' in cleanedKey) cleanedKey else "main.$cleanedKey"
        val scene = project.parsedScene2D()
        if (scene.luaModules.containsKey(finalKey)) return finalKey
        val shortName = finalKey.substringAfterLast('.')
        val template = """
-- Defold Lua 模块: ${finalKey.replace('.', '/')}.lua
-- 在 game.script 中通过 `local $shortName = require("$finalKey")` 引入

local M = {}

function M.clamp(v, lo, hi)
    if v < lo then return lo end
    if v > hi then return hi end
    return v
end

return M
        """.trimIndent()
        val updatedScene = scene.copy(luaModules = scene.luaModules + (finalKey to template))
        updateScene2D(updatedScene, immediateReload = true)
        _workspace.update { it.copy(bannerMessage = "已新建模块 ${finalKey.replace('.', '/')}.lua，可用 require(\"$finalKey\") 引入") }
        return finalKey
    }

    fun updateLuaModule(moduleKey: String, source: String) {
        val project = _workspace.value.activeProject ?: return
        val scene = project.parsedScene2D()
        if (scene.luaModules[moduleKey] == source) return
        val updatedScene = scene.copy(luaModules = scene.luaModules + (moduleKey to source))
        updateScene2D(updatedScene, immediateReload = false)
    }

    fun deleteLuaModule(moduleKey: String) {
        val project = _workspace.value.activeProject ?: return
        val scene = project.parsedScene2D()
        if (!scene.luaModules.containsKey(moduleKey)) return
        val updatedScene = scene.copy(luaModules = scene.luaModules - moduleKey)
        updateScene2D(updatedScene, immediateReload = true)
        _workspace.update { it.copy(bannerMessage = "已删除模块 ${moduleKey.replace('.', '/')}.lua") }
    }

    fun addImportedSprite(sprite: PixelSprite) {
        val project = _workspace.value.activeProject ?: return
        val existingNames = project.sprites.map { it.name }.toSet()
        var candidate = sprite.name
        var suffix = 2
        while (candidate in existingNames) {
            candidate = "${sprite.name}_$suffix"
            suffix++
        }
        val finalSprite = sprite.copy(name = candidate)
        val nextSprites = (project.sprites + finalSprite).take(24)
        saveProjectImmediate(
            updated = project.copy(sprites = nextSprites),
            selectSpriteId = finalSprite.id,
            showSuccessBanner = false
        )
        _workspace.update { it.copy(bannerMessage = "已从相册导入精灵「$candidate」，可在场景或 factory.create(\"#${candidate}_factory\") 中使用！") }
    }

    fun saveActiveProject() {
        val project = _workspace.value.activeProject ?: return
        saveProjectImmediate(project, showSuccessBanner = true)
    }

    private fun saveProjectImmediate(
        updated: GameProject,
        selectSpriteId: String? = null,
        showSuccessBanner: Boolean = false
    ) {
        _workspace.update { state ->
            state.copy(
                activeProject = updated,
                isSaving = true,
                saveError = null,
                selectedSpriteId = selectSpriteId ?: state.selectedSpriteId,
                runtimeRunToken = System.currentTimeMillis()
            )
        }
        viewModelScope.launch {
            val res = repository.updateProject(updated)
            _workspace.update { state ->
                state.copy(
                    isSaving = false,
                    saveError = res.exceptionOrNull()?.message,
                    bannerMessage = if (showSuccessBanner && res.isSuccess) {
                        if (isCloudMode) "已同步保存至云端" else "已保存至本机"
                    } else state.bannerMessage
                )
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            val res = repository.deleteProject(currentUserId, projectId)
            if (res.isFailure) {
                _workspace.update { it.copy(saveError = res.exceptionOrNull()?.message ?: "删除失败") }
            } else if (_workspace.value.activeProject?.id == projectId) {
                closeProject()
            }
        }
    }

    fun restartRuntime() {
        _workspace.update {
            it.copy(
                runtimeLogs = emptyList(),
                latestRuntimeError = null,
                runtimeRunToken = System.currentTimeMillis()
            )
        }
    }

    fun addRuntimeLog(level: String, message: String) {
        _workspace.update { state ->
            val updatedLogs = (state.runtimeLogs + RuntimeLogEntry(level, message)).takeLast(40)
            state.copy(
                runtimeLogs = updatedLogs,
                latestRuntimeError = if (level == "ERROR") message else state.latestRuntimeError
            )
        }
    }
}
