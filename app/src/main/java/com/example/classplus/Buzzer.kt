package com.example.classplus

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

// Talks to the phone's vibration motor directly, so it works on every key
// (the built-in "text handle" haptic is silent on many phones).
// Half as long again as BaromPlus, except for the repeats of a held key.
@Suppress("DEPRECATION")
internal class Buzzer(context: Context) {
    // Read once, so a key press never waits for the database
    private val strength = level(context)

    private val vibrator: Vibrator? = motor(context)

    private fun buzz(ms: Long) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Motors without amplitude control keep the default; there only the duration differs
            val amplitude = if (v.hasAmplitudeControl()) {
                when (strength) { 0 -> 80; 2 -> 255; else -> 170 }
            } else {
                VibrationEffect.DEFAULT_AMPLITUDE
            }
            v.vibrate(VibrationEffect.createOneShot(ms, amplitude))
        } else {
            v.vibrate(ms)
        }
    }

    fun tap() = buzz(when (strength) { 0 -> 21L; 2 -> 75L; else -> 45L })
    // Kept short, so repeats 100 ms apart are still felt one by one
    fun repeat() = buzz(when (strength) { 0 -> 14L; 2 -> 50L; else -> 30L })
    fun strong() = buzz(when (strength) { 0 -> 45L; 2 -> 150L; else -> 90L })

    companion object {
        val levelNames = listOf("کم", "متوسط", "زیاد")

        private fun motor(context: Context): Vibrator? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }

        fun hasStrengthControl(c: Context) =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && motor(c)?.hasAmplitudeControl() == true

        // 0 = low, 1 = medium, 2 = high
        fun level(c: Context) = store(c).getString("vib_level", "1")?.toIntOrNull()?.coerceIn(0, 2) ?: 1
        fun setLevel(c: Context, level: Int) = store(c).edit().putString("vib_level", level.toString()).apply()
    }
}
