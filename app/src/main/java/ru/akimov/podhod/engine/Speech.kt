package ru.akimov.podhod.engine

/**
 * Собирает фразу эфира из записанных кусочков: слова, позывной, числа, буквы рулёжек. keys — то,
 * что есть в записи голоса. Кусочек "#25" — число, "@M" — буква.
 */
class Speech(private val keys: Set<String>) {
    /** Кусочек записи или пауза в миллисекундах, если key == null. */
    class Bit(val key: String?, val ms: Int = 0)

    private val long = keys.maxOfOrNull { it.count { c -> c == ' ' } + 1 } ?: 1

    private fun key(s: String) =
        s.lowercase().replace(Regex("[^0-9a-zа-яё+ -]"), " ").replace(Regex("\\s+"), " ").trim()

    /** null — слишком много незнакомых слов, такое лучше не читать вовсе. */
    fun plan(text: String): List<Bit>? {
        val r = ArrayList<Bit>()
        var known = 0
        var lost = 0
        var runway = false
        for (part in
            text
                .replace(Regex("[«»\"()]"), "")
                .replace(Regex("(\\p{L})-([0-9])"), "$1 $2")
                .split(Regex("(?<=[.!?:;…])\\s+|(?<=,)\\s+|\\s→\\s|\\s—\\s"))) {
            if (part.isBlank()) continue
            val w =
                part.trim().trimEnd('.', ',', '!', '?', ':', ';', '…').split(Regex("\\s+")).filter {
                    it.isNotBlank()
                }
            var i = 0
            while (i < w.size) {
                val num =
                    Regex("([A-ZА-Я]*)([0-9]+)([A-ZА-Яа-я]?)").matchEntire(w[i].trimEnd(',', '.'))
                val dec = Regex("([0-9]+),([0-9]+)").matchEntire(w[i])
                if (num != null) {
                    val (a, n, z) = num.destructured
                    for (c in a) r += Bit("@$c")
                    number(n, runway || n.startsWith("0") && n.length > 1, r)
                    if (z.isNotEmpty())
                        r +=
                            Bit(
                                if (z[0] in "LЛ") "@LL"
                                else if (z[0] in "RП") "@RR"
                                else if (z[0] in "CЦ") "@CC" else "@${z.uppercase()}"
                            )
                    known++
                    runway = false
                    i++
                    continue
                }
                if (dec != null) {
                    number(dec.groupValues[1], false, r)
                    number(dec.groupValues[2], false, r)
                    known++
                    i++
                    continue
                }
                var hit = 0
                for (k in minOf(long, w.size - i) downTo 1) {
                    val q = key(w.subList(i, i + k).joinToString(" "))
                    if (q.isNotEmpty() && q in keys) {
                        r += Bit(q)
                        hit = k
                        break
                    }
                }
                if (hit > 0) {
                    runway =
                        w[i + hit - 1].lowercase().let { q ->
                            q.startsWith("полос") || q == "впп"
                        } ||
                            w[i + hit - 1].lowercase() == "runway" ||
                            w[i + hit - 1].lowercase() in listOf("на", "с") &&
                                Regex("[0-9]{2}[A-ZЛПЦ]?")
                                    .matches(w.getOrNull(i + hit)?.trimEnd('.', ',') ?: "")
                    known += hit
                    i += hit
                } else {
                    val c = w[i].trim(',', '.')
                    if (c.length == 1 && "@$c" in keys) {
                        r += Bit("@$c")
                        known++
                    } else if (key(c).isNotEmpty()) lost++
                    i++
                }
            }
            r += Bit(null, if (part.trim().endsWith(",")) 70 else 190)
        }
        while (r.isNotEmpty() && r.last().key == null) r.removeAt(r.size - 1)
        return if (r.isEmpty() || lost * 4 > known) null else r
    }

    private fun number(n: String, digits: Boolean, r: ArrayList<Bit>) {
        val v = n.toLongOrNull() ?: return
        val eng = "#20" !in keys
        if (digits || eng || v > 9999) {
            for (c in n) r += Bit("#$c")
            return
        }
        var x = v.toInt()
        if (x >= 1000) {
            r += Bit("#${x / 1000 * 1000}")
            x %= 1000
            if (x == 0) return
        }
        if (x >= 100) {
            r += Bit("#${x / 100 * 100}")
            x %= 100
            if (x == 0) return
        }
        r += Bit("#$x")
    }
}

/** Записи одного голоса: сжатые кусочки по восемь тысяч отсчётов в секунду. */
class VoiceBank(index: String, private val data: ByteArray) {
    private val at = HashMap<String, IntArray>()

    init {
        for (l in index.lines()) {
            val p = l.split('\t')
            if (p.size == 3) at[p[0]] = intArrayOf(p[1].toInt(), p[2].toInt())
        }
    }

    val speech = Speech(at.keys)

    fun read(key: String): ShortArray? {
        val (o, n) = at[key] ?: return null
        val r = ShortArray(n)
        var p = 0
        var i = 0
        for (k in 0 until n) {
            val b = data[o + k / 2].toInt()
            val c = if (k and 1 == 0) b and 15 else b shr 4 and 15
            val st = STEP[i]
            var v = st shr 3
            if (c and 4 != 0) v += st
            if (c and 2 != 0) v += st shr 1
            if (c and 1 != 0) v += st shr 2
            p = (if (c and 8 != 0) p - v else p + v).coerceIn(-32768, 32767)
            i = (i + MOVE[c and 7]).coerceIn(0, 88)
            r[k] = p.toShort()
        }
        return r
    }

    /** Вся фраза одним куском. */
    fun say(text: String): ShortArray? {
        val b = speech.plan(text) ?: return null
        val l =
            b.map { if (it.key == null) ShortArray(it.ms * 8) else read(it.key) ?: ShortArray(0) }
        // Кусочки внутри одной фразы чуть наезжают друг на друга, чтобы речь не рубилась.
        val gap = 24 * 8
        val out = ShortArray(l.sumOf { it.size } + 8)
        var n = 0
        for ((k, s) in l.withIndex()) {
            val join =
                if (k > 0 && b[k].key != null && b[k - 1].key != null) minOf(gap, s.size, n) else 0
            n -= join
            for (j in s.indices) out[n + j] = (out[n + j] + s[j]).coerceIn(-32768, 32767).toShort()
            n += s.size
        }
        return out.copyOf(n)
    }

    private companion object {
        val MOVE = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8)
        val STEP =
            intArrayOf(
                7,
                8,
                9,
                10,
                11,
                12,
                13,
                14,
                16,
                17,
                19,
                21,
                23,
                25,
                28,
                31,
                34,
                37,
                41,
                45,
                50,
                55,
                60,
                66,
                73,
                80,
                88,
                97,
                107,
                118,
                130,
                143,
                157,
                173,
                190,
                209,
                230,
                253,
                279,
                307,
                337,
                371,
                408,
                449,
                494,
                544,
                598,
                658,
                724,
                796,
                876,
                963,
                1060,
                1166,
                1282,
                1411,
                1552,
                1707,
                1878,
                2066,
                2272,
                2499,
                2749,
                3024,
                3327,
                3660,
                4026,
                4428,
                4871,
                5358,
                5894,
                6484,
                7132,
                7845,
                8630,
                9493,
                10442,
                11487,
                12635,
                13899,
                15289,
                16818,
                18500,
                20350,
                22385,
                24623,
                27086,
                29794,
                32767,
            )
    }
}
