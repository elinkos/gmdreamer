package com.example.platform.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.domain.model.SynthSound2D
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

/**
 * Zero-dependency Android PCM chiptune SFX previewer for the Scene/Audio Editor.
 */
object AndroidSynthPlayer {

    suspend fun play(sound: SynthSound2D) = withContext(Dispatchers.Default) {
        try {
            val sampleRate = 22050
            val durSec = sound.duration.coerceIn(0.04, 1.2)
            val numSamples = (sampleRate * durSec).toInt().coerceAtLeast(256)
            val pcm = ShortArray(numSamples)

            val f0 = sound.freqStart.coerceIn(60.0, 3000.0)
            val f1 = sound.freqEnd.coerceIn(60.0, 3000.0)
            val vol = sound.volume.coerceIn(0.05, 0.6)

            var phase = 0.0
            for (i in 0 until numSamples) {
                val t = i.toDouble() / numSamples.toDouble()
                val freq = f0 + (f1 - f0) * t
                phase += 2.0 * PI * freq / sampleRate
                val rawWave = when (sound.waveform.lowercase()) {
                    "square" -> if (sin(phase) >= 0.0) 1.0 else -1.0
                    "sawtooth" -> ((phase / PI) % 2.0) - 1.0
                    "triangle" -> (2.0 / PI) * kotlin.math.asin(sin(phase))
                    else -> sin(phase)
                }
                val env = (1.0 - t) * (1.0 - t)
                pcm[i] = (rawWave * env * vol * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
            }

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()
            kotlinx.coroutines.delay((durSec * 1000).toLong() + 60L)
            track.stop()
            track.release()
        } catch (_: Exception) {
            // Audio preview failure should never crash the editor
        }
    }
}
