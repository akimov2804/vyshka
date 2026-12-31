package ru.akimov.podhod

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import ru.akimov.podhod.engine.Career

class Store(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("career", Context.MODE_PRIVATE)
    var career = Career.load(prefs.getString("save", null))
        private set

    /** Растёт, когда приложение свернули: смена встаёт на паузу. */
    val background = mutableIntStateOf(0)

    fun save() {
        prefs.edit().putString("save", career.save()).apply()
        Widget.refresh(ctx)
    }

    fun reset() {
        career = Career()
        shift = null
        save()
    }

    /**
     * Недоигранная смена: начало и команды. Пишется каждые две секунды, стирается, когда смену
     * сдали.
     */
    var shift: String? = prefs.getString("shift", null)
        set(v) {
            field = v
            prefs.edit().putString("shift", v).apply()
        }

    /** Карьера из файла. false — это не наш файл. */
    fun load(text: String): Boolean {
        if (!text.startsWith("v=2") || "\nexp=" !in text) return false
        career = Career.load(text)
        shift = null
        save()
        return true
    }
}
