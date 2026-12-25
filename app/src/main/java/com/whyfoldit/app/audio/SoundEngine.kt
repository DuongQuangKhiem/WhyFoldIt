package com.whyfoldit.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

object SoundEngine {
    private const val SAMPLE_RATE = 44100

    fun playGlassCrack(scope: CoroutineScope) {
        scope.launch(Dispatchers.Default) {
            val durationSec = 0.45f
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            val rnd = Random(System.currentTimeMillis())

            for (i in 0 until count) {
                val t = i.toFloat() / SAMPLE_RATE
                val thud = sin(2.0 * PI * 95.0 * t) * exp(-t * 18.0) * 0.65
                val snap = if (t < 0.035f) (rnd.nextFloat() * 2f - 1f) * exp(-t * 65.0) * 0.9 else 0.0
                val crackle = if (t in 0.03f..0.32f && rnd.nextFloat() < 0.14f) {
                    (rnd.nextFloat() * 2f - 1f) * exp(-(t - 0.03) * 8.0) * 0.55
                } else 0.0

                val sample = (thud + snap + crackle).coerceIn(-1.0, 1.0)
                pcm[i] = (sample * Short.MAX_VALUE * 0.85).toInt().toShort()
            }
            playPcm(pcm)
        }
    }

    private fun playPcm(pcm: ShortArray) {
        try {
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
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep((pcm.size * 1000L) / SAMPLE_RATE + 40L)
            track.release()
        } catch (_: Throwable) {
            // Ignore audio contention
        }
    }
}
