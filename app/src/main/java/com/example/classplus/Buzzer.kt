package com.example.classplus

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

// Talks to the phone's vibration motor directly, so it works on every key
// (the built-in "text handle" haptic is silent on many phones). Same strengths as BaromPlus.
@Suppress("DEPRECATION")
internal class Buzzer(context: Context) {
    // Read once, so a key press never waits for the database
    private val strength = level(context)

    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }

    private fun buzz(ms: Long) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            v.vibrate(ms)
        }
    }

    fun tap() = buzz(when (strength) { 0 -> 14L; 2 -> 50L; else -> 30L })
    fun strong() = buzz(when (strength) { 0 -> 30L; 2 -> 100L; else -> 60L })

    companion object {
        val levelNames = listOf("کم", "متوسط", "زیاد")

        // 0 = low, 1 = medium, 2 = high
        fun level(c: Context) = store(c).getString("vib_level", "1")?.toIntOrNull()?.coerceIn(0, 2) ?: 1
        fun setLevel(c: Context, level: Int) = store(c).edit().putString("vib_level", level.toString()).apply()
    }
}
