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
        save()
    }
}
