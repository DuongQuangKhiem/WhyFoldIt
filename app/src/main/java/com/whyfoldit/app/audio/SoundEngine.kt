package com.whyfoldit.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
            val durationSec = 0.55f
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            val rnd = Random(System.currentTimeMillis())

            for (i in 0 until count) {
                val t = i.toFloat() / SAMPLE_RATE
                // Sharp OLED pop + glass shatter noise bursts + low hinge thud
                val thud = sin(2.0 * PI * 95.0 * t) * exp(-t * 18.0) * 0.7
                val snap = if (t < 0.04f) (rnd.nextFloat() * 2f - 1f) * exp(-t * 60.0) * 0.95 else 0.0
                val crackle = if (t in 0.03f..0.38f && rnd.nextFloat() < 0.15f) {
                    (rnd.nextFloat() * 2f - 1f) * exp(-(t - 0.03) * 7.0) * 0.65
                } else 0.0
                val highRing = sin(2.0 * PI * 3200.0 * t) * exp(-t * 30.0) * 0.25

                val sample = (thud + snap + crackle + highRing).coerceIn(-1.0, 1.0)
                pcm[i] = (sample * Short.MAX_VALUE * 0.9).toInt().toShort()
            }
            playPcm(pcm)
        }
    }

    fun playAccordionChord(scope: CoroutineScope, freqs: List<Float>, intensity: Float) {
        if (intensity < 0.05f || freqs.isEmpty()) return
        scope.launch(Dispatchers.Default) {
            val durationSec = 0.14f
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            val amp = intensity.coerceIn(0.1f, 0.85f)

            for (i in 0 until count) {
                val t = i.toFloat() / SAMPLE_RATE
                val env = when {
                    t < 0.015f -> t / 0.015f
                    t > durationSec - 0.03f -> (durationSec - t) / 0.03f
                    else -> 1f
                }
                var sum = 0.0
                for (f in freqs) {
                    // Reed-like harmonic blend
                    val fund = sin(2.0 * PI * f * t)
                    val harm2 = sin(2.0 * PI * f * 2.0 * t) * 0.45
                    val harm3 = sin(2.0 * PI * f * 3.0 * t) * 0.22
                    sum += (fund + harm2 + harm3) / 1.67
                }
                val sample = (sum / freqs.size * env * amp).coerceIn(-1.0, 1.0)
                pcm[i] = (sample * Short.MAX_VALUE * 0.75).toInt().toShort()
            }
            playPcm(pcm)
        }
    }

    fun playChime(scope: CoroutineScope, freq: Float = 880f) {
        scope.launch(Dispatchers.Default) {
            val durationSec = 0.35f
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toFloat() / SAMPLE_RATE
                val wave = sin(2.0 * PI * freq * t) + 0.3 * sin(2.0 * PI * freq * 2.0 * t)
                val env = exp(-t * 8.0)
                pcm[i] = (wave * env * 0.35 * Short.MAX_VALUE).toInt().toShort()
            }
            playPcm(pcm)
        }
    }

    fun playBeep(scope: CoroutineScope, freq: Float = 1000f, durationSec: Float = 0.08f) {
        scope.launch(Dispatchers.Default) {
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toFloat() / SAMPLE_RATE
                val env = if (t > durationSec - 0.015f) (durationSec - t) / 0.015f else 1f
                val wave = sin(2.0 * PI * freq * t) * env * 0.45
                pcm[i] = (wave * Short.MAX_VALUE).toInt().toShort()
            }
            playPcm(pcm)
        }
    }

    fun playExplosion(scope: CoroutineScope) {
        scope.launch(Dispatchers.Default) {
            val durationSec = 0.8f
            val count = (SAMPLE_RATE * durationSec).toInt()
            val pcm = ShortArray(count)
            val rnd = Random(System.currentTimeMillis())
            var lowPass = 0.0
            for (i in 0 until count) {
                val t = i.toFloat() / SAMPLE_RATE
                val noise = rnd.nextFloat() * 2.0 - 1.0
                lowPass = lowPass * 0.88 + noise * 0.12
                val boom = sin(2.0 * PI * (70.0 - 40.0 * t) * t) * exp(-t * 4.5)
                val sample = ((lowPass * 1.4 + boom * 0.8) * exp(-t * 3.5)).coerceIn(-1.0, 1.0)
                pcm[i] = (sample * Short.MAX_VALUE * 0.9).toInt().toShort()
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
            // Ignore audio hardware contention
        }
    }
}

object HapticHelper {
    fun vibrateImpact(context: Context, durationMs: Long = 120L) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Throwable) {
            // Ignore if vibrator unavailable
        }
    }
}
