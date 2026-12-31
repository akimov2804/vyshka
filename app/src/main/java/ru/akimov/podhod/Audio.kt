package ru.akimov.podhod

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.SoundPool
import android.speech.tts.TextToSpeech
import java.util.Locale
import java.util.Random
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min
import ru.akimov.podhod.engine.VoiceBank
import ru.akimov.podhod.engine.Who

/** Весь звук: эффекты, эфир из записанных голосов и озвучка сюжета. */
class Audio(private val ctx: Context) {
    // ---------- Настройки ----------
    /** Громкость от нуля до трёх. */
    var fxLevel = 2
    var voxLevel = 2
        set(v) {
            field = v
            if (v == 0) hush()
        }

    /** Кто читает ваши команды: 0 никто, 1 мужской голос, 2 женский. */
    var me = 1
    /** Экипажи слышны слева, наземные службы справа, вы посередине. */
    var stereo = true
    /** Фон: птицы, ночь, дождь, ветер. */
    var ambient = true
    /** Имя своей авиакомпании: записи для него нет, читаем «Борт». */
    var own: String? = null
    /** Читать системным голосом телефона то, чего нет в записи. */
    var voice = false
        set(v) {
            field = v
            if (v && tts == null)
                tts =
                    TextToSpeech(ctx) { s ->
                        ready = s == TextToSpeech.SUCCESS
                        if (ready) tts?.setLanguage(Locale("ru", "RU"))
                    }
        }

    private var tts: TextToSpeech? = null
    private var ready = false
    @Volatile private var deaf = false
    @Volatile private var alive = true

    // ---------- Эффекты ----------
    private val pool =
        SoundPool.Builder()
            .setMaxStreams(18)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
    private val ids = HashMap<String, Int>()
    private val loaded = HashSet<Int>()
    private val loops = HashMap<String, Int>()

    init {
        pool.setOnLoadCompleteListener { _, id, st ->
            if (st == 0) synchronized(loaded) { loaded += id }
        }
        thread {
            try {
                for (f in ctx.assets.list("fx").orEmpty()) ctx.assets.openFd("fx/$f").use {
                    val i = pool.load(it, 1)
                    synchronized(ids) { ids[f.substringBefore('.')] = i }
                }
            } catch (e: Exception) {}
        }
    }

    private fun id(n: String): Int? {
        val i = synchronized(ids) { ids[n] } ?: return null
        return if (synchronized(loaded) { i in loaded }) i else null
    }

    private fun lr(v: Float, pan: Float): Pair<Float, Float> {
        val k = (v * LEVEL[fxLevel]).coerceIn(0f, 1f)
        return k * (1 - pan.coerceIn(0f, 1f) * 0.7f) to k * (1 + pan.coerceIn(-1f, 0f) * 0.7f)
    }

    /** Один звук. pan: −1 слева, 1 справа. */
    fun fx(n: String, v: Float = 1f, pan: Float = 0f, rate: Float = 1f) {
        if (fxLevel == 0 || deaf) return
        val i = id(n) ?: return
        val (l, r) = lr(v, pan)
        if (l + r > 0.01f) pool.play(i, l, r, if (v > 0.6f) 2 else 1, 0, rate.coerceIn(0.5f, 2f))
    }

    /** Длящийся звук: вызывают каждый кадр, ноль его выключает. */
    fun loop(n: String, v: Float, pan: Float = 0f, rate: Float = 1f) {
        val s = loops[n]
        val on = v > 0.012f && fxLevel > 0 && !deaf
        if (!on) {
            if (s != null) {
                pool.stop(s)
                loops.remove(n)
            }
            return
        }
        val (l, r) = lr(v, pan)
        if (s == null) {
            val i = id(n) ?: return
            val k = pool.play(i, l, r, 0, -1, rate)
            if (k != 0) loops[n] = k
        } else {
            pool.setVolume(s, l, r)
            pool.setRate(s, rate.coerceIn(0.5f, 2f))
        }
    }

    fun calm() {
        for (s in loops.values) pool.stop(s)
        loops.clear()
    }

    fun pause(on: Boolean) {
        if (on) pool.autoPause() else pool.autoResume()
    }

    fun alert() = fx("alarm", 0.7f)

    fun call() = fx("call", 0.8f)

    // ---------- Эфир ----------
    private class Job(
        val voice: String,
        val text: String,
        val pitch: Float,
        val at: Long,
        val keep: Boolean,
        val radio: Boolean,
        val pan: Float = 0f,
        val from: String = "",
        val mine: Boolean = false,
    )

    private val queue = LinkedBlockingDeque<Job>()
    private val banks = HashMap<String, VoiceBank?>()
    @Volatile private var track: AudioTrack? = null
    /** Ускоренное время: говорим быстрее. */
    @Volatile var fast = false
    private val radio =
        thread(isDaemon = true) {
            while (alive) try {
                val j = queue.poll(500, TimeUnit.MILLISECONDS) ?: continue
                if (System.currentTimeMillis() - j.at > (if (j.keep) 20000 else 3500)) continue
                speak(j)
                /* Короткая тишина, чтобы две фразы не слились в одну. */ Thread.sleep(140)
            } catch (e: Exception) {}
        }

    private fun bank(n: String) =
        banks.getOrPut(n) {
            try {
                VoiceBank(
                    ctx.assets.open("voice/$n.txt").use { it.readBytes().decodeToString() },
                    ctx.assets.open("voice/$n.bin").use { it.readBytes() },
                )
            } catch (e: Exception) {
                null
            }
        }

    /** Реплика из эфира. from — позывной: у каждого борта свой голос. */
    fun line(
        who: Who,
        from: String,
        text0: String,
        keep: Boolean = false,
        now: Boolean = false,
        minor: Boolean = false,
    ) {
        if (voxLevel == 0 || deaf || who == Who.ATC && me == 0) return
        var text = text0
        own?.let { if (it.isNotBlank()) text = text.replace(it, "Борт") }
        val male = me != 2
        val h = from.hashCode() and 0xffff
        val eng = Regex("[a-z]{3}").containsMatchIn(text)
        val pilots = listOf("denis", "ruslan", if (male) "irina" else "dmitri")
        val (v, p) =
            when {
                eng -> "alan" to if (who == Who.ATC) 1.06f else 0.92f + h % 5 * 0.03f
                who == Who.ATC -> (if (male) "dmitri" else "irina") to 1f
                who == Who.PILOT -> pilots[h % if (h % 5 == 0) 3 else 2] to 0.93f + h % 8 * 0.02f
                else -> "irina" to if (male) 1.05f else 0.94f
            }
        // Служебные сообщения не перебивают экипажи, лишнее в забитом эфире пропускаем.
        if (!keep && (who == Who.INFO || who == Who.ALERT) && queue.size > 0) return
        // Голос не должен отставать от того, что видно на поле: ждать могут не больше двух реплик,
        // старые уступают новым.
        // Борту уже ответили: его просьбу в очереди не дочитываем.
        if (who == Who.ATC) queue.removeAll { !it.keep && it.from.isNotEmpty() && it.from in text }
        // Ответ с ошибкой звучит первым: его ещё надо успеть поправить.
        // В плотном эфире первыми уступают ваши же команды и верные ответы: просьбы экипажей
        // важнее.
        if ((minor || who == Who.ATC) && !keep && queue.size > 0) return
        if (keep || now) queue.removeAll { !it.keep }
        else
            while (queue.size > 1) {
                val old =
                    queue.firstOrNull { !it.keep && it.mine }
                        ?: queue.firstOrNull { !it.keep }
                        ?: break
                if (!queue.remove(old)) break
            }
        queue.add(
            Job(
                v,
                text,
                p,
                System.currentTimeMillis(),
                keep,
                who != Who.INFO && who != Who.ALERT,
                if (!stereo) 0f
                else if (who == Who.PILOT) -0.6f else if (who == Who.INFO) 0.6f else 0f,
                if (who == Who.PILOT) from else "",
                minor || who == Who.ATC,
            )
        )
    }

    private fun speak(j: Job) {
        val s =
            bank(j.voice)?.say(j.text) ?: bank("denis")?.say(j.text) ?: bank("irina")?.say(j.text)
        if (s == null) {
            if (voice && ready && !deaf) {
                tts?.setPitch(j.pitch * 0.9f)
                tts?.setSpeechRate(1.25f)
                tts?.speak(j.text, TextToSpeech.QUEUE_FLUSH, null, "x")
                Thread.sleep(300)
                while (tts?.isSpeaking == true && !deaf) Thread.sleep(80)
            }
            return
        }
        val n = 900
        val tail = 1100
        val out = ShortArray(s.size + n + tail)
        val r = Random()
        var a = 0.0
        // Щелчок тангенты, шипение несущей, речь и хвост шумоподавителя.
        for (k in out.indices) {
            val x = if (k in n until n + s.size) s[k - n].toInt() else 0
            a = a * 0.55 + r.nextGaussian() * 0.45
            val end = k >= n + s.size
            val z = if (!j.radio) 90.0 else if (end) 1500.0 else 330.0
            val click =
                if (j.radio && k < 60) (if (k % 14 < 7) 5200 else -5200) * (60 - k) / 60 else 0
            out[k] = (x * 0.92 + a * z + click).toInt().coerceIn(-32000, 32000).toShort()
        }
        for (k in 0 until 80) out[out.size - 1 - k] = (out[out.size - 1 - k] * k / 80).toShort()
        if (deaf || voxLevel == 0) return
        // Скорость всегда обычная, иначе слов не разобрать. Успеваем за счёт того, что лишнее не
        // читаем.
        val rate = (8000 * j.pitch * if (fast) 1.1f else 1f).toInt()
        val t =
            AudioTrack(
                AudioManager.STREAM_MUSIC,
                8000,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                out.size * 2,
                AudioTrack.MODE_STATIC,
            )
        try {
            t.write(out, 0, out.size)
            t.setPlaybackRate(rate)
            LEVEL[voxLevel].let {
                @Suppress("DEPRECATION")
                t.setStereoVolume(
                    it * (1 - max(0f, j.pan) * 0.85f),
                    it * (1 + min(0f, j.pan) * 0.85f),
                )
            }
            track = t
            t.play()
            val end = System.currentTimeMillis() + out.size * 1000L / rate + 400
            while (
                System.currentTimeMillis() < end &&
                    t.playbackHeadPosition < out.size - 40 &&
                    !deaf &&
                    track === t
            ) Thread.sleep(20)
        } finally {
            if (track === t) track = null
            try {
                t.stop()
            } catch (e: Exception) {}
            t.release()
        }
    }

    // ---------- Сюжет ----------
    private var story: MediaPlayer? = null

    /** Прочитать реплику сцены или урока, если для неё есть запись. */
    fun tell(text: String) {
        quiet()
        if (voxLevel == 0 || deaf) return
        try {
            ctx.assets.openFd("say/%08x.ogg".format(text.hashCode())).use { f ->
                val m = MediaPlayer()
                m.setDataSource(f.fileDescriptor, f.startOffset, f.length)
                m.setOnPreparedListener { it.start() }
                m.setVolume(LEVEL[voxLevel], LEVEL[voxLevel])
                m.prepareAsync()
                story = m
            }
        } catch (e: Exception) {}
    }

    fun quiet() {
        try {
            story?.release()
        } catch (e: Exception) {}
        story = null
    }

    /** Пока слушаем микрофон, сами молчим. */
    fun mute(on: Boolean) {
        deaf = on
        if (on) {
            calm()
            hush()
        }
    }

    fun hush() {
        queue.clear()
        track = null
        tts?.stop()
        quiet()
    }

    fun release() {
        alive = false
        hush()
        pool.release()
        tts?.shutdown()
    }

    private companion object {
        val LEVEL = floatArrayOf(0f, 0.4f, 0.7f, 1f)
    }
}
