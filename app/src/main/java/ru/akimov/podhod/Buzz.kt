package ru.akimov.podhod

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator

/** Вибрация, по которой событие узнаётся не глядя. */
object Buzz {
    var on = true
    private var v: Vibrator? = null

    fun init(c: Context) {
        v = c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private fun go(vararg t: Long) {
        val x = v
        if (!on || x == null || !x.hasVibrator()) return
        try {
            x.vibrate(
                VibrationEffect.createWaveform(
                    t,
                    IntArray(t.size) { if (it % 2 == 0) 0 else 190 },
                    -1,
                )
            )
        } catch (e: Exception) {}
    }

    /** Звук к касанию: ставит Activity. */
    var play: ((String, Float) -> Unit)? = null

    fun click() {
        play?.invoke("tap", 0.35f)
    }

    /** Команда принята. */
    fun tap() {
        go(0, 14)
        play?.invoke("strip", 0.5f)
    }

    /** Команду нельзя выполнить. */
    fun no() {
        go(0, 60, 50, 60)
        play?.invoke("no", 0.5f)
    }

    /** Тревога: три коротких. */
    fun alarm() = go(0, 70, 60, 70, 60, 70)

    /** Кто-то вызывает: один длинный. */
    fun call() = go(0, 260)
}
