package com.zelvior.keyboard

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.View

/**
 * Crisp, iOS-style tactile feedback.
 *
 * A key press is a single very short tick (about 8 ms); space/enter and
 * caps-lock are stronger. Everything is guarded so the same code runs on
 * Android 5 (API 21) through the latest releases.
 */
object Haptics {

    @Suppress("DEPRECATION") // Legacy VIBRATOR_SERVICE string is intentional (minSdk 21).
    fun tick(view: View, strong: Boolean = false, enabled: Boolean = true) {
        if (!enabled) return
        try {
            // Legacy String overload: the Class overload needs API 23.
            val vibrator =
                view.context.getSystemService(Context.VIBRATOR_SERVICE)
                    as? Vibrator ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val duration = if (strong) 18L else 8L
                val amplitude =
                    if (strong) VibrationEffect.DEFAULT_AMPLITUDE else 28
                vibrator.vibrate(
                    VibrationEffect.createOneShot(duration, amplitude)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(if (strong) 14L else 6L)
            }
        } catch (_: Exception) {
            // Haptics must never crash typing.
        }
    }

    fun doubleClick(view: View, enabled: Boolean = true) {
        if (!enabled) return
        tick(view, strong = true, enabled = true)
        view.postDelayed({ tick(view, strong = true, enabled = true) }, 70L)
    }
}
