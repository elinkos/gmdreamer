package com.example.domain.export

import com.example.domain.model.SynthSound2D
import com.example.domain.model.TileDef
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * Pure-Kotlin binary asset generators for genuine Desktop Defold compatibility:
 * 1) 16-bit mono PCM `.wav` files synthesized directly from `SynthSound2D` definitions
 *    so `sound.play("#jump")` / `#shoot` / `#coin` / `#hit` plays real audio in Desktop Defold.
 * 2) Horizontal strip `.png` tilesheet synthesized from `TileMap2D.palette` so `.tilesource`
 *    and `.tilemap` render authentic tiles in Desktop Defold.
 */
object DefoldAudioAndTileExporter {

    private const val SAMPLE_RATE = 22050

    fun encodeSynthToWav(sound: SynthSound2D): ByteArray {
        val durSec = sound.duration.coerceIn(0.03, 1.5)
        val numSamples = (SAMPLE_RATE * durSec).toInt().coerceAtLeast(256)
        val pcmDataSize = numSamples * 2
        val buf = ByteBuffer.allocate(44 + pcmDataSize).order(ByteOrder.LITTLE_ENDIAN)

        // RIFF / WAVE header
        buf.put("RIFF".toByteArray(StandardCharsets.US_ASCII))
        buf.putInt(36 + pcmDataSize)
        buf.put("WAVE".toByteArray(StandardCharsets.US_ASCII))
        buf.put("fmt ".toByteArray(StandardCharsets.US_ASCII))
        buf.putInt(16) // PCM fmt chunk size
        buf.putShort(1) // PCM format
        buf.putShort(1) // Mono
        buf.putInt(SAMPLE_RATE)
        buf.putInt(SAMPLE_RATE * 2) // Byte rate
        buf.putShort(2) // Block align
        buf.putShort(16) // Bits per sample
        buf.put("data".toByteArray(StandardCharsets.US_ASCII))
        buf.putInt(pcmDataSize)

        var phase = 0.0
        val vol = sound.volume.coerceIn(0.05, 0.85)
        val fStart = sound.freqStart.coerceIn(40.0, 4000.0)
        val fEnd = sound.freqEnd.coerceIn(40.0, 4000.0)

        for (i in 0 until numSamples) {
            val t = i.toDouble() / numSamples.toDouble()
            val freq = fStart + (fEnd - fStart) * t
            phase += freq / SAMPLE_RATE.toDouble()
            val frac = phase - kotlin.math.floor(phase)
            val wave = when (sound.waveform.lowercase()) {
                "square" -> if (frac < 0.5) 1.0 else -1.0
                "sawtooth" -> 2.0 * frac - 1.0
                "triangle" -> 1.0 - 4.0 * abs(frac - 0.5)
                else -> sin(2.0 * PI * frac)
            }
            val env = (1.0 - t) * (1.0 - t)
            val sample = (wave * env * vol * 32000.0).toInt().coerceIn(-32767, 32767)
            buf.putShort(sample.toShort())
        }
        return buf.array()
    }

    /**
     * Generates a horizontal strip RGBA PNG tilesheet (tileSize * count x tileSize)
     * matching Defold `.tilesource` tile indices 1..palette.size.
     */
    fun encodeTilePaletteToPng(palette: List<TileDef>, tileSize: Int = 24): ByteArray {
        val safePalette = palette.ifEmpty { com.example.domain.model.TileMap2D.defaultTilePalette() }
        val ts = tileSize.coerceIn(12, 64)
        val width = ts * safePalette.size
        val height = ts
        val pixels = ByteArray(width * height * 4)

        safePalette.forEachIndexed { idx, tile ->
            val fill = parseHexRgba(tile.colorHex)
            val border = parseHexRgba(tile.borderHex)
            val baseX = idx * ts
            for (y in 0 until ts) {
                for (x in 0 until ts) {
                    val rgba = if (tile.hazard) {
                        // Draw crisp triangular spike
                        val half = ts / 2.0
                        val slope = abs(x - half) / half
                        val topY = (slope * (ts - 3)).toInt() + 2
                        when {
                            y < topY -> intArrayOf(0, 0, 0, 0)
                            y <= topY + 2 -> border
                            else -> fill
                        }
                    } else {
                        when {
                            y < 3 -> border
                            x == 0 || x == ts - 1 || y == ts - 1 -> intArrayOf(
                                (fill[0] * 0.55).toInt(),
                                (fill[1] * 0.55).toInt(),
                                (fill[2] * 0.55).toInt(),
                                255
                            )
                            else -> fill
                        }
                    }
                    val pOffset = (y * width + (baseX + x)) * 4
                    pixels[pOffset] = rgba[0].toByte()
                    pixels[pOffset + 1] = rgba[1].toByte()
                    pixels[pOffset + 2] = rgba[2].toByte()
                    pixels[pOffset + 3] = rgba[3].toByte()
                }
            }
        }
        return encodeRgbaToPng(width, height, pixels)
    }

    fun encodeRgbaToPng(width: Int, height: Int, rgbaBytes: ByteArray): ByteArray {
        val rawScanlines = ByteArray(height * (1 + width * 4))
        var dst = 0
        for (y in 0 until height) {
            rawScanlines[dst++] = 0 // Filter none
            val srcRow = y * width * 4
            System.arraycopy(rgbaBytes, srcRow, rawScanlines, dst, width * 4)
            dst += width * 4
        }

        val compressed = ByteArrayOutputStream().apply {
            val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
            deflater.setInput(rawScanlines)
            deflater.finish()
            val tmp = ByteArray(1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(tmp)
                write(tmp, 0, n)
            }
            deflater.end()
        }.toByteArray()

        val png = ByteArrayOutputStream()
        png.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val ihdr = ByteBuffer.allocate(13).apply {
            putInt(width)
            putInt(height)
            put(8)
            put(6)
            put(0)
            put(0)
            put(0)
        }.array()
        writeChunk(png, "IHDR", ihdr)
        writeChunk(png, "IDAT", compressed)
        writeChunk(png, "IEND", ByteArray(0))
        return png.toByteArray()
    }

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(StandardCharsets.US_ASCII)
        out.write(ByteBuffer.allocate(4).putInt(data.size).array())
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }.value
        out.write(ByteBuffer.allocate(4).putInt(crc.toInt()).array())
    }

    private fun parseHexRgba(hex: String): IntArray {
        val clean = hex.trim().removePrefix("#")
        return try {
            if (clean.length == 6) {
                intArrayOf(
                    clean.substring(0, 2).toInt(16),
                    clean.substring(2, 4).toInt(16),
                    clean.substring(4, 6).toInt(16),
                    255
                )
            } else {
                intArrayOf(51, 65, 85, 255)
            }
        } catch (_: Exception) {
            intArrayOf(51, 65, 85, 255)
        }
    }
}
