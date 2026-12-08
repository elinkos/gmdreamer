package com.example.platform.local

import android.content.Context
import com.example.domain.model.GameOrientation
import com.example.domain.model.GameProject
import com.example.domain.model.PixelSprite
import com.example.domain.model.TunableParam
import com.example.platform.firebase.ProjectRepository
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Date
import java.util.UUID

const val GUEST_USER_ID = "local_guest"

class LocalProjectRepository(
    context: Context
) : ProjectRepository {

    private val appContext = context.applicationContext
    private val storageFile = File(appContext.filesDir, "pocketforge_local_projects.json")
    private val mutex = Mutex()

    private data class StoredEntry(
        val project: GameProject,
        val updatedAtMillis: Long,
        val isAutoSeededUntouched: Boolean
    )

    private val _projects = MutableStateFlow<List<GameProject>>(emptyList())
    private var initialized = false
    private var entries: MutableList<StoredEntry> = mutableListOf()

    override fun observeProjects(userId: String): Flow<List<GameProject>> {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    entries = loadFromDisk().toMutableList()
                    _projects.value = sortedProjects(entries)
                    initialized = true
                }
            }
        }
        return _projects.asStateFlow()
    }

    override suspend fun createProject(project: GameProject): Result<GameProject> =
        createProjectInternal(project, isAutoSeededUntouched = false)

    suspend fun seedStarterIfEmpty(starter: GameProject): Result<GameProject> =
        seedStartersIfEmpty(listOf(starter)).map { it.first() }

    suspend fun seedStartersIfEmpty(starters: List<GameProject>): Result<List<GameProject>> = mutex.withLock {
        ensureLoadedLocked()
        if (entries.isNotEmpty()) {
            return Result.success(entries.map { it.project })
        }
        val baseNow = System.currentTimeMillis()
        val createdList = starters.mapIndexed { idx, starter ->
            val now = baseNow - idx * 1000L
            val id = "local_${UUID.randomUUID().toString().take(12)}"
            val ts = Timestamp(Date(now))
            val created = starter.copy(
                id = id,
                userId = GUEST_USER_ID,
                createdAt = ts,
                updatedAt = ts
            )
            entries.add(StoredEntry(created, now, isAutoSeededUntouched = true))
            created
        }
        persistAndEmitLocked()
        Result.success(createdList)
    }

    private suspend fun createProjectInternal(
        project: GameProject,
        isAutoSeededUntouched: Boolean
    ): Result<GameProject> = mutex.withLock {
        ensureLoadedLocked()
        val now = System.currentTimeMillis()
        val id = project.id.takeIf { it.isNotBlank() } ?: "local_${UUID.randomUUID().toString().take(12)}"
        val ts = Timestamp(Date(now))
        val created = project.copy(
            id = id,
            userId = GUEST_USER_ID,
            title = project.title.trim().ifBlank { "未命名游戏" }.take(80),
            description = project.description.trim().take(400),
            orientation = GameOrientation.fromWire(project.orientation).wireValue,
            engineType = com.example.domain.model.EngineType.fromWire(project.engineType).wireValue,
            code = project.code.take(120_000),
            shaderCode = project.shaderCode.take(30_000),
            sceneJson = project.sceneJson.take(120_000),
            aiSummary = project.aiSummary.trim().take(500),
            createdAt = project.createdAt ?: ts,
            updatedAt = ts
        )
        entries.removeAll { it.project.id == id }
        entries.add(StoredEntry(created, now, isAutoSeededUntouched))
        persistAndEmitLocked()
        Result.success(created)
    }

    override suspend fun updateProject(project: GameProject): Result<Unit> = mutex.withLock {
        ensureLoadedLocked()
        val idx = entries.indexOfFirst { it.project.id == project.id }
        if (idx < 0) {
            return Result.failure(IllegalStateException("本地未找到该项目"))
        }
        val now = System.currentTimeMillis()
        val updated = project.copy(
            userId = GUEST_USER_ID,
            title = project.title.trim().ifBlank { "未命名游戏" }.take(80),
            description = project.description.trim().take(400),
            orientation = GameOrientation.fromWire(project.orientation).wireValue,
            engineType = com.example.domain.model.EngineType.fromWire(project.engineType).wireValue,
            code = project.code.take(120_000),
            shaderCode = project.shaderCode.take(30_000),
            sceneJson = project.sceneJson.take(120_000),
            aiSummary = project.aiSummary.trim().take(500),
            updatedAt = Timestamp(Date(now))
        )
        entries[idx] = StoredEntry(updated, now, isAutoSeededUntouched = false)
        persistAndEmitLocked()
        Result.success(Unit)
    }

    override suspend fun deleteProject(userId: String, projectId: String): Result<Unit> = mutex.withLock {
        ensureLoadedLocked()
        entries.removeAll { it.project.id == projectId }
        persistAndEmitLocked()
        Result.success(Unit)
    }

    /**
     * Returns user-authored or customized local projects so they can be uploaded
     * to Firestore if the user later chooses to sign in with Google.
     */
    suspend fun getCustomProjectsForMigration(): List<GameProject> = mutex.withLock {
        ensureLoadedLocked()
        entries.filter { !it.isAutoSeededUntouched }.map { it.project }
    }

    suspend fun removeMigratedProjects(projectIds: Set<String>) = mutex.withLock {
        if (projectIds.isEmpty()) return@withLock
        ensureLoadedLocked()
        entries.removeAll { it.project.id in projectIds }
        persistAndEmitLocked()
    }

    private fun ensureLoadedLocked() {
        if (!initialized) {
            entries = loadFromDisk().toMutableList()
            _projects.value = sortedProjects(entries)
            initialized = true
        }
    }

    private suspend fun persistAndEmitLocked() {
        val sorted = sortedProjects(entries)
        _projects.value = sorted
        val snapshot = entries.toList()
        withContext(Dispatchers.IO) {
            saveToDisk(snapshot)
        }
    }

    private fun sortedProjects(list: List<StoredEntry>): List<GameProject> =
        list.sortedByDescending { it.updatedAtMillis }.map { it.project }

    private fun loadFromDisk(): List<StoredEntry> {
        if (!storageFile.exists()) return emptyList()
        return try {
            val raw = storageFile.readText(Charsets.UTF_8)
            if (raw.isBlank()) return emptyList()
            val root = JSONObject(raw)
            val arr = root.optJSONArray("projects") ?: return emptyList()
            val result = mutableListOf<StoredEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val updatedMs = obj.optLong("updatedAtMillis", System.currentTimeMillis())
                val ts = Timestamp(Date(updatedMs))
                val params = mutableListOf<TunableParam>()
                val paramsArr = obj.optJSONArray("tunableParams")
                if (paramsArr != null) {
                    for (j in 0 until paramsArr.length()) {
                        val pObj = paramsArr.optJSONObject(j) ?: continue
                        params.add(
                            TunableParam(
                                key = pObj.optString("key"),
                                label = pObj.optString("label"),
                                min = pObj.optDouble("min", 0.0),
                                max = pObj.optDouble("max", 100.0),
                                step = pObj.optDouble("step", 1.0),
                                value = pObj.optDouble("value", 10.0)
                            )
                        )
                    }
                }
                val sprites = mutableListOf<PixelSprite>()
                val spritesArr = obj.optJSONArray("sprites")
                if (spritesArr != null) {
                    for (j in 0 until spritesArr.length()) {
                        val sObj = spritesArr.optJSONObject(j) ?: continue
                        val palette = mutableListOf<String>()
                        val palArr = sObj.optJSONArray("palette")
                        if (palArr != null) {
                            for (k in 0 until palArr.length()) palette.add(palArr.optString(k))
                        }
                        val rows = mutableListOf<String>()
                        val rowsArr = sObj.optJSONArray("rows")
                        if (rowsArr != null) {
                            for (k in 0 until rowsArr.length()) rows.add(rowsArr.optString(k))
                        }
                        sprites.add(
                            PixelSprite(
                                id = sObj.optString("id"),
                                name = sObj.optString("name"),
                                size = sObj.optLong("size", 16L),
                                palette = palette,
                                rows = rows
                            )
                        )
                    }
                }
                val isUntouchedStarter = obj.optBoolean("isAutoSeededUntouched", false)
                val rawTitle = obj.optString("title", "未命名游戏")
                val rawCode = obj.optString("code")
                val effectiveCode = if (isUntouchedStarter && rawTitle == "霓虹太空防线") {
                    com.example.domain.model.StarterTemplates.neonSpaceShooter(GUEST_USER_ID).code
                } else {
                    rawCode
                }
                val project = GameProject(
                    id = obj.optString("id"),
                    userId = GUEST_USER_ID,
                    title = rawTitle,
                    description = obj.optString("description"),
                    orientation = obj.optString("orientation", GameOrientation.PORTRAIT.wireValue),
                    engineType = obj.optString("engineType", com.example.domain.model.EngineType.HTML5_JS.wireValue),
                    code = effectiveCode,
                    shaderCode = obj.optString("shaderCode", ""),
                    sceneJson = obj.optString("sceneJson", ""),
                    aiSummary = obj.optString("aiSummary"),
                    tunableParams = params,
                    sprites = sprites,
                    createdAt = ts,
                    updatedAt = ts
                )
                result.add(
                    StoredEntry(
                        project = project,
                        updatedAtMillis = updatedMs,
                        isAutoSeededUntouched = isUntouchedStarter
                    )
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveToDisk(snapshot: List<StoredEntry>) {
        try {
            val arr = JSONArray()
            for (entry in snapshot) {
                val p = entry.project
                val pArr = JSONArray().apply {
                    p.tunableParams.forEach { tp ->
                        put(
                            JSONObject().apply {
                                put("key", tp.key)
                                put("label", tp.label)
                                put("min", tp.min)
                                put("max", tp.max)
                                put("step", tp.step)
                                put("value", tp.value)
                            }
                        )
                    }
                }
                val sArr = JSONArray().apply {
                    p.sprites.forEach { spr ->
                        put(
                            JSONObject().apply {
                                put("id", spr.id)
                                put("name", spr.name)
                                put("size", spr.size)
                                put("palette", JSONArray(spr.palette))
                                put("rows", JSONArray(spr.rows))
                            }
                        )
                    }
                }
                arr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("title", p.title)
                        put("description", p.description)
                        put("orientation", p.orientation)
                        put("engineType", p.engineType)
                        put("code", p.code)
                        put("shaderCode", p.shaderCode)
                        put("sceneJson", p.sceneJson)
                        put("aiSummary", p.aiSummary)
                        put("tunableParams", pArr)
                        put("sprites", sArr)
                        put("updatedAtMillis", entry.updatedAtMillis)
                        put("isAutoSeededUntouched", entry.isAutoSeededUntouched)
                    }
                )
            }
            val root = JSONObject().apply { put("projects", arr) }
            storageFile.writeText(root.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
            // Keep in-memory state intact even if disk write hits an I/O issue
        }
    }
}
