package com.veigapunk.redline

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.veigapunk.redline.core.Store
import com.veigapunk.redline.game.HapticPort

class PrefsStore(context: Context) : Store {
    private val prefs: SharedPreferences = context.getSharedPreferences("redline", Context.MODE_PRIVATE)
    private var edit: SharedPreferences.Editor? = null

    override fun getInt(key: String, default: Int): Int = try {
        prefs.getInt(key, default)
    } catch (_: ClassCastException) {
        default
    }

    override fun putInt(key: String, value: Int) {
        val e = edit ?: prefs.edit().also { edit = it }
        e.putInt(key, value)
    }

    override fun apply() {
        edit?.apply()
        edit = null
    }
}

class Haptics(context: Context) : HapticPort {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }?.takeIf { it.hasVibrator() }

    private fun buzz(ms: Long, strength: Int) {
        val v = vibrator ?: return
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(ms, if (v.hasAmplitudeControl()) strength else VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        } catch (_: Exception) {
            // Some vendors reject short effects; feedback is optional.
        }
    }

    override fun tick() = buzz(12, 70)
    override fun bump() = buzz(22, 130)
    override fun thud() = buzz(45, 230)
}
