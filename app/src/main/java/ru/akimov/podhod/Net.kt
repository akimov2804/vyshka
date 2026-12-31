package ru.akimov.podhod

import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import ru.akimov.podhod.engine.Light
import ru.akimov.podhod.engine.Wx

/** Погода сейчас в городе аэропорта. Источник — open-meteo.com, без ключа. */
class Now(val wx: Wx, val wind: Int, val light: Light, val temp: Int)

object Net {
    private val at =
        mapOf(
            "oms" to (54.97 to 73.31),
            "kzn" to (55.61 to 49.28),
            "sev" to (71.70 to 128.90),
            "nsk" to (69.31 to 87.33),
            "led" to (59.80 to 30.26),
            "svx" to (56.74 to 60.80),
            "aer" to (43.45 to 39.96),
            "vvo" to (43.40 to 132.15),
            "svo" to (55.97 to 37.41),
            "vko" to (55.59 to 37.26),
            "dme" to (55.41 to 37.91),
            "bkv" to (55.62 to 38.06),
        )

    fun parse(s: String): Now? {
        fun num(k: String) =
            Regex("\"$k\":(-?[0-9.]+)")
                .find(s.substringAfter("\"current\":", ""))
                ?.groupValues
                ?.get(1)
                ?.toDoubleOrNull()
        val code = num("weather_code")?.toInt() ?: return null
        val wx =
            when (code) {
                45,
                48 -> Wx.FOG
                in 51..67,
                in 80..82 -> Wx.RAIN
                in 71..77,
                85,
                86 -> Wx.SNOW
                in 95..99 -> Wx.STORM
                else -> Wx.CLEAR
            }
        return Now(
            wx,
            (num("wind_speed_10m") ?: 4.0).roundToInt(),
            if (num("is_day") == 0.0) Light.NIGHT else Light.DAY,
            (num("temperature_2m") ?: 0.0).roundToInt(),
        )
    }

    private val zone = mapOf("oms" to 6, "sev" to 9, "nsk" to 7, "svx" to 5, "vvo" to 10)

    /** Насколько плотно летают в этот час: ночью редко, утром и вечером густо. */
    fun flow(id: String, max: Int): Int {
        val h = ((System.currentTimeMillis() / 3_600_000L) % 24 + (zone[id] ?: 3)).toInt() % 24
        val k =
            when (h) {
                in 1..4 -> 0.25
                in 5..6 -> 0.6
                in 7..10 -> 1.0
                in 11..15 -> 0.8
                in 16..21 -> 1.0
                else -> 0.55
            }
        return (max * k).roundToInt().coerceIn(1, max)
    }

    /**
     * Позывные бортов, которые сейчас летят рядом с аэропортом. Источник — opensky-network.org; над
     * Россией приёмников мало, список бывает пустым.
     */
    fun flights(id: String, done: (List<String>) -> Unit) = thread {
        val (la, lo) = at.getValue(id)
        done(
            try {
                val c =
                    URL(
                            "https://opensky-network.org/api/states/all?lamin=${la - 1.6}&lomin=${lo - 2.6}&lamax=${la + 1.6}&lomax=${lo + 2.6}"
                        )
                        .openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                try {
                    calls(c.inputStream.bufferedReader().readText())
                } finally {
                    c.disconnect()
                }
            } catch (e: Exception) {
                emptyList()
            }
        )
    }

    fun calls(s: String) =
        Regex("\\[\"[0-9a-f]{6}\",\"([A-Z]{3}[0-9]{1,4}[A-Z]?) *\"")
            .findAll(s)
            .map { it.groupValues[1] }
            .distinct()
            .take(40)
            .toList()

    /** Ответ приходит в чужом потоке: null — сети нет или сервер не ответил. */
    fun now(id: String, done: (Now?) -> Unit) = thread {
        val (la, lo) = at.getValue(id)
        done(
            try {
                val c =
                    URL(
                            "https://api.open-meteo.com/v1/forecast?latitude=$la&longitude=$lo&current=temperature_2m,weather_code,wind_speed_10m,is_day&wind_speed_unit=ms"
                        )
                        .openConnection() as HttpURLConnection
                c.connectTimeout = 6000
                c.readTimeout = 6000
                try {
                    parse(c.inputStream.bufferedReader().readText())
                } finally {
                    c.disconnect()
                }
            } catch (e: Exception) {
                null
            }
        )
    }
}
