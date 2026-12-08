package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class GameOrientation(val wireValue: String, val labelZh: String, val width: Int, val height: Int) {
    PORTRAIT("portrait", "竖屏 9:16", 360, 640),
    LANDSCAPE("landscape", "横屏 16:9", 640, 360);

    companion object {
        fun fromWire(raw: String?): GameOrientation =
            entries.firstOrNull { it.wireValue == raw } ?: PORTRAIT
    }
}

@Keep
@IgnoreExtraProperties
data class TunableParam(
    val key: String = "",
    val label: String = "",
    val min: Double = 0.0,
    val max: Double = 100.0,
    val step: Double = 1.0,
    val value: Double = 10.0
) {
    fun toMap(): Map<String, Any> = mapOf(
        "key" to key.take(40),
        "label" to label.take(40),
        "min" to min,
        "max" to max,
        "step" to if (step <= 0.0) 1.0 else step,
        "value" to value.coerceIn(min, max.coerceAtLeast(min))
    )
}

@Keep
@IgnoreExtraProperties
data class PixelSprite(
    val id: String = "",
    val name: String = "",
    val size: Long = 16L,
    val palette: List<String> = emptyList(),
    val rows: List<String> = emptyList()
) {
    fun toMap(): Map<String, Any> = mapOf(
        "id" to id.take(40),
        "name" to name.take(40),
        "size" to size,
        "palette" to palette.take(16),
        "rows" to rows.take(32)
    )
}

@Keep
@IgnoreExtraProperties
data class GameProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val description: String = "",
    val orientation: String = GameOrientation.PORTRAIT.wireValue,
    val engineType: String = EngineType.HTML5_JS.wireValue,
    val code: String = "",
    val shaderCode: String = "",
    val sceneJson: String = "",
    val aiSummary: String = "",
    val tunableParams: List<TunableParam> = emptyList(),
    val sprites: List<PixelSprite> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val gameOrientation: GameOrientation
        get() = GameOrientation.fromWire(orientation)

    val resolvedEngineType: EngineType
        get() = EngineType.fromWire(engineType)

    fun parsedScene2D(): Scene2DData = Scene2DCodec.fromJson(sceneJson, gameOrientation)

    fun withScene2D(scene: Scene2DData): GameProject = copy(sceneJson = Scene2DCodec.toJson(scene))

    fun toCreateMap(ownerUid: String): Map<String, Any> = mapOf(
        "userId" to ownerUid,
        "title" to title.trim().ifBlank { "未命名游戏" }.take(80),
        "description" to description.trim().take(400),
        "orientation" to GameOrientation.fromWire(orientation).wireValue,
        "engineType" to EngineType.fromWire(engineType).wireValue,
        "code" to code.take(120_000),
        "shaderCode" to shaderCode.take(30_000),
        "sceneJson" to sceneJson.take(120_000),
        "aiSummary" to aiSummary.trim().take(500),
        "tunableParams" to tunableParams.take(16).map { it.toMap() },
        "sprites" to sprites.take(24).map { it.toMap() },
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "title" to title.trim().ifBlank { "未命名游戏" }.take(80),
        "description" to description.trim().take(400),
        "orientation" to GameOrientation.fromWire(orientation).wireValue,
        "engineType" to EngineType.fromWire(engineType).wireValue,
        "code" to code.take(120_000),
        "shaderCode" to shaderCode.take(30_000),
        "sceneJson" to sceneJson.take(120_000),
        "aiSummary" to aiSummary.trim().take(500),
        "tunableParams" to tunableParams.take(16).map { it.toMap() },
        "sprites" to sprites.take(24).map { it.toMap() },
        "updatedAt" to FieldValue.serverTimestamp()
    )
}
