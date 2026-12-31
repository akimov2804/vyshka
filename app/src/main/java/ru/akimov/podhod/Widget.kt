package ru.akimov.podhod

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import ru.akimov.podhod.engine.Career
import ru.akimov.podhod.engine.Daily

/** Виджет на рабочий стол: что за смена дня сегодня и сколько дней подряд вы играете. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        for (i in ids) m.updateAppWidget(i, view(c))
    }

    companion object {
        fun today() =
            java.util.Calendar.getInstance().let {
                (it.timeInMillis + it.timeZone.getOffset(it.timeInMillis)) / 86_400_000L
            }

        private fun view(c: Context): RemoteViews {
            val d = Daily(today())
            val k =
                Career.load(
                    c.getSharedPreferences("career", Context.MODE_PRIVATE).getString("save", null)
                )
            val best = k.daily["${today()}"]
            val v = RemoteViews(c.packageName, R.layout.widget)
            v.setTextViewText(R.id.w_title, "Смена дня: ${d.airport.name}")
            v.setTextViewText(
                R.id.w_line,
                "${d.light.ru}, ${d.wx.ru}. ${d.twists.joinToString(" и ") { it.title }}",
            )
            val on = "${today() - 1}" in k.daily || best != null
            v.setTextViewText(
                R.id.w_streak,
                if (best != null) "Сегодня $best из 100, дней подряд: ${k.streak}"
                else if (on && k.streak > 0) "Ещё не сыграна, серия ${k.streak}"
                else "Ещё не сыграна",
            )
            v.setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(
                    c,
                    0,
                    Intent(c, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            return v
        }

        fun refresh(c: Context) {
            try {
                val m = AppWidgetManager.getInstance(c)
                val ids = m.getAppWidgetIds(ComponentName(c, Widget::class.java))
                if (ids.isNotEmpty()) for (i in ids) m.updateAppWidget(i, view(c))
            } catch (e: Exception) {}
        }
    }
}
