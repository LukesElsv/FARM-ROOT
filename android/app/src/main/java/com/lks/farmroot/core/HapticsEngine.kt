package com.lks.farmroot.core

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.Executors
import kotlin.math.roundToInt

enum class HapticPattern(val timingsMs: LongArray) {
    TAP(longArrayOf(0, 22)),
    TICK(longArrayOf(0, 12)),
    SLIDE_TICK(longArrayOf(0, 9)),
    TOGGLE(longArrayOf(0, 24, 60, 34)),
    SELECT(longArrayOf(0, 20, 45, 20, 45, 38)),
    SUCCESS(longArrayOf(0, 32, 65, 32, 65, 64)),
    ERROR(longArrayOf(0, 75, 55, 75, 55, 115)),
    DEEP(longArrayOf(0, 38, 42, 38, 42, 52, 62, 72, 92, 115)),
    DRAWER(longArrayOf(0, 26, 52, 42))
}

class HapticsEngine(context: Context, private val prefs: AppPrefs) {
    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (_: Throwable) {
        null
    }

    private val vibratorReady: Boolean = try {
        vibrator?.hasVibrator() == true
    } catch (_: Throwable) {
        false
    }

    private val hasAmpControl: Boolean = try {
        vibratorReady && vibrator?.hasAmplitudeControl() == true
    } catch (_: Throwable) {
        false
    }

    private val hapticsExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "farmroot-haptics").apply { isDaemon = true }
    }

    @Volatile private var lastTickAt = 0L
    @Volatile private var lastSlideTickAt = 0L

    fun hasVibrator(): Boolean = vibratorReady

    fun play(pattern: HapticPattern, intensityOverride: Int? = null) {
        if (!prefs.hapticEnabled || !vibratorReady) return
        val intensity = intensityOverride ?: prefs.hapticIntensity
        if (intensity <= 0) return
        val vib = vibrator ?: return
        hapticsExecutor.execute {
            try {
                if (pattern == HapticPattern.SLIDE_TICK && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && intensity >= 45) {
                    vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                    return@execute
                }
                val f = 0.35 + (intensity / 100.0) * 1.35
                val scaled = LongArray(pattern.timingsMs.size) { idx ->
                    val raw = pattern.timingsMs[idx]
                    if (idx == 0) 0L
                    else if (idx % 2 == 1) maxOf(1L, (raw * f).roundToInt().toLong())
                    else maxOf(1L, (raw * (0.8 + f * 0.25)).roundToInt().toLong())
                }
                val amp = ((intensity / 100.0) * 255.0).roundToInt().coerceIn(1, 255)
                val amps = IntArray(scaled.size) { idx ->
                    if (idx == 0 || idx % 2 == 0) 0 else amp
                }
                val effect = if (hasAmpControl) {
                    VibrationEffect.createWaveform(scaled, amps, -1)
                } else {
                    VibrationEffect.createWaveform(scaled, -1)
                }
                vib.vibrate(effect)
            } catch (_: Throwable) {
            }
        }
    }

    fun tick(intensityOverride: Int? = null) {
        val now = System.currentTimeMillis()
        if (now - lastTickAt > 55L) {
            lastTickAt = now
            play(HapticPattern.TICK, intensityOverride)
        }
    }

    fun slideTick() {
        val now = System.currentTimeMillis()
        if (now - lastSlideTickAt > 32L) {
            lastSlideTickAt = now
            play(HapticPattern.SLIDE_TICK)
        }
    }
}

