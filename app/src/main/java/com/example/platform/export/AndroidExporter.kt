package com.example.platform.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.domain.export.DefoldImportReport
import com.example.domain.export.DefoldProjectImporter
import com.example.domain.export.ExportPackageBuilder
import com.example.domain.model.EngineType
import com.example.domain.model.GameProject
import com.example.domain.model.PixelSprite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class AndroidExporter(private val context: Context) {

    suspend fun writeProjectZipToUri(project: GameProject, destinationUri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val bytes = ExportPackageBuilder.buildZipBytes(project)
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: return@withContext Result.failure(IllegalStateException("无法打开目标文件输出流"))
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun createShareableZipUri(project: GameProject): Result<Uri> =
        withContext(Dispatchers.IO) {
            try {
                val bytes = ExportPackageBuilder.buildZipBytes(project)
                val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
                val safeName = suggestedFileName(project)
                val outFile = File(exportDir, safeName)
                outFile.writeBytes(bytes)
                val authority = "${context.packageName}.fileprovider"
                val uri = FileProvider.getUriForFile(context, authority, outFile)
                Result.success(uri)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Imports an official Desktop/GitHub Defold 2D `.zip` project via zero-permission Android SAF.
     */
    suspend fun importDefoldZipFromUri(uri: Uri, userId: String): Result<DefoldImportReport> =
        withContext(Dispatchers.IO) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure(IllegalStateException("无法读取所选 ZIP 文件"))
                if (bytes.size > 25 * 1024 * 1024) {
                    return@withContext Result.failure(IllegalArgumentException("ZIP 文件过大（超过 25MB），请移除大型音视频后重试。"))
                }
                DefoldProjectImporter.importFromZipBytes(
                    zipBytes = bytes,
                    userId = userId,
                    pngDecoder = ::decodePngToPixelSprite
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Imports a user-selected image from Android Photo Picker (`PickVisualMedia`) and quantizes
     * it into a crisp 16x16 transparent `PixelSprite`. If the image has no transparency and its
     * corners share a uniform backdrop color, that background is automatically keyed out.
     */
    suspend fun importSpriteFromImageUri(
        uri: Uri,
        spriteName: String = "gallery_sprite"
    ): Result<PixelSprite> = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("无法读取所选图片"))
            if (bytes.size > 12 * 1024 * 1024) {
                return@withContext Result.failure(IllegalArgumentException("图片文件过大（超过 12MB），请选择较小的图片。"))
            }
            val safeName = spriteName.lowercase()
                .replace(Regex("[^a-z0-9_]"), "_")
                .trim('_')
                .ifBlank { "custom_${UUID.randomUUID().toString().take(4)}" }
            val sprite = decodePngToPixelSpriteInternal(safeName, bytes, autoKeyOpaqueBackground = true)
                ?: return@withContext Result.failure(IllegalArgumentException("无法解析该图片为像素精灵，请换一张对比度更清晰的图片。"))
            Result.success(sprite)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun decodePngToPixelSprite(spriteName: String, pngBytes: ByteArray): PixelSprite? =
        decodePngToPixelSpriteInternal(spriteName, pngBytes, autoKeyOpaqueBackground = false)

    private fun decodePngToPixelSpriteInternal(
        spriteName: String,
        pngBytes: ByteArray,
        autoKeyOpaqueBackground: Boolean
    ): PixelSprite? {
        val rawBitmap = BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size) ?: return null
        val scaled = if (rawBitmap.width == 16 && rawBitmap.height == 16) {
            rawBitmap
        } else {
            Bitmap.createScaledBitmap(rawBitmap, 16, 16, false)
        }
        return try {
            val colorFreq = LinkedHashMap<Int, Int>()
            val pixels = IntArray(16 * 16)
            scaled.getPixels(pixels, 0, 16, 0, 0, 16, 16)

            val hasNativeAlpha = pixels.any { Color.alpha(it) < 80 }
            if (autoKeyOpaqueBackground && !hasNativeAlpha) {
                val corners = listOf(pixels[0], pixels[15], pixels[15 * 16], pixels[15 * 16 + 15])
                val ref = corners[0]
                fun isNearRef(c: Int): Boolean {
                    val dr = Color.red(c) - Color.red(ref)
                    val dg = Color.green(c) - Color.green(ref)
                    val db = Color.blue(c) - Color.blue(ref)
                    return dr * dr + dg * dg + db * db < 38 * 38
                }
                if (corners.count { isNearRef(it) } >= 3) {
                    for (i in pixels.indices) {
                        if (isNearRef(pixels[i])) pixels[i] = Color.TRANSPARENT
                    }
                }
            }

            fun quantizeRgb(argb: Int): Int {
                val r = (Color.red(argb) and 0xF0)
                val g = (Color.green(argb) and 0xF0)
                val b = (Color.blue(argb) and 0xF0)
                return Color.rgb(r, g, b)
            }

            for (px in pixels) {
                if (Color.alpha(px) >= 80) {
                    val q = quantizeRgb(px)
                    colorFreq[q] = (colorFreq[q] ?: 0) + 1
                }
            }
            if (colorFreq.isEmpty()) return null

            val topColors = colorFreq.entries
                .sortedByDescending { it.value }
                .take(7)
                .map { it.key }
            val paletteHex = topColors.map { c ->
                "#%02X%02X%02X".format(Color.red(c), Color.green(c), Color.blue(c))
            }

            fun nearestColorIndex(argb: Int): Int {
                val r = Color.red(argb)
                val g = Color.green(argb)
                val b = Color.blue(argb)
                var bestIdx = 0
                var bestDist = Int.MAX_VALUE
                for (i in topColors.indices) {
                    val c = topColors[i]
                    val dr = r - Color.red(c)
                    val dg = g - Color.green(c)
                    val db = b - Color.blue(c)
                    val d = dr * dr + dg * dg + db * db
                    if (d < bestDist) {
                        bestDist = d
                        bestIdx = i
                    }
                }
                return bestIdx
            }

            val rows = List(16) { y ->
                buildString(16) {
                    for (x in 0 until 16) {
                        val px = pixels[y * 16 + x]
                        if (Color.alpha(px) < 80) {
                            append('.')
                        } else {
                            append(('A'.code + nearestColorIndex(px)).toChar())
                        }
                    }
                }
            }

            PixelSprite(
                id = "spr_${UUID.randomUUID().toString().take(8)}",
                name = spriteName,
                size = 16L,
                palette = paletteHex,
                rows = rows
            )
        } finally {
            if (scaled !== rawBitmap) scaled.recycle()
            rawBitmap.recycle()
        }
    }

    fun suggestedFileName(project: GameProject): String {
        val clean = project.title.trim()
            .replace(Regex("[^a-zA-Z0-9\\u4e00-\\u9fa5_\\-]"), "_")
            .trim('_')
            .ifBlank { "PocketForgeGame" }
        return when (project.resolvedEngineType) {
            EngineType.DEFOLD_2D -> "${clean}_Defold2D.zip"
            EngineType.GODOT_2D -> "${clean}_Godot4.zip"
            EngineType.HTML5_JS -> "${clean}_HTML5_Windows.zip"
        }
    }
}
