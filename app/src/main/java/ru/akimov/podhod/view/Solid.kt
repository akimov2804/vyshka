package ru.akimov.podhod.view

import kotlin.math.*

/** Треугольники одного предмета. Вершина: место 3, нормаль 3, цвет 3, вид краски 1, рисунок 2. */
class Buf {
    var f = FloatArray(3600)
    var n = 0
    var r = 1f
    var g = 1f
    var b = 1f
    var kind = 0f
    /** Куда поставить то, что добавляем: сдвиг, поворот вокруг вертикали, масштаб. */
    var ox = 0f
    var oy = 0f
    var oz = 0f
    var cs = 1f
    var sn = 0f
    var k = 1f

    fun at(x: Float, y: Float, z: Float, hdg: Float = 0f, scale: Float = 1f): Buf {
        ox = x
        oy = y
        oz = z
        val a = Math.toRadians(hdg.toDouble())
        cs = cos(a).toFloat()
        sn = sin(a).toFloat()
        k = scale
        return this
    }

    fun col(c: Int, kind: Float = 0f): Buf {
        r = (c shr 16 and 255) / 255f
        g = (c shr 8 and 255) / 255f
        b = (c and 255) / 255f
        this.kind = kind
        return this
    }

    fun v(
        x: Float,
        y: Float,
        z: Float,
        nx: Float,
        ny: Float,
        nz: Float,
        u: Float = 0f,
        w: Float = 0f,
    ) {
        if ((n + 1) * 12 > f.size) f = f.copyOf(f.size * 2)
        var i = n * 12
        n++
        f[i++] = ox + (x * cs - z * sn) * k
        f[i++] = oy + y * k
        f[i++] = oz + (x * sn + z * cs) * k
        f[i++] = nx * cs - nz * sn
        f[i++] = ny
        f[i++] = nx * sn + nz * cs
        f[i++] = r
        f[i++] = g
        f[i++] = b
        f[i++] = kind
        f[i++] = u
        f[i] = w
    }

    fun quad(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, uv: FloatArray? = null) {
        val ux = b[0] - a[0]
        val uy = b[1] - a[1]
        val uz = b[2] - a[2]
        val vx = d[0] - a[0]
        val vy = d[1] - a[1]
        val vz = d[2] - a[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
        nx /= l
        ny /= l
        nz /= l
        val p = arrayOf(a, b, c, a, c, d)
        val q = intArrayOf(0, 1, 2, 0, 2, 3)
        for (i in 0..5) v(
            p[i][0],
            p[i][1],
            p[i][2],
            nx,
            ny,
            nz,
            uv?.get(q[i] * 2) ?: 0f,
            uv?.get(q[i] * 2 + 1) ?: 0f,
        )
    }

    private fun p(x: Float, y: Float, z: Float) = floatArrayOf(x, y, z)

    fun box(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) {
        quad(p(x0, y1, z1), p(x1, y1, z1), p(x1, y1, z0), p(x0, y1, z0))
        quad(p(x0, y0, z1), p(x1, y0, z1), p(x1, y1, z1), p(x0, y1, z1))
        quad(p(x1, y0, z0), p(x0, y0, z0), p(x0, y1, z0), p(x1, y1, z0))
        quad(p(x1, y0, z1), p(x1, y0, z0), p(x1, y1, z0), p(x1, y1, z1))
        quad(p(x0, y0, z0), p(x0, y0, z1), p(x0, y1, z1), p(x0, y1, z0))
    }

    /** Тело вращения. st: вдоль, радиус, смещение вверх. up — ось вертикальная, иначе вдоль z. */
    fun lathe(
        x: Float,
        y: Float,
        z: Float,
        st: List<FloatArray>,
        seg: Int,
        up: Boolean,
        color: ((Float) -> Int)? = null,
        skin: Boolean = false,
    ) {
        for (i in 0 until st.size - 1) {
            val a = st[i]
            val b = st[i + 1]
            if (color != null) col(color((a[0] + b[0]) / 2), kind)
            val sl = (a[1] - b[1]) / max(0.001f, abs(b[0] - a[0])) * if (b[0] > a[0]) 1 else -1
            val q = 1 / sqrt(1 + sl * sl)
            for (j in 0 until seg) {
                val t0 = (2 * PI * j / seg).toFloat()
                val t1 = (2 * PI * (j + 1) / seg).toFloat()
                fun e(s: FloatArray, t: Float) {
                    val c = cos(t)
                    val w = sin(t)
                    val u = if (skin) s[0] - st[0][0] else 0f
                    val h = if (skin) w else 0f
                    if (up) v(x + c * s[1], y + s[0], z + w * s[1], c * q, sl * q, w * q, u, h)
                    else v(x + c * s[1], y + s[2] + w * s[1], z + s[0], c * q, w * q, sl * q, u, h)
                }
                e(a, t0)
                e(b, t0)
                e(b, t1)
                e(a, t0)
                e(b, t1)
                e(a, t1)
            }
        }
    }

    /** Неровный ком листвы: нормали от середины, поэтому свет ложится мягко. */
    fun blob(x: Float, y: Float, z: Float, r: Float, seed: Int, fine: Boolean) {
        val a = if (fine) 8 else 6
        val b = if (fine) 5 else 4
        fun e(i: Int, j: Int) {
            val t = (2 * PI * (i % a) / a).toFloat() + j * 0.4f
            val f = (PI * j / b).toFloat()
            val h = ((((i % a) * 31 + j * 17 + seed * 7) * 2654435761L) ushr 8 and 255) / 255f
            val k = if (j == 0 || j == b) 0.92f else 0.86f + h * 0.26f
            val nx = sin(f) * cos(t)
            val ny = cos(f)
            val nz = sin(f) * sin(t)
            v(x + nx * r * k, y + ny * r * k * 0.92f, z + nz * r * k, nx, ny, nz)
        }
        for (j in 0 until b) for (i in 0 until a) {
            if (j > 0) {
                e(i, j)
                e(i + 1, j)
                e(i, j + 1)
            }
            if (j < b - 1) {
                e(i + 1, j)
                e(i + 1, j + 1)
                e(i, j + 1)
            }
        }
    }

    fun add(o: Buf) {
        val s = o.f
        for (i in 0 until o.n) {
            val j = i * 12
            r = s[j + 6]
            g = s[j + 7]
            b = s[j + 8]
            kind = s[j + 9]
            v(s[j], s[j + 1], s[j + 2], s[j + 3], s[j + 4], s[j + 5], s[j + 10], s[j + 11])
        }
    }
}

private class Hull(
    val fw: Float,
    val L: Float,
    val ws: Float,
    val wr: Float,
    val wt: Float,
    val sw: Float,
    val wy: Float,
    val ts: Float,
    val eng: List<Pair<Float, Float>>,
    val er: Float,
    val el: Float,
    val high: Boolean = false,
    val tee: Boolean = false,
    val prop: Boolean = false,
    val tail: Boolean = false,
    val legs: Float = 5f,
)

/**
 * Самолёты, машины и люди. Размеры самолёта те же, что у картинки сверху: сто единиц на всю клетку.
 */
object Models {
    private val hulls =
        mapOf(
            "narrow" to Hull(5.4f, 48f, 48f, 17f, 5f, 19f, -8f, 18f, listOf(15f to -1f), 3.3f, 11f),
            "jet" to Hull(5.6f, 45f, 46f, 16f, 5f, 17f, -6f, 18f, listOf(14f to 0f), 3.2f, 10.5f),
            "wide" to
                Hull(
                    6.2f,
                    49f,
                    49f,
                    19f,
                    4.5f,
                    23f,
                    -10f,
                    18f,
                    listOf(15.5f to -2f),
                    4f,
                    12f,
                    legs = 5.6f,
                ),
            "quad" to
                Hull(
                    5.8f,
                    49f,
                    49f,
                    18f,
                    4.5f,
                    24f,
                    -10f,
                    18f,
                    listOf(14f to -3f, 28f to 7f),
                    2.9f,
                    10f,
                ),
            "ga" to
                Hull(
                    4.6f,
                    36f,
                    47f,
                    10f,
                    8f,
                    1f,
                    -13f,
                    16f,
                    emptyList(),
                    2f,
                    8f,
                    high = true,
                    legs = 5f,
                ),
            "an2" to
                Hull(
                    6.4f,
                    38f,
                    49f,
                    10f,
                    9f,
                    0f,
                    -16f,
                    19f,
                    emptyList(),
                    2f,
                    8f,
                    high = true,
                    legs = 5f,
                ),
            "amphib" to
                Hull(
                    6.4f,
                    45f,
                    47f,
                    14f,
                    5f,
                    10f,
                    -6f,
                    18f,
                    listOf(9f to 10f),
                    3.2f,
                    12f,
                    high = true,
                    tee = true,
                ),
            "ruslan" to
                Hull(
                    7.4f,
                    48f,
                    49f,
                    18f,
                    5f,
                    19f,
                    -12f,
                    20f,
                    listOf(14f to -4f, 27f to 3f),
                    3.3f,
                    11f,
                    high = true,
                    legs = 2.4f,
                ),
            "ilyushin" to
                Hull(
                    6.2f,
                    46f,
                    49f,
                    17f,
                    5f,
                    15f,
                    -11f,
                    21f,
                    listOf(13f to -6f, 23f to -1f),
                    2.8f,
                    10f,
                    high = true,
                    tee = true,
                    legs = 2.4f,
                ),
            "yak" to
                Hull(
                    6.6f,
                    43f,
                    47f,
                    15f,
                    6f,
                    2f,
                    -4f,
                    17f,
                    listOf(9.5f to 19f),
                    2.9f,
                    13f,
                    tee = true,
                    tail = true,
                    legs = 3.4f,
                ),
            "tu" to
                Hull(
                    5.2f,
                    49f,
                    44f,
                    16f,
                    5f,
                    21f,
                    -2f,
                    16f,
                    listOf(8.6f to 24f),
                    3f,
                    14f,
                    tee = true,
                    tail = true,
                    legs = 4.2f,
                ),
            "il18" to
                Hull(
                    5.6f,
                    46f,
                    49f,
                    11f,
                    5.5f,
                    3f,
                    -8f,
                    19f,
                    listOf(12f to -8f, 24f to -6f),
                    2.6f,
                    14f,
                    prop = true,
                ),
            "prop" to
                Hull(
                    4.8f,
                    45f,
                    48f,
                    10.5f,
                    6f,
                    2.5f,
                    -9f,
                    19f,
                    listOf(15f to -9f),
                    2.7f,
                    15f,
                    high = true,
                    tee = true,
                    prop = true,
                    legs = 3f,
                ),
            "il14" to
                Hull(
                    5.6f,
                    40f,
                    49f,
                    15f,
                    6f,
                    4f,
                    -9f,
                    19f,
                    listOf(14f to -9f),
                    3.1f,
                    15f,
                    prop = true,
                ),
            "li2" to
                Hull(
                    5.2f,
                    37f,
                    49f,
                    17f,
                    5f,
                    9f,
                    -12f,
                    19f,
                    listOf(13f to -10f),
                    3.1f,
                    15f,
                    prop = true,
                ),
        )
    /** Борт, хвост, полоса. */
    private val paint =
        mapOf(
            "svr" to intArrayOf(0xf4f6f8, 0x1f4f9c, 0xc62f3a),
            "vlg" to intArrayOf(0xf7f7f4, 0x1b8a8f, 0xf2b632),
            "zar" to intArrayOf(0xfbf5ee, 0xe2562b, 0xf3a33a),
            "mrd" to intArrayOf(0xeef0f4, 0x2b2f6b, 0xc9a24a),
            "yml" to intArrayOf(0xf6f5fa, 0x5b3fa0, 0x3fb6c9),
            "azm" to intArrayOf(0xf4f8fb, 0x1586c4, 0xf08a24),
            "aul" to intArrayOf(0xfbf4f6, 0xc2255c, 0xf0a3b8),
            "tga" to intArrayOf(0xf2f6ef, 0x2f7a43, 0xa7cf5a),
            "ynt" to intArrayOf(0xfdf6e3, 0xd99a1c, 0x7d4a12),
            "kur" to intArrayOf(0xe9ebee, 0x59636f, 0xe8622a),
            "ant" to intArrayOf(0xf8f8f8, 0xb51f2e, 0x23272b),
            "lng" to intArrayOf(0xf3f4f7, 0x8f1d6b, 0xe0b13c),
            "ra" to intArrayOf(0xfbfbf8, 0xc5352c, 0x2b4f7d),
            "sps" to intArrayOf(0xf7f7f4, 0xe2562b, 0x1f4f9c),
            "grz" to intArrayOf(0xeceef0, 0x2b3a4a, 0xd99a1c),
            "gos" to intArrayOf(0xffffff, 0x7a1f2b, 0xc9a24a),
            "ssr" to intArrayOf(0xf7f8f8, 0x2a5ea8, 0xc5352c),
            "ret" to intArrayOf(0xe8eaea, 0x1c4f8f, 0x1c4f8f),
            "gld" to intArrayOf(0xf6ecd0, 0xb8862b, 0x7a1f2b),
            "zoo" to intArrayOf(0xfbf3df, 0xd9822b, 0x2b2622),
            "nyr" to intArrayOf(0xf2f7fb, 0xc22f38, 0x2f7a43),
        )
    private val cache = HashMap<String, Buf>()

    /**
     * Ключ: "p kind livery", "gear kind", "flap kind", "spoil kind", "blade", "car w l h цвет",
     * "man цвет", "heli", "rotor". Для своей авиакомпании livery — два цвета через запятую.
     */
    @Synchronized
    fun get(key: String): Buf =
        cache.getOrPut(key) {
            val a = key.split(' ')
            when (a[0]) {
                "p" -> plane(a[1], a[2])
                "gear" -> gear(a[1])
                "flap" -> flap(a[1])
                "spoil" -> spoil(a[1])
                "blade" -> blade(8f)
                "rotor" -> blade(13f)
                "car" -> car(a[1].toFloat(), a[2].toFloat(), a[3].toFloat(), a[4].toInt())
                "man" -> man(a[1].toInt())
                "heli" -> heli()
                "slide" -> slide()
                "belt" -> belt()
                "bag" ->
                    Buf().col(a[1].toInt()).also { it.box(-0.45f, 0f, -0.6f, 0.45f, 0.75f, 0.6f) }
                "stairs" -> stairs()
                "sock" -> sock(a[1].toInt())
                "gun" -> gun()
                "plow" -> plow()
                "moose" -> beast(1.5f, 0x5A3D27)
                "dog" -> beast(0.8f, 0xB98B55)
                else -> Buf()
            }
        }

    fun tint(liv: String): Pair<Long, Long> {
        val c =
            paint[liv]
                ?: liv.split(',').let {
                    intArrayOf(
                        0,
                        it.getOrNull(0)?.toIntOrNull() ?: 0x1f4f9c,
                        it.getOrNull(1)?.toIntOrNull() ?: 0xf2b632,
                    )
                }
        return (0xFF000000 or c[1].toLong()) to (0xFF000000 or c[2].toLong())
    }

    private fun hull(k: String) = hulls[k] ?: hulls.getValue("narrow")

    /** Высота оси фюзеляжа над колёсами. */
    fun axis(k: String) = hull(k).let { it.fw + it.legs }

    fun half(k: String) = hull(k).L

    /** Где стоят винты: x, y, z. */
    fun props(k: String): List<FloatArray> {
        val h = hull(k)
        val y = axis(k)
        return if (k == "ga" || k == "an2") listOf(floatArrayOf(0f, y, -h.L - 0.6f))
        else if (!h.prop) emptyList()
        else
            h.eng.flatMap { (x, z) ->
                listOf(-1, 1).map { floatArrayOf(it * x, engY(h), z - h.el * 0.55f - 1f) }
            }
    }

    /** Откуда бьёт реверс и дым колёс. */
    fun engines(k: String): List<FloatArray> {
        val h = hull(k)
        return h.eng.flatMap { (x, z) ->
            listOf(floatArrayOf(-x, engY(h), z), floatArrayOf(x, engY(h), z))
        }
    }

    fun wheels(k: String): List<FloatArray> {
        val h = hull(k)
        return listOf(
            floatArrayOf(-h.fw - 2.4f, 1f, h.wy + h.wr * 0.8f),
            floatArrayOf(h.fw + 2.4f, 1f, h.wy + h.wr * 0.8f),
        )
    }

    fun span(k: String) = hull(k).ws

    private fun wingY(h: Hull) = h.fw + h.legs + if (h.high) h.fw * 0.82f else -h.fw * 0.55f

    private fun engY(h: Hull) =
        if (h.tail) h.fw + h.legs + 1.6f
        else if (h.prop) wingY(h) + 0.2f
        else if (h.tee && h.eng.firstOrNull()?.first == 9f) wingY(h) + 4.4f
        else wingY(h) - h.er * 0.95f

    private fun p(x: Float, y: Float, z: Float) = floatArrayOf(x, y, z)

    /** Плоскость с толщиной: корень и законцовка, y растёт к концу. */
    private fun foil(
        b: Buf,
        x0: Float,
        y0: Float,
        z0: Float,
        c0: Float,
        x1: Float,
        y1: Float,
        z1: Float,
        c1: Float,
        t0: Float,
        t1: Float,
    ) {
        val a = p(x0, y0 + t0, z0 + c0 * 0.3f)
        val d = p(x1, y1 + t1, z1 + c1 * 0.3f)
        val la = p(x0, y0, z0)
        val ld = p(x1, y1, z1)
        val ta = p(x0, y0, z0 + c0)
        val td = p(x1, y1, z1 + c1)
        val ua = p(x0, y0 - t0 * 0.6f, z0 + c0 * 0.35f)
        val ud = p(x1, y1 - t1 * 0.6f, z1 + c1 * 0.35f)
        b.quad(la, ld, d, a)
        b.quad(a, d, td, ta)
        b.quad(ua, ud, ld, la)
        b.quad(ta, td, ud, ua)
        b.quad(ld, d, td, ud)
    }

    private fun plane(kind: String, liv: String): Buf {
        val h = hull(kind)
        val c =
            paint[liv]
                ?: liv.split(',').let {
                    if (it.size == 2)
                        intArrayOf(
                            0xf6f7f8,
                            it[0].toIntOrNull() ?: 0x1f4f9c,
                            it[1].toIntOrNull() ?: 0xf2b632,
                        )
                    else paint.getValue("svr")
                }
        val b = Buf()
        val y = axis(kind)
        val L = h.L
        val f = h.fw
        val belt = L * 0.45f
        b.col(c[0], 5f)
        val st =
            listOf(
                p(-L, 0.02f, -0.12f * f),
                p(-L + 0.5f, f * 0.22f, -0.11f * f),
                p(-L + 1.4f, f * 0.4f, -0.1f * f),
                p(-L + 3f, f * 0.6f, -0.07f * f),
                p(-L + 5f, f * 0.76f, -0.03f * f),
                p(-L + 7.5f, f * 0.89f, 0f),
                p(-L + 10.5f, f * 0.97f, 0f),
                p(-L + 14f, f, 0f),
                p(-L * 0.2f, f, 0f),
                p(belt - 2.6f, f, 0f),
                p(belt, f * 0.985f, 0.01f * f),
                p(L * 0.68f, f * 0.72f, 0.24f * f),
                p(L * 0.86f, f * 0.42f, 0.46f * f),
                p(L, f * 0.1f, 0.62f * f),
            )
        b.lathe(
            0f,
            y,
            0f,
            st,
            28,
            false,
            { z -> if (z > belt) c[1] else if (z > belt - 2.6f) c[2] else c[0] },
            true,
        )
        b.kind = 0f
        val wy = wingY(h)
        val di = if (h.high) -0.5f else 3.6f
        for (q in listOf(-1f, 1f)) {
            fun wing(y0: Float, len: Float) {
                val m = 0.9f
                b.col(0xd3d9dc)
                foil(
                    b,
                    q * 1.5f,
                    y0,
                    h.wy,
                    h.wr,
                    q * len * m,
                    y0 + di * m,
                    h.wy + h.sw * m,
                    h.wr + (h.wt - h.wr) * m,
                    1.3f,
                    0.5f,
                )
                b.col(c[1])
                foil(
                    b,
                    q * len * m,
                    y0 + di * m,
                    h.wy + h.sw * m,
                    h.wr + (h.wt - h.wr) * m,
                    q * len,
                    y0 + di,
                    h.wy + h.sw,
                    h.wt,
                    0.5f,
                    0.35f,
                )
            }
            wing(wy, h.ws)
            if (kind == "an2") {
                wing(y - f * 0.75f, h.ws * 0.8f)
                b.col(0x8a9499)
                b.box(q * 31f - 0.3f, y - f * 0.7f, h.wy + 3, q * 31f + 0.3f, wy, h.wy + 4)
            }
            if (kind == "ga") {
                b.col(0xc9ced1)
                b.quad(
                    p(q * f * 0.8f, y - f * 0.6f, h.wy + 3),
                    p(q * 22f, wy, h.wy + 3),
                    p(q * 22f, wy, h.wy + 4.4f),
                    p(q * f * 0.8f, y - f * 0.6f, h.wy + 4.4f),
                )
            }
            if (kind in listOf("narrow", "jet", "wide")) {
                b.col(c[1])
                foil(
                    b,
                    q * h.ws,
                    wy + di,
                    h.wy + h.sw,
                    h.wt,
                    q * (h.ws + 1.2f),
                    wy + di + 5f,
                    h.wy + h.sw + 3.4f,
                    h.wt * 0.5f,
                    0.3f,
                    0.2f,
                )
            }
            // Стабилизатор.
            val fz = L - 15f
            val fh = h.ts * 0.92f
            val hy = if (h.tee) y + f * 0.5f + fh else y + f * 0.5f
            b.col(0xd3d9dc)
            foil(
                b,
                q * 0.4f,
                hy,
                if (h.tee) fz + 8 else fz,
                8.5f,
                q * h.ts,
                hy + if (h.tee) -0.4f else 1.4f,
                (if (h.tee) fz + 8 else fz) + 8.5f,
                3.8f,
                0.7f,
                0.3f,
            )
            // Двигатели.
            for ((ex, ez) in h.eng) {
                val r = h.er
                val l = h.el * if (h.prop) 1.1f else 1.25f
                val ey = engY(h)
                val z0 = ez - h.el * 0.55f
                b.col(c[1])
                b.lathe(
                    q * ex,
                    ey,
                    0f,
                    if (h.prop)
                        listOf(
                            p(z0 - 1.4f, 0.4f, 0f),
                            p(z0, r * 0.7f, 0f),
                            p(z0 + 3, r, 0f),
                            p(z0 + l * 0.7f, r * 0.85f, 0f),
                            p(z0 + l, 0.3f, 0f),
                        )
                    else
                        listOf(
                            p(z0, r * 0.94f, 0f),
                            p(z0 + l * 0.3f, r, 0f),
                            p(z0 + l * 0.72f, r * 0.82f, 0f),
                            p(z0 + l, r * 0.5f, 0f),
                        ),
                    18,
                    false,
                )
                if (!h.prop) {
                    b.col(0xe2e6e8)
                    b.lathe(
                        q * ex,
                        ey,
                        0f,
                        listOf(
                            p(z0 - 0.7f, r * 0.84f, 0f),
                            p(z0 - 0.2f, r * 0.93f, 0f),
                            p(z0 + 0.5f, r * 0.98f, 0f),
                        ),
                        18,
                        false,
                    )
                    b.col(0x23282c)
                    b.lathe(
                        q * ex,
                        ey,
                        0f,
                        listOf(p(z0 + 0.4f, 0.02f, 0f), p(z0 + 0.3f, r * 0.84f, 0f)),
                        18,
                        false,
                    )
                    b.col(0xb9c1c5)
                    if (h.tail)
                        b.box(
                            min(q * f * 0.6f, q * ex),
                            ey - 0.6f,
                            z0 + 3,
                            max(q * f * 0.6f, q * ex),
                            ey + 0.6f,
                            z0 + l * 0.7f,
                        )
                    else
                        b.box(
                            q * ex - 0.5f,
                            min(ey, wy),
                            z0 + 3,
                            q * ex + 0.5f,
                            max(ey, wy),
                            z0 + l,
                        )
                }
            }
        }
        // Киль: нижняя часть цвета хвоста, верх — второй цвет.
        val z0 = L - 21f
        val y0 = y + f * 0.7f
        val fh = h.ts * 0.92f
        val m = 0.62f
        fun zz(k: Float) = z0 + 14f * k
        fun ch(k: Float) = 18f - 9.5f * k
        fun fin(k0: Float, k1: Float, col: Int) {
            b.col(col)
            val w = 0.75f
            for (q in listOf(-w, w)) b.quad(
                p(q * (1 - k0 * 0.5f), y0 - 2 + (fh + 2) * k0, zz(k0)),
                p(q * (1 - k1 * 0.5f), y0 - 2 + (fh + 2) * k1, zz(k1)),
                p(0f, y0 - 2 + (fh + 2) * k1, zz(k1) + ch(k1)),
                p(0f, y0 - 2 + (fh + 2) * k0, zz(k0) + ch(k0)),
            )
            b.quad(
                p(-w * (1 - k0 * 0.5f), y0 - 2 + (fh + 2) * k0, zz(k0)),
                p(-w * (1 - k1 * 0.5f), y0 - 2 + (fh + 2) * k1, zz(k1)),
                p(w * (1 - k1 * 0.5f), y0 - 2 + (fh + 2) * k1, zz(k1)),
                p(w * (1 - k0 * 0.5f), y0 - 2 + (fh + 2) * k0, zz(k0)),
            )
        }
        fin(0f, m, c[1])
        fin(m, m + 0.16f, c[2])
        fin(m + 0.16f, 1f, c[1])
        if (kind == "ruslan" || kind == "ilyushin") {
            b.col(0xb9c1c5)
            for (q in listOf(-1f, 1f)) b.box(
                q * (f + 0.6f) - 1.3f,
                h.legs * 0.7f,
                h.wy + 6,
                q * (f + 0.6f) + 1.3f,
                h.legs + 3.4f,
                h.wy + 22,
            )
        }
        return b
    }

    private fun gear(k: String): Buf {
        val h = hull(k)
        val b = Buf()
        val y = axis(k)
        fun leg(x: Float, z: Float, r: Float, top: Float) {
            b.col(0x9aa3a8)
            b.box(x - 0.35f, r, z - 0.35f, x + 0.35f, top, z + 0.35f)
            for (q in listOf(-0.95f, 0.95f)) {
                b.col(0x1c1f21)
                for (i in 0 until 8) {
                    val a = i * PI.toFloat() / 4
                    val a1 = a + PI.toFloat() / 4
                    for (w in listOf(-0.45f, 0.45f)) b.quad(
                        p(x + q + w, r, z),
                        p(x + q + w, r + sin(a) * r, z + cos(a) * r),
                        p(x + q + w, r + sin(a1) * r, z + cos(a1) * r),
                        p(x + q + w, r, z),
                    )
                    b.quad(
                        p(x + q - 0.45f, r + sin(a) * r, z + cos(a) * r),
                        p(x + q + 0.45f, r + sin(a) * r, z + cos(a) * r),
                        p(x + q + 0.45f, r + sin(a1) * r, z + cos(a1) * r),
                        p(x + q - 0.45f, r + sin(a1) * r, z + cos(a1) * r),
                    )
                }
            }
        }
        val tw = k == "an2" || k == "li2"
        leg(
            0f,
            if (tw) h.L * 0.8f else -h.L * 0.74f,
            if (tw) 0.9f else 1.3f,
            y - h.fw * if (tw) 0f else 0.6f,
        )
        val mz = if (tw) h.wy + 1 else h.wy + h.wr * 0.8f
        for (q in listOf(-1f, 1f)) {
            leg(q * (h.fw + 2.2f), mz, 1.7f, y - h.fw * 0.3f)
            if (h.L > 48.5f) leg(q * (h.fw + 2.2f), mz + 3.8f, 1.7f, y - h.fw * 0.3f)
        }
        return b
    }

    private fun flap(k: String): Buf {
        val h = hull(k)
        val b = Buf().col(0xbfc7cb)
        val y = wingY(h)
        val di = if (h.high) -0.5f else 3.6f
        for (q in listOf(-1f, 1f)) for ((s0, s1) in listOf(0.13f to 0.36f, 0.39f to 0.68f)) {
            fun z(s: Float) = h.wy + h.sw * s + h.wr + (h.wt - h.wr) * s - 0.4f
            val d = 4.2f
            b.quad(
                p(q * h.ws * s0, y + di * s0, z(s0)),
                p(q * h.ws * s1, y + di * s1, z(s1)),
                p(q * h.ws * s1, y + di * s1 - d * 0.62f, z(s1) + d * 0.75f),
                p(q * h.ws * s0, y + di * s0 - d * 0.62f, z(s0) + d * 0.75f),
            )
        }
        return b
    }

    private fun spoil(k: String): Buf {
        val h = hull(k)
        val b = Buf().col(0xe6eaec)
        val y = wingY(h)
        val di = if (h.high) -0.5f else 3.6f
        for (q in listOf(-1f, 1f)) for ((s0, s1) in
            listOf(0.2f to 0.32f, 0.35f to 0.47f, 0.5f to 0.62f)) {
            fun z(s: Float) = h.wy + h.sw * s + (h.wr + (h.wt - h.wr) * s) * 0.55f
            b.quad(
                p(q * h.ws * s0, y + di * s0 + 0.9f, z(s0)),
                p(q * h.ws * s1, y + di * s1 + 0.8f, z(s1)),
                p(q * h.ws * s1, y + di * s1 + 3.4f, z(s1) + 2f),
                p(q * h.ws * s0, y + di * s0 + 3.5f, z(s0) + 2f),
            )
        }
        return b
    }

    private fun blade(r: Float): Buf {
        val b = Buf().col(0x20262a)
        for (i in 0 until 4) {
            val a = i * PI.toFloat() / 2
            val c = cos(a)
            val s = sin(a)
            val w = r * 0.07f
            b.quad(
                p(-s * w, c * w, 0f),
                p(c * r - s * w, s * r + c * w, 0f),
                p(c * r + s * w, s * r - c * w, 0f),
                p(s * w, -c * w, 0f),
            )
        }
        return b
    }

    private fun car(w: Float, l: Float, h: Float, c: Int): Buf {
        val b = Buf().col(c)
        b.box(-w / 2, 0.35f, -l / 2, w / 2, h * if (h < 2) 0.6f else 1f, l / 2)
        b.col(0x1b252d)
        if (h < 2) b.box(-w * 0.42f, h * 0.6f, -l * 0.18f, w * 0.42f, h, l * 0.3f)
        else {
            b.box(-w * 0.46f, h * 0.45f, -l / 2 - 0.12f, w * 0.46f, h * 0.85f, -l / 2 + 0.2f)
            b.box(-w / 2 - 0.06f, h * 0.5f, -l * 0.3f, w / 2 + 0.06f, h * 0.8f, l * 0.36f)
        }
        b.col(0x15181a)
        for (x in listOf(-1f, 1f)) for (z in listOf(-0.32f, 0.32f)) b.box(
            x * w * 0.46f - 0.25f,
            0f,
            z * l - 0.5f,
            x * w * 0.46f + 0.25f,
            0.95f,
            z * l + 0.5f,
        )
        return b
    }

    private fun plow(): Buf {
        val b = Buf()
        b.add(car(3.6f, 7f, 3f, 0xFFA62B))
        b.col(0xE4E9EC)
        b.box(-3.6f, 0.1f, -5.2f, 3.6f, 1.9f, -4.6f)
        return b
    }

    private fun man(c: Int): Buf {
        val b = Buf().col(0x27323a)
        b.box(-0.32f, 0f, -0.2f, 0.32f, 1f, 0.2f)
        b.col(c)
        b.box(-0.45f, 1f, -0.28f, 0.45f, 2f, 0.28f)
        b.col(0xe8c6a2)
        b.box(-0.24f, 2.05f, -0.24f, 0.24f, 2.55f, 0.24f)
        return b
    }

    /** Ленточный погрузчик: стрела поднята к багажнику. */
    private fun belt(): Buf {
        val b = Buf().col(0xE8B32C)
        b.box(-1f, 0.4f, -1f, 1f, 1.3f, 3.6f)
        b.col(0x2a3238)
        b.quad(p(-0.7f, 0.9f, 4f), p(0.7f, 0.9f, 4f), p(0.7f, 4.4f, -3.4f), p(-0.7f, 4.4f, -3.4f))
        b.quad(p(0.7f, 0.6f, 4f), p(-0.7f, 0.6f, 4f), p(-0.7f, 4.1f, -3.4f), p(0.7f, 4.1f, -3.4f))
        b.col(0xc99a22)
        for (x in listOf(-0.75f, 0.75f)) b.quad(
            p(x, 0.6f, 4f),
            p(x, 4.1f, -3.4f),
            p(x, 4.7f, -3.4f),
            p(x, 1.2f, 4f),
        )
        b.col(0x15181a)
        for (x in listOf(-1f, 1f)) for (z in listOf(-0.5f, 2.8f)) b.box(
            x - 0.2f,
            0f,
            z - 0.4f,
            x + 0.2f,
            0.8f,
            z + 0.4f,
        )
        return b
    }

    /** Самоходный трап: ступени и поручни. */
    private fun stairs(): Buf {
        val b = Buf().col(0xDDE2E4)
        for (i in 0..8) b.box(
            -1f,
            i * 0.42f,
            2.6f - i * 0.66f - 0.7f,
            1f,
            i * 0.42f + 0.42f,
            2.6f - i * 0.66f,
        )
        b.box(-1.2f, 3.6f, -5f, 1.2f, 3.9f, -3.2f)
        b.col(0x9aa5ac)
        for (x in listOf(-1.1f, 1.1f)) {
            b.quad(p(x, 0.9f, 2.6f), p(x, 4.7f, -3.4f), p(x, 5f, -3.4f), p(x, 1.2f, 2.6f))
            b.box(x - 0.08f, 3.9f, -5f, x + 0.08f, 5f, -4.8f)
        }
        b.col(0x3a6ea5)
        b.box(-1.15f, 0.3f, 0.6f, 1.15f, 1.1f, 3.2f)
        b.col(0x15181a)
        for (x in listOf(-1f, 1f)) for (z in listOf(-3.8f, 2.4f)) b.box(
            x - 0.2f,
            0f,
            z - 0.4f,
            x + 0.2f,
            0.8f,
            z + 0.4f,
        )
        return b
    }

    /** Источник питания у носа. */
    private fun gun(): Buf {
        val b = Buf().col(0x3f7f5a)
        b.box(-1f, 0.5f, -1.5f, 1f, 1.9f, 1.5f)
        b.col(0x20282d)
        b.box(-0.8f, 1f, -1.56f, 0.8f, 1.6f, -1.4f)
        for (x in listOf(-0.8f, 0.8f)) for (z in listOf(-1f, 1f)) b.box(
            x - 0.15f,
            0f,
            z - 0.3f,
            x + 0.15f,
            0.6f,
            z + 0.3f,
        )
        return b
    }

    /** Ветроуказатель: чем сильнее ветер, тем ровнее рукав. Рукав тянется вдоль z. */
    private fun sock(n: Int): Buf {
        val b = Buf().col(0xe9eced)
        b.box(-0.25f, 0f, -0.25f, 0.25f, 11f, 0.25f)
        var y = 10.4f
        var z = 0.3f
        val droop = Math.toRadians((78 - n * 7.5).coerceIn(4.0, 78.0))
        for (i in 0..5) {
            b.col(if (i % 2 == 0) 0xf0592b else 0xf7f7f4)
            val r0 = 1.35f - i * 0.14f
            val r1 = r0 - 0.14f
            val dy = -sin(droop).toFloat() * 1.7f
            val dz = cos(droop).toFloat() * 1.7f
            for (j in 0 until 8) {
                val a0 = (PI * j / 4).toFloat()
                val a1 = (PI * (j + 1) / 4).toFloat()
                fun e(r: Float, a: Float, yy: Float, zz: Float): FloatArray {
                    return p(
                        cos(a) * r,
                        yy + sin(a) * r * cos(droop).toFloat(),
                        zz + sin(a) * r * sin(droop).toFloat(),
                    )
                }
                b.quad(
                    e(r0, a0, y, z),
                    e(r1, a0, y + dy, z + dz),
                    e(r1, a1, y + dy, z + dz),
                    e(r0, a1, y, z),
                )
            }
            y += dy
            z += dz
        }
        return b
    }

    private fun beast(k: Float, c: Int): Buf {
        val b = Buf().at(0f, 0f, 0f, 0f, k).col(c)
        b.box(-0.8f, 1.6f, -2f, 0.8f, 3.1f, 2f)
        b.box(-0.45f, 2.6f, -3.6f, 0.45f, 3.7f, -1.9f)
        for (x in listOf(-0.6f, 0.6f)) for (z in listOf(-1.6f, 1.6f)) b.box(
            x - 0.2f,
            0f,
            z - 0.2f,
            x + 0.2f,
            1.7f,
            z + 0.2f,
        )
        if (k > 1) {
            b.col(0xd9c49a)
            for (x in listOf(-1f, 1f)) b.box(
                min(x * 0.4f, x * 1.9f),
                3.6f,
                -3f,
                max(x * 0.4f, x * 1.9f),
                4.3f,
                -2.8f,
            )
        }
        return b
    }

    private fun heli(): Buf {
        val b = Buf().col(0xd9493a)
        b.lathe(
            0f,
            3.4f,
            0f,
            listOf(
                p(-6f, 0.2f, 0f),
                p(-4.6f, 1.7f, 0f),
                p(-1f, 2.5f, 0f),
                p(2f, 2.2f, 0.1f),
                p(4.6f, 0.9f, 0.6f),
                p(13f, 0.4f, 1f),
            ),
            10,
            false,
        )
        b.col(0x1f2f3a)
        b.lathe(
            0f,
            3.7f,
            0f,
            listOf(p(-6.1f, 0.2f, 0f), p(-4.7f, 1.65f, 0f), p(-3f, 2.1f, 0f)),
            10,
            false,
        )
        b.col(0xb03a2c)
        b.box(-0.2f, 3.6f, 11.4f, 0.2f, 7.4f, 13.4f)
        b.col(0x2b3338)
        b.box(-0.3f, 5.6f, -0.3f, 0.3f, 7f, 0.3f)
        for (x in listOf(-1.9f, 1.9f)) {
            b.box(x - 0.2f, 0f, -3.6f, x + 0.2f, 0.4f, 3f)
            b.box(x * 0.8f - 0.15f, 0.3f, -1.6f, x * 0.8f + 0.15f, 1.6f, -1.3f)
            b.box(x * 0.8f - 0.15f, 0.3f, 1.3f, x * 0.8f + 0.15f, 1.6f, 1.6f)
        }
        return b
    }

    /** Надувной трап. */
    private fun slide(): Buf {
        val b = Buf().col(0xe8b32c)
        b.quad(p(0f, 4.6f, -0.8f), p(0f, 4.6f, 0.8f), p(6.4f, 0.1f, 0.8f), p(6.4f, 0.1f, -0.8f))
        b.quad(p(0f, 5f, -0.9f), p(6.4f, 0.5f, -0.9f), p(6.4f, 0f, -0.9f), p(0f, 4.4f, -0.9f))
        b.quad(p(0f, 5f, 0.9f), p(6.4f, 0.5f, 0.9f), p(6.4f, 0f, 0.9f), p(0f, 4.4f, 0.9f))
        return b
    }
}

/** Аэродром в объёме: читается из файла .geo, который готовит тот же скрипт, что рисует карту. */
class Geo(text: String) {
    var w = 360f
    var h = 600f
    val solid = Buf()
    val glow = ArrayList<FloatArray>()
    val lamps = ArrayList<Pair<FloatArray, Char>>()
    val floods = ArrayList<FloatArray>()
    val foot = ArrayList<Pair<FloatArray, Float>>()
    var tower: FloatArray? = null
    val trees = ArrayList<FloatArray>()

    /** Сколько деревьев закрывают вид из точки на цель. */
    fun blocked(x: Float, z: Float, gx: Float, gz: Float) =
        trees.count { t ->
            val dx = gx - x
            val dz = gz - z
            val k = ((t[0] - x) * dx + (t[1] - z) * dz) / (dx * dx + dz * dz)
            val q = k.coerceIn(0f, 1f)
            hypot(x + dx * q - t[0], z + dz * q - t[1]) < t[2] + 4 + 8 * (1 - q)
        }

    private fun c(s: String) =
        s.trimStart('#')
            .let { if (it.length == 3) it.map { q -> "$q$q" }.joinToString("") else it }
            .toInt(16)

    private fun p(x: Float, y: Float, z: Float) = floatArrayOf(x, y, z)

    init {
        var i = 0
        for (l in text.lines()) {
            val a = l.split(' ')
            fun n(k: Int) = a[k].toFloat()
            i++
            when (a[0]) {
                "size" -> {
                    w = n(1)
                    h = n(2)
                }
                "h" -> {
                    val z = n(1)
                    val q = (4 until a.size step 2).map { n(it) to n(it + 1) }
                    solid.at(0f, 0f, 0f)
                    val zz = z * 1.12f
                    var area = 0f
                    for (j in q.indices) {
                        val u = q[(j + 1) % q.size]
                        area += q[j].first * u.second - u.first * q[j].second
                    }
                    for (j in q.indices) {
                        val u = q[j]
                        val v = q[(j + 1) % q.size]
                        val len = hypot(v.first - u.first, v.second - u.second)
                        solid.col(c(a[3]), if (z > 6 && len > 8) 2f else 0f)
                        val f = floatArrayOf(0f, 0f, len, 0f, len, zz, 0f, zz)
                        if (area > 0)
                            solid.quad(
                                p(v.first, 0f, v.second),
                                p(u.first, 0f, u.second),
                                p(u.first, zz, u.second),
                                p(v.first, zz, v.second),
                                f,
                            )
                        else
                            solid.quad(
                                p(u.first, 0f, u.second),
                                p(v.first, 0f, v.second),
                                p(v.first, zz, v.second),
                                p(u.first, zz, u.second),
                                f,
                            )
                    }
                    solid.col(c(a[2]), 1f)
                    for (j in 1 until q.size - 1) for (t in listOf(q[0], q[j], q[j + 1])) solid.v(
                        t.first,
                        zz,
                        t.second,
                        0f,
                        1f,
                        0f,
                        t.first / w,
                        (t.second - z * 0.55f) / h,
                    )
                    foot += q.flatMap { listOf(it.first, it.second) }.toFloatArray() to zz
                    val mx = q.map { it.first }.average().toFloat()
                    val my = q.map { it.second }.average().toFloat()
                    if (q.size == 4 && abs(area) > 500)
                        for ((j, u) in q.withIndex()) {
                            val x = u.first + (mx - u.first) * 0.42f
                            val y = u.second + (my - u.second) * (0.2f + j * 0.04f)
                            solid.at(0f, 0f, 0f).col(0xb9c0c4)
                            solid.box(x - 2.2f, zz, y - 1.5f, x + 2.2f, zz + 1.5f, y + 1.5f)
                            solid.col(0x3b444a)
                            solid.box(x - 1.6f, zz + 1.5f, y - 1f, x - 0.2f, zz + 1.7f, y + 1f)
                            solid.box(x + 0.2f, zz + 1.5f, y - 1f, x + 1.6f, zz + 1.7f, y + 1f)
                        }
                    solid.at(0f, 0f, 0f).col(0xd8dcdd)
                    if (z > 6)
                        for (j in q.indices) {
                            val u = q[j]
                            val v = q[(j + 1) % q.size]
                            for (e in listOf(0f, 0.9f)) {
                                val c0 = { g: Pair<Float, Float> ->
                                    p(
                                        g.first + (mx - g.first).sign * e * 0.6f,
                                        zz,
                                        g.second + (my - g.second).sign * e * 0.6f,
                                    )
                                }
                                val a0 = c0(u)
                                val b0 = c0(v)
                                solid.quad(
                                    a0,
                                    b0,
                                    floatArrayOf(b0[0], zz + 0.9f, b0[2]),
                                    floatArrayOf(a0[0], zz + 0.9f, a0[2]),
                                )
                            }
                            solid.quad(
                                p(u.first, zz + 0.9f, u.second),
                                p(v.first, zz + 0.9f, v.second),
                                p(
                                    v.first + (mx - v.first).sign * 0.54f,
                                    zz + 0.9f,
                                    v.second + (my - v.second).sign * 0.54f,
                                ),
                                p(
                                    u.first + (mx - u.first).sign * 0.54f,
                                    zz + 0.9f,
                                    u.second + (my - u.second).sign * 0.54f,
                                ),
                            )
                        }
                }
                "t" -> {
                    val r = n(3)
                    trees += p(n(1), n(2), r)
                    val dark = a[4] == "1"
                    val s = ((i * 37) % 100) / 100f
                    val q = ((i * 61) % 100) / 100f
                    solid.at(n(1), 0f, n(2), i * 47f, r)
                    solid.r = s
                    solid.g = if (dark && i % 3 != 0) 1f else 0f
                    solid.b = q
                    solid.kind = 7f
                    val near = n(1) > -50 && n(1) < w + 50 && n(2) > -50 && n(2) < h + 50
                    if (solid.g > 0.5f) {
                        val t = if (near) 4 else 2
                        for (j in 0 until t) {
                            val y0 = 0.35f + j * 2.5f / t
                            val r0 = 0.92f * (1 - j * 0.8f / t)
                            solid.lathe(
                                0f,
                                0f,
                                0f,
                                listOf(
                                    p(y0, r0 * 0.55f, 0f),
                                    p(y0 + 0.08f, r0, 0f),
                                    p(y0 + 2.5f / t + 0.75f, 0.03f, 0f),
                                ),
                                if (near) 9 else 6,
                                true,
                            )
                        }
                    } else {
                        solid.blob(0f, 1.35f, 0f, 0.92f, i, near)
                        if (near) {
                            for (j in 0..2) {
                                val g = (j * 2.1f + i)
                                solid.blob(
                                    cos(g) * 0.55f,
                                    1.05f + ((i + j * 3) % 5) * 0.14f,
                                    sin(g) * 0.55f,
                                    0.52f + ((i * 7 + j) % 4) * 0.06f,
                                    i + j * 13,
                                    true,
                                )
                            }
                        }
                    }
                    if (near) {
                        solid.col(0x5a4636)
                        solid.lathe(
                            0f,
                            0f,
                            0f,
                            listOf(p(0f, 0.13f, 0f), p(0.9f, 0.08f, 0f)),
                            5,
                            true,
                        )
                    }
                }
                "g" -> {
                    solid.at(0f, 0f, 0f).col(0x2f7396, 3f)
                    val dx = n(3) - n(1)
                    val dy = n(4) - n(2)
                    val len = hypot(dx, dy)
                    for (s in listOf(-1.1f, 1.1f)) {
                        val ox = -dy / len * s
                        val oy = dx / len * s
                        solid.quad(
                            p(n(1) + ox, 0.4f, n(2) + oy),
                            p(n(3) + ox, 0.4f, n(4) + oy),
                            p(n(3) + ox, 8.6f, n(4) + oy),
                            p(n(1) + ox, 8.6f, n(2) + oy),
                            floatArrayOf(0f, 0f, len, 0f, len, 8.6f, 0f, 8.6f),
                        )
                    }
                }
                "b" -> {
                    val r = p(n(1), 0f, n(2))
                    val e = p(n(3), 0f, n(4))
                    val d = p(n(5), 0f, n(6))
                    fun arm(a0: FloatArray, b0: FloatArray, w0: Float) {
                        val dx = b0[0] - a0[0]
                        val dy = b0[2] - a0[2]
                        val len = hypot(dx, dy)
                        solid
                            .at(
                                a0[0],
                                0f,
                                a0[2],
                                Math.toDegrees(atan2(dx, -dy).toDouble()).toFloat(),
                            )
                            .col(0xd5dade)
                        solid.box(-w0, 3.4f, -len, w0, 6.6f, 0f)
                        solid.col(0x4f7f98, 3f)
                        solid.box(-w0 - 0.08f, 4.5f, -len + 0.6f, w0 + 0.08f, 5.7f, -0.6f)
                    }
                    arm(r, e, 1.8f)
                    arm(e, d, 1.9f)
                    solid.at(0f, 0f, 0f).col(0xb7bfc4)
                    solid.lathe(
                        r[0],
                        0f,
                        r[2],
                        listOf(p(0f, 2.4f, 0f), p(6.8f, 2.4f, 0f), p(7f, 0.1f, 0f)),
                        8,
                        true,
                    )
                    solid.box(e[0] - 0.7f, 0f, e[2] - 0.7f, e[0] + 0.7f, 3.4f, e[2] + 0.7f)
                }
                "j" -> {
                    val (k, v) = a[4].split('_')
                    solid.at(n(1), 0f, n(2), n(3), n(5) / 100f)
                    solid.add(Models.get("p $k $v"))
                    solid.add(Models.get("gear $k"))
                }
                "c" -> {
                    solid.at(n(1), 0f, n(2), n(3))
                    solid.add(Models.get("car ${a[4]} ${a[5]} ${a[6]} ${c(a[7])}"))
                }
                "w" -> {
                    val x = n(1)
                    val z = n(2)
                    tower = p(x, 34f, z)
                    solid.at(0f, 0f, 0f).col(0xa9b0b4, 2f)
                    solid.box(x - 7, 0f, z - 4, x + 7, 6f, z + 5)
                    solid.col(0xe3e6e6)
                    solid.lathe(
                        x,
                        0f,
                        z,
                        listOf(
                            p(0f, 2.8f, 0f),
                            p(24f, 2.1f, 0f),
                            p(27f, 5.4f, 0f),
                            p(28f, 5.6f, 0f),
                        ),
                        10,
                        true,
                    )
                    solid.col(0x2f6d8d, 3f)
                    solid.lathe(x, 0f, z, listOf(p(28f, 5.3f, 0f), p(32.4f, 6.3f, 0f)), 10, true)
                    solid.col(0xeef0f0)
                    solid.lathe(
                        x,
                        0f,
                        z,
                        listOf(p(32.4f, 6.9f, 0f), p(33.4f, 6.6f, 0f), p(35f, 0.5f, 0f)),
                        10,
                        true,
                    )
                    solid.col(0xc0392b)
                    solid.box(x - 0.25f, 34f, z - 0.25f, x + 0.25f, 42f, z + 0.25f)
                }
                "s" -> {
                    solid.at(0f, 0f, 0f).col(0xc9a13a)
                    solid.lathe(
                        n(1),
                        0f,
                        n(2),
                        listOf(
                            p(n(3), 2.2f, 0f),
                            p(n(3) + n(4) * 0.4f, 1f, 0f),
                            p(n(3) + n(4), 0.05f, 0f),
                        ),
                        8,
                        true,
                    )
                    solid.col(0xe2453a)
                    solid.box(
                        n(1) - 0.8f,
                        n(3) + n(4),
                        n(2) - 0.8f,
                        n(1) + 0.8f,
                        n(3) + n(4) + 1.6f,
                        n(2) + 0.8f,
                    )
                }
                "f" -> {
                    floods += p(n(1), 15f, n(2))
                    solid.at(0f, 0f, 0f).col(0x5b646a)
                    solid.box(n(1) - 0.35f, 0f, n(2) - 0.35f, n(1) + 0.35f, 15f, n(2) + 0.35f)
                    solid.col(0xf5f6ef, 4f)
                    solid.box(n(1) - 2.4f, 14.6f, n(2) - 0.6f, n(1) + 2.4f, 15.8f, n(2) + 0.6f)
                }
                "G" ->
                    for (q in a.drop(1)) if (q.isNotEmpty())
                        glow += q.split(',').map { it.toFloat() }.toFloatArray()
                "L" ->
                    for (q in a.drop(1)) if (q.isNotEmpty()) {
                        val t = q.split(',')
                        lamps += floatArrayOf(t[0].toFloat(), t[1].toFloat()) to t[2][0]
                    }
            }
        }
    }

    /** Два слоя, 256 на 512 точек: пятна света от мачт и окон, мягкая тень у стен и под кронами. */
    fun light(): ByteArray {
        val W = 256
        val H = 512
        val m = FloatArray(W * H)
        for (g in glow) {
            val r = g[2] * 6f
            for (y in
                max(0, ((g[1] - r) / h * H).toInt())..min(
                        H - 1,
                        ((g[1] + r) / h * H).toInt(),
                    )) for (x in
                max(0, ((g[0] - r) / w * W).toInt())..min(W - 1, ((g[0] + r) / w * W).toInt())) {
                val d = 1 - hypot((x + 0.5f) / W * w - g[0], (y + 0.5f) / H * h - g[1]) / r
                if (d > 0) m[y * W + x] += d * d * 0.85f
            }
        }
        var o = FloatArray(W * H)
        for ((q, z) in foot) {
            val n = q.size / 2
            val xs = (0 until n).map { q[it * 2] }
            val ys = (0 until n).map { q[it * 2 + 1] }
            val a = min(1f, z / 9f)
            for (y in
                max(0, (ys.min() / h * H).toInt())..min(
                        H - 1,
                        (ys.max() / h * H).toInt(),
                    )) for (x in
                max(0, (xs.min() / w * W).toInt())..min(W - 1, (xs.max() / w * W).toInt())) {
                val px = (x + 0.5f) / W * w
                val py = (y + 0.5f) / H * h
                var on = false
                var j = n - 1
                for (i in 0 until n) {
                    if (
                        ys[i] > py != ys[j] > py &&
                            px < (xs[j] - xs[i]) * (py - ys[i]) / (ys[j] - ys[i]) + xs[i]
                    )
                        on = !on
                    j = i
                }
                if (on) o[y * W + x] = max(o[y * W + x], a)
            }
        }
        for (t in trees) for (y in
            max(0, ((t[1] - t[2]) / h * H).toInt())..min(
                    H - 1,
                    ((t[1] + t[2]) / h * H).toInt(),
                )) for (x in
            max(0, ((t[0] - t[2]) / w * W).toInt())..min(
                    W - 1,
                    ((t[0] + t[2]) / w * W).toInt(),
                )) if (hypot((x + 0.5f) / W * w - t[0], (y + 0.5f) / H * h - t[1]) < t[2])
            o[y * W + x] = max(o[y * W + x], 0.75f)
        // Три прохода усреднения дают мягкий край.
        for (k in 0..2) for (dir in 0..1) {
            val r = FloatArray(W * H)
            val R = 3
            for (y in 0 until H) for (x in 0 until W) {
                var a = 0f
                for (i in -R..R) a +=
                    if (dir == 0) o[y * W + (x + i).coerceIn(0, W - 1)]
                    else o[(y + i).coerceIn(0, H - 1) * W + x]
                r[y * W + x] = a / (2 * R + 1)
            }
            o = r
        }
        return ByteArray(W * H * 2) {
            (min(1f, if (it % 2 == 0) m[it / 2] else o[it / 2]) * 255).toInt().toByte()
        }
    }
}

object Mat {
    fun mul(a: FloatArray, b: FloatArray) =
        FloatArray(16) { i ->
            val c = i / 4
            val r = i % 4
            a[r] * b[c * 4] +
                a[r + 4] * b[c * 4 + 1] +
                a[r + 8] * b[c * 4 + 2] +
                a[r + 12] * b[c * 4 + 3]
        }

    fun persp(fov: Float, asp: Float, n: Float, f: Float): FloatArray {
        val t = 1 / tan(Math.toRadians(fov / 2.0)).toFloat()
        return floatArrayOf(
            t / asp,
            0f,
            0f,
            0f,
            0f,
            t,
            0f,
            0f,
            0f,
            0f,
            (f + n) / (n - f),
            -1f,
            0f,
            0f,
            2 * f * n / (n - f),
            0f,
        )
    }

    fun look(e: FloatArray, t: FloatArray): FloatArray {
        var fx = t[0] - e[0]
        var fy = t[1] - e[1]
        var fz = t[2] - e[2]
        val l = sqrt(fx * fx + fy * fy + fz * fz)
        fx /= l
        fy /= l
        fz /= l
        var sx = -fz
        var sz = fx
        val q = hypot(sx, sz).coerceAtLeast(1e-5f)
        sx /= q
        sz /= q
        val ux = -sz * fy
        val uy = sz * fx - sx * fz
        val uz = sx * fy
        return floatArrayOf(
            sx,
            ux,
            -fx,
            0f,
            0f,
            uy,
            -fy,
            0f,
            sz,
            uz,
            -fz,
            0f,
            -(sx * e[0] + sz * e[2]),
            -(ux * e[0] + uy * e[1] + uz * e[2]),
            fx * e[0] + fy * e[1] + fz * e[2],
            1f,
        )
    }

    /**
     * Место, курс, тангаж, крен в градусах и размер. Курс 0 — вверх карты, то есть в сторону −z.
     */
    fun model(
        x: Float,
        y: Float,
        z: Float,
        hdg: Float,
        pitch: Float,
        bank: Float,
        k: Float,
        cy: Float = 0f,
    ): FloatArray {
        val a = Math.toRadians(hdg.toDouble())
        val p = Math.toRadians(pitch.toDouble())
        val b = Math.toRadians(-bank.toDouble())
        val ca = cos(a).toFloat()
        val sa = sin(a).toFloat()
        val cp = cos(p).toFloat()
        val sp = sin(p).toFloat()
        val cb = cos(b).toFloat()
        val sb = sin(b).toFloat()
        // Ry * Rx * Rz, поворот вокруг оси фюзеляжа cy.
        val m = FloatArray(16)
        val rx = floatArrayOf(cb, sb, 0f, 0f, -sb, cb, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        val rp = floatArrayOf(1f, 0f, 0f, 0f, 0f, cp, sp, 0f, 0f, -sp, cp, 0f, 0f, 0f, 0f, 1f)
        val ry = floatArrayOf(ca, 0f, sa, 0f, 0f, 1f, 0f, 0f, -sa, 0f, ca, 0f, 0f, 0f, 0f, 1f)
        val r = mul(ry, mul(rp, rx))
        for (i in 0..11) m[i] = r[i] * k
        m[12] = x - r[4] * cy * k
        m[13] = y + cy * k - r[5] * cy * k
        m[14] = z - r[6] * cy * k
        m[15] = 1f
        return m
    }

    fun inv(m: FloatArray): FloatArray {
        val a =
            Array(4) { r ->
                DoubleArray(8) { c ->
                    if (c < 4) m[c * 4 + r].toDouble() else if (c - 4 == r) 1.0 else 0.0
                }
            }
        for (i in 0..3) {
            var p = i
            for (r in i..3) if (abs(a[r][i]) > abs(a[p][i])) p = r
            val t = a[i]
            a[i] = a[p]
            a[p] = t
            val d = a[i][i].let { if (abs(it) < 1e-12) 1e-12 else it }
            for (c in 0..7) a[i][c] /= d
            for (r in 0..3) if (r != i) {
                val k = a[r][i]
                for (c in 0..7) a[r][c] -= k * a[i][c]
            }
        }
        return FloatArray(16) { a[it % 4][4 + it / 4].toFloat() }
    }
}

/** Камера: облёт поля или следом за бортом. */
class Cam3 {
    var yaw = 0f
    var pitch = 36f
    var dist = 620f
    var tx = 180f
    var ty = 0f
    var tz = 330f
    var fov = 42f
    var asp = 0.7f
    var eye = FloatArray(3)
    var vp = FloatArray(16)
    private var iv = FloatArray(16)
    var pxH = 1000f
    var pxW = 700f

    fun update(w: Float, h: Float) {
        pxW = w
        pxH = h
        asp = w / h
        val a = Math.toRadians(yaw.toDouble())
        val p = Math.toRadians(pitch.toDouble())
        val c = cos(p).toFloat() * dist
        eye =
            floatArrayOf(
                tx - sin(a).toFloat() * c,
                max(2.2f, ty + sin(p).toFloat() * dist),
                tz + cos(a).toFloat() * c,
            )
        vp =
            Mat.mul(
                Mat.persp(fov, asp, max(0.8f, dist * 0.02f), 4200f),
                Mat.look(eye, floatArrayOf(tx, ty, tz)),
            )
        iv = Mat.inv(vp)
    }

    val inv
        get() = iv

    /** Камера стоит в точке и смотрит на цель. */
    fun from(x: Float, y: Float, z: Float, gx: Float, gy: Float, gz: Float, f: Float) {
        val dx = gx - x
        val dy = gy - y
        val dz = gz - z
        val q = hypot(dx, dz)
        tx = gx
        ty = gy
        tz = gz
        fov = f
        dist = sqrt(q * q + dy * dy)
        yaw = Math.toDegrees(atan2(dx, -dz).toDouble()).toFloat()
        pitch = Math.toDegrees(atan2(-dy, q).toDouble()).toFloat()
    }

    /** Точка на экране и сколько точек экрана в единице; null — за спиной. */
    fun at(x: Float, y: Float, z: Float): FloatArray? {
        val w = vp[3] * x + vp[7] * y + vp[11] * z + vp[15]
        if (w < 1f) return null
        val cx = (vp[0] * x + vp[4] * y + vp[8] * z + vp[12]) / w
        val cy = (vp[1] * x + vp[5] * y + vp[9] * z + vp[13]) / w
        return floatArrayOf(
            (cx + 1) / 2 * pxW,
            (1 - cy) / 2 * pxH,
            pxH / 2 / tan(Math.toRadians(fov / 2.0)).toFloat() / w,
        )
    }

    /** Куда на земле показывает палец. */
    fun ground(sx: Float, sy: Float): FloatArray? {
        fun un(z: Float): FloatArray {
            val x = sx / pxW * 2 - 1
            val y = 1 - sy / pxH * 2
            val w = iv[3] * x + iv[7] * y + iv[11] * z + iv[15]
            return floatArrayOf(
                (iv[0] * x + iv[4] * y + iv[8] * z + iv[12]) / w,
                (iv[1] * x + iv[5] * y + iv[9] * z + iv[13]) / w,
                (iv[2] * x + iv[6] * y + iv[10] * z + iv[14]) / w,
            )
        }
        val a = un(-1f)
        val b = un(1f)
        val dy = b[1] - a[1]
        if (dy >= -1e-4f) return null
        val t = -a[1] / dy
        return floatArrayOf(a[0] + (b[0] - a[0]) * t, a[2] + (b[2] - a[2]) * t)
    }
}

/** Вид со стороны солнца: из него рисуется карта теней. */
object Sun {
    val dir =
        floatArrayOf(-0.62f, 0.66f, -0.42f).let { v ->
            val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            floatArrayOf(v[0] / l, v[1] / l, v[2] / l)
        }
    const val SIZE = 2048

    fun view(c: Cam3): FloatArray {
        val r = (c.dist * 0.72f).coerceIn(90f, 430f)
        val a = Math.toRadians(c.yaw.toDouble())
        val f = if (c.pitch < 30) r * 0.4f * (1 - c.pitch / 30) else 0f
        return at(c.tx + sin(a).toFloat() * f, c.tz - cos(a).toFloat() * f, r)
    }

    fun at(x: Float, z: Float, r: Float): FloatArray {
        val s = dir
        val q = hypot(s[0], s[2])
        val sx = -s[2] / q
        val sz = s[0] / q
        val ux = -sz * s[1]
        val uy = sz * s[0] - sx * s[2]
        val uz = sx * s[1]
        // Середину двигаем целыми точками карты, иначе края теней дрожат.
        val t = 2 * r / SIZE
        val cx = floor((sx * x + sz * z) / t) * t
        val cy = floor((ux * x + uz * z) / t) * t
        val cz = s[0] * x + s[2] * z
        val d = r + 260f
        return floatArrayOf(
            sx / r,
            ux / r,
            -s[0] / d,
            0f,
            0f,
            uy / r,
            -s[1] / d,
            0f,
            sz / r,
            uz / r,
            -s[2] / d,
            0f,
            -cx / r,
            -cy / r,
            cz / d,
            1f,
        )
    }
}

class Item(val key: String, val m: FloatArray, val shadow: Boolean = false)

/**
 * Всё, что нужно нарисовать в одном кадре. Точки света и дым: место 3, размер, цвет 3, сила, 1 —
 * дым, 0 — свет.
 */
class Snap(
    val cam: Cam3?,
    val vp: FloatArray,
    val inv: FloatArray,
    val eye: FloatArray,
    val items: List<Item>,
    val dots: FloatArray,
    val dotN: Int,
    val dark: Float,
    val snow: Float,
    val wet: Float,
    val fog: Float,
    val season: Int,
    val cloudy: Float,
    val t: Float,
    val sprPx: Float,
    val flash: Float = 0f,
) {
    val sun = Sun.view(cam ?: Cam3())
}

/** Программы для видеокарты: одинаковые на телефоне и в проверочном браузере. */
object Glsl {
    private const val VH = "#version 300 es\nprecision highp float;\n"
    private const val HP =
        "#version 300 es\nprecision highp float;precision highp sampler2DShadow;\nout vec4 oC;\n"
    private const val NOISE =
        "float h2(vec2 p){p=fract(p*vec2(123.34,345.45));p+=dot(p,p+34.345);return fract(p.x*p.y);}\nfloat ns(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h2(i),h2(i+vec2(1.,0.)),f.x),mix(h2(i+vec2(0.,1.)),h2(i+vec2(1.,1.)),f.x),f.y);}\n"
    private const val SKY =
        "vec3 sky(float y,float dark,float cl){float w=clamp(dark*(1.-dark)*4.,0.,1.);vec3 lo=mix(mix(vec3(.80,.89,.94),vec3(.78,.81,.83),cl),vec3(.085,.12,.20),dark);vec3 hi=mix(mix(vec3(.20,.45,.76),vec3(.50,.55,.60),cl),vec3(.012,.022,.055),dark);lo=mix(lo,vec3(.96,.60,.38),w*.85*(1.-cl*.6));return mix(lo,hi,pow(clamp(y,0.,1.),.5));}\n"
    /** Карта теней: только глубина. */
    const val DV =
        VH +
            "in vec3 aP;uniform mat4 uVP;uniform mat4 uM;void main(){gl_Position=uVP*uM*vec4(aP,1.);}"
    const val DF = "#version 300 es\nprecision mediump float;void main(){}"
    const val MV =
        VH +
            "in vec3 aP;in vec3 aN;in vec4 aC;in vec2 aU;uniform mat4 uVP;uniform mat4 uM;out vec3 vP;out vec3 vN;out vec4 vC;out vec2 vU;void main(){vec4 p=uM*vec4(aP,1.);vP=p.xyz;vN=mat3(uM[0].xyz,uM[1].xyz,uM[2].xyz)*aN;vC=aC;vU=aU;gl_Position=uVP*p;}"
    val MF =
        HP +
            "in vec3 vP;in vec3 vN;in vec4 vC;in vec2 vU;uniform float uMode,uDark,uSnow,uWet,uFog,uSeason,uCl,uT,uFlash;uniform vec3 uSun,uEye;uniform vec2 uSize;uniform mat4 uSV;uniform sampler2D uG,uR,uL;uniform sampler2DShadow uS;\n" +
            NOISE +
            SKY +
            """
// Тень от солнца: пять проб, каждая уже сглажена видеокартой. За краем карты света хватает.
float shade(vec3 p,vec3 n){vec3 q=(uSV*vec4(p+n*.35,1.)).xyz*.5+.5;vec2 e=abs(q.xy-.5);if(max(e.x,e.y)>.495||q.z>1.)return 1.;q.z-=.0009;float t=1./2048.;
 float s=texture(uS,q)*.28;s+=.18*(texture(uS,q+vec3(t*1.4,t*.5,0.))+texture(uS,q+vec3(-t*.5,t*1.4,0.))+texture(uS,q+vec3(-t*1.4,-t*.5,0.))+texture(uS,q+vec3(t*.5,-t*1.4,0.)));return mix(s,1.,smoothstep(.42,.495,max(e.x,e.y)));}
vec3 tone(vec3 x){x*=.66;return clamp(x*(2.51*x+.03)/(x*(2.43*x+.59)+.14),0.,1.);}
void main(){
 vec3 n=normalize(vN);vec3 c=vC.rgb;float k=floor(vC.a+.5);vec3 gl=vec3(0.);vec3 E=uEye-vP;float d=length(E);vec3 V=E/d;if(dot(n,V)<0.&&k!=7.)n=-n;
 vec2 uv=vP.xz/uSize;float refl=0.,gloss=0.,spec=0.,water=0.;vec3 rn=n;float ao=1.;float near=1.-smoothstep(60.,300.,d);float ground=0.;
 vec2 G2=vec2(0.);vec2 uo=(uv-clamp(uv,0.,1.))*uSize;G2=texture(uL,clamp(uv,.004,.996)).rg*max(0.,1.-length(uo)/60.);
 if(uMode==2.){ground=1.;
  vec2 q=clamp(uv,.0015,.9985);float out_=length((uv-q)*uSize);float ff=smoothstep(50.,150.,out_);
  if(out_>0.){c=textureLod(uG,q,clamp(out_*.05,0.,6.)).rgb;c=mix(c,vec3(.37,.53,.28),smoothstep(.0,.06,c.r-c.g)*step(c.b,c.r)*smoothstep(8.,30.,out_));}else c=texture(uG,uv).rgb;
  float bl=clamp((c.b-c.r-.12)/.12,0.,1.);float g=clamp((c.g-max(c.r,c.b)-.015)/.07,0.,1.);float L=dot(c,vec3(.33));
  if(out_>0.&&bl<.4){ // Поля и перелески за забором.
   vec2 w=mat2(.86,.5,-.5,.86)*(vP.xz+18.*vec2(ns(vP.xz*.012),ns(vP.xz*.012+40.)));vec2 z=w/vec2(150.,96.);vec2 id=floor(z);vec2 fr=fract(z);float r=h2(id+7.);
   vec3 fc=r<.34?vec3(.36,.50,.25):(r<.56?vec3(.44,.55,.29):(r<.74?vec3(.60,.58,.33):(r<.88?vec3(.32,.45,.24):vec3(.52,.47,.34))));
   fc*=.93+.09*step(.5,fract((r<.5?w.x:w.y)*.09))+.10*(ns(vP.xz*.05)-.5);float edge=min(min(fr.x,1.-fr.x)*150.,min(fr.y,1.-fr.y)*96.);fc=mix(vec3(.24,.36,.19),fc,smoothstep(1.,4.,edge));
   float fo=smoothstep(.56,.62,ns(vP.xz*.0065)*.7+ns(vP.xz*.022)*.3);fc=mix(fc,vec3(.17,.29,.15)*(.75+.6*ns(vP.xz*.16)),fo);
   c=mix(c,fc,smoothstep(50.,150.,out_));g=max(g,smoothstep(50.,150.,out_));}
  // Мелкая фактура вблизи: трава, зерно бетона, вода.
  float a=ns(vP.xz*.9),b=ns(vP.xz*3.7);
  if(bl<.4){c*=1.-.10*g;c*=1.+g*((a-.5)*.20+(b-.5)*.26*near)+(1.-g)*((ns(vP.xz*.22)-.5)*.07+((a-.5)*.05+(b-.5)*.07)*near);}
  if(uSeason==1.)c=mix(c,vec3(.54,.48,.29)*(.42+L*1.1),g*(.86-.5*ff));
  if(uSeason==2.){c=mix(c,vec3(.53,.49,.32)*(.55+L),g*(1.-.4*ff));float s=smoothstep(.56,.66,ns(vP.xz*.055)*.6+ns(vP.xz*.17)*.4);c=mix(c,vec3(.93,.95,.97),s*g*.9);if(bl>.4){vec2 ip=vP.xz+vec2(uT*.2,0.);float i=smoothstep(.53,.57,ns(ip*.11)*.6+ns(ip*.37+9.)*.4);c=mix(c,vec3(.92,.95,.97),i*.85);bl*=1.-i;}}
  if(uSnow>0.){float ty=min(c.r,c.g)-c.b;g=max(g,smoothstep(.05,.11,ty)*(1.-smoothstep(.30,.42,ty)));c=mix(c,vec3(.90,.93,.97)*(.82+.22*ns(vP.xz*.03)+.06*(a-.5)),g*min(1.,uSnow*3.));c=mix(c,vec3(.9,.93,.96),(1.-g)*uSnow*.6*smoothstep(.35,.75,ns(vP.xz*.06)*.7+a*.3));if(bl>.4){c=mix(vec3(.80,.87,.92),vec3(.93,.95,.98),smoothstep(.4,.6,ns(vP.xz*.03)));bl=.15;}}
  if(bl>.4){water=1.;float h=.25;vec2 p=vP.xz;vec2 w1=vec2(uT*.7,uT*.35);float s0=ns(p*.22+w1*.4)+.5*ns(p*.7-w1);float sx=ns((p+vec2(h,0.))*.22+w1*.4)+.5*ns((p+vec2(h,0.))*.7-w1);float sz=ns((p+vec2(0.,h))*.22+w1*.4)+.5*ns((p+vec2(0.,h))*.7-w1);
   float wv=.55*(1.-.85*smoothstep(80.,700.,d));rn=normalize(vec3((s0-sx)*wv,1.,(s0-sz)*wv));c=mix(vec3(.10,.27,.33),vec3(.19,.40,.42),ns(p*.02)*.55);refl=.06+.75*pow(1.-max(dot(rn,V),0.),4.);gloss=220.;spec=1.6;}
  else{float wet=uWet*(1.-g);if(wet>0.){float pu=smoothstep(.45,.7,ns(vP.xz*.045));c*=1.-.34*wet;refl=wet*mix(.10,.9,pu)*(.10+.9*pow(1.-max(V.y,0.),3.));rn=normalize(n+vec3(b-.5,0.,a-.5)*.03);}}
  ao=1.-.55*G2.g*(bl>.4?0.:1.);
 }else{
  if(k==1.)c=texture(uR,vU).rgb;
  else if(k==2.){vec2 w=vec2(vU.x/3.4,vU.y/4.2);vec2 f=fract(w);float r=step(.2,f.x)*step(f.x,.8)*step(.28,f.y)*step(f.y,.8)*step(.3,w.y);float on=step(.45,h2(floor(w)+floor(vP.xz*.01)));gl+=r*on*vec3(1.,.74,.40)*uDark*.8;c*=1.-.10*step(.93,f.y)*(1.-r);c*=.96+.08*ns(vU*.6);c=mix(c,vec3(.10,.15,.20),r);refl=r*.38;gloss=60.;spec=r*.6;}
  else if(k==3.){float f=step(.07,fract(vU.x/3.2))*step(.05,fract(vU.y/2.8));f=max(f,step(vU.x+vU.y,.001));c=mix(vec3(.80,.85,.88),vec3(.10,.20,.27),f);refl=mix(.05,.5,f);gloss=120.;spec=f;gl+=vec3(1.,.78,.46)*uDark*.6*f*(.75+.25*h2(floor(vU/vec2(3.2,2.8))));}
  else if(k==4.)gl+=vec3(1.,.93,.75)*uDark;
  else if(k==5.){float w=step(15.,vU.x)*step(vU.x,66.)*step(.14,vU.y)*step(vU.y,.36)*step(.5,fract(vU.x*.5));float ck=step(4.2,vU.x)*step(vU.x,7.4)*step(.28,vU.y)*step(vU.y,.86)*step(.08,abs(fract(vU.x*.62)-.5));
   float dr=max(step(abs(vU.x-13.)-.85,0.),step(abs(vU.x-68.5)-.8,0.))*step(-.18,vU.y)*step(vU.y,.52);float di=max(step(abs(vU.x-13.)-.65,0.),step(abs(vU.x-68.5)-.6,0.))*step(-.12,vU.y)*step(vU.y,.46);c*=1.-.25*dr*(1.-di);
   c=mix(c,vec3(.05,.07,.10),max(w,ck));gl+=w*vec3(1.,.80,.50)*uDark*.75;if(vU.y<-.66)c*=.78;refl=.10+.35*max(w,ck);gloss=90.;spec=.9;}
  else if(k==7.){float con=vC.g;vec3 su=mix(vec3(.20,.37,.13),vec3(.38,.54,.20),vC.r);vec3 co=mix(vec3(.09,.23,.13),vec3(.17,.32,.17),vC.r);c=su;if(uSeason==1.)c=vC.r<.45?mix(vec3(.84,.50,.10),vec3(.92,.68,.16),vC.b):(vC.r<.8?mix(vec3(.72,.24,.09),vec3(.84,.40,.10),vC.b):vec3(.55,.55,.20));if(uSeason==2.)c=mix(vec3(.38,.33,.29),vec3(.47,.42,.35),vC.b);if(con>.5)c=co;
   float lf=ns(vP.xz*1.6+vP.y*2.1)*.6+ns(vP.zx*3.9-vP.y*3.3)*.4;c*=.62+.72*lf;if(uSnow>0.){if(con<.5)c=vec3(.36,.33,.32);c=mix(c,vec3(.9,.93,.96),clamp(n.y*1.4+.1+(lf-.5),0.,.9));}ao=.55+.45*smoothstep(0.,6.,vP.y);}
  else{refl=.05;gloss=40.;spec=.35;}
  if(uSnow>0.&&k<7.&&n.y>.7&&k!=5.&&vP.y>3.&&uMode==0.)c=mix(c,vec3(.93,.95,.98),min(.85,uSnow*2.));
  if(k!=7.)ao*=mix(1.-.45*G2.g,1.,smoothstep(0.,9.,vP.y));
 }
 float w=clamp(uDark*(1.-uDark)*4.,0.,1.);if(ground>.5&&water<.5){float gq=clamp((c.g-max(c.r,c.b))*7.,0.,1.);c=mix(c,vec3(dot(c,vec3(.3,.6,.1))),.22*gq);}vec3 al=c*c;
 float nl=dot(n,uSun);float dif=k==7.&&ground<.5?clamp((nl+.45)/1.45,0.,1.):max(nl,0.);float sh=dif>0.?shade(vP,n):0.;
 vec3 sun=mix(vec3(1.62,1.50,1.28),vec3(1.55,.92,.55),w)*(1.-uCl*.78);
 vec3 amb=mix(vec3(.30,.29,.24),mix(vec3(.46,.56,.72),vec3(.62,.66,.72),uCl),n.y*.5+.5)*mix(vec3(1.),vec3(.95,.78,.74),w);
 vec3 day=al*(sun*dif*sh+amb*ao);
 vec3 moon=vec3(.10,.135,.21)*(.45+.4*dif*sh)*ao;float fl=G2.r*(ground>.5?1.:(.45+.55*max(n.y,.25))*(1.-smoothstep(9.,30.,vP.y))*(k==1.?.4:1.));
 vec3 ni=1.35*al*(moon*(uMode==3.?2.1:1.)+fl*vec3(1.75,1.40,.96)*mix(1.,ao,.6));
 vec3 x=mix(day,ni,uDark);x+=al*uFlash*vec3(.62,.68,.9)*(.35+.65*max(n.y,0.));
 if(refl>0.||spec>0.){vec3 R=reflect(-V,rn);vec3 s=sky(abs(R.y),uDark,uCl);s*=s;if(R.y<0.)s*=.35;float fr=water>0.?refl:refl+(1.-refl)*.55*pow(1.-max(dot(rn,V),0.),5.)*step(.06,refl);x=mix(x,s*mix(1.,1.15,uDark),clamp(fr,0.,.95));
  vec3 H=normalize(uSun+V);x+=sun*pow(max(dot(rn,H),0.),gloss)*spec*sh*(1.-uDark);if(uWet>0.&&ground>.5)x+=refl*fl*vec3(.55,.42,.28)*uDark;}
 c=sqrt(tone(x+gl*gl*1.5));
 float f=1.-exp(-pow(d*uFog,1.35));vec3 hz=sky(.03,uDark,uCl);c=mix(c,hz,clamp(f,0.,1.));
 oC=vec4(c,1.);
}"""
    const val SV =
        VH +
            "in vec2 aP;uniform mat4 uI;out vec3 vD;void main(){vec4 a=uI*vec4(aP,-1.,1.);vec4 b=uI*vec4(aP,1.,1.);vD=b.xyz/b.w-a.xyz/a.w;gl_Position=vec4(aP,.9999,1.);}"
    val SF =
        HP +
            "in vec3 vD;uniform float uDark,uCl,uT,uFlash;uniform vec3 uSun;\n" +
            NOISE +
            SKY +
            """
void main(){vec3 d=normalize(vD);vec3 c=sky(d.y,uDark,uCl);
 vec3 s=normalize(vec3(uSun.x,mix(uSun.y,.05,clamp(uDark*1.8,0.,1.)),uSun.z));float a=max(dot(d,s),0.);
 if(d.y>.01){vec2 p=d.xz/(d.y+.16)*1.4+vec2(uT*.006,0.);float f=ns(p*1.3)*.46+ns(p*2.9)*.27+ns(p*6.1)*.17+ns(p*13.)*.10;float m=smoothstep(mix(.50,.25,uCl),mix(.76,.6,uCl),f)*smoothstep(.01,.16,d.y);
  // Облака светлее со стороны солнца.
  float l=clamp((f-ns((p-s.xz*.22)*1.3)*.46-ns((p-s.xz*.22)*2.9)*.27-.14)*2.6+.6,0.,1.);
  vec3 cc=mix(mix(vec3(.74,.79,.86),vec3(1.),l),vec3(.62,.66,.70)*(.8+.3*l),uCl);cc=mix(cc,vec3(.09,.12,.19)*(.7+.6*l),uDark);cc=mix(cc,mix(vec3(.62,.42,.45),vec3(1.,.74,.52),l),clamp(uDark*(1.-uDark)*3.6,0.,.9));c=mix(c,cc,m*.85);
  vec2 g=floor(d.xz/(d.y+.4)*150.);float st=step(.9975,h2(g));c+=st*h2(g+3.)*smoothstep(.62,1.,uDark)*(1.-m)*(1.-uCl)*.8;c+=vec3(1.,.84,.58)*(smoothstep(.9992,.9996,a)*1.4+pow(a,300.)*.7)*(1.-uDark*.8)*(1.-uCl)*(1.-m*.7);}
 c+=uFlash*vec3(.30,.33,.44)*(.35+.65*ns(d.xz/(abs(d.y)+.2)*2.));
 c+=vec3(1.,.72,.42)*pow(a,14.)*.20*(1.-uDark)*(1.-uCl);
 oC=vec4(c,1.);}"""
    const val PV =
        VH +
            "in vec3 aP;in vec2 aQ;in float aS;in vec4 aC;in float aK;uniform mat4 uVP;uniform vec3 uPx;out vec2 vQ;out vec4 vC;out float vK;void main(){vec4 p=uVP*vec4(aP,1.);float s=max(aS,aK<.5?p.w*uPx.z:0.);p.xy+=aQ*s*uPx.xy;gl_Position=p;vQ=aQ;vC=aC;vK=aK;}"
    val PF =
        HP +
            "in vec2 vQ;in vec4 vC;in float vK;void main(){float r=length(vQ);if(r>1.)discard;float a=vK<.5?(pow(1.-r,2.4)+smoothstep(.34,.12,r)*.7):smoothstep(1.,.15,r);a*=vC.a;oC=vec4(vC.rgb*a,vK<.5?0.:a);}"
}
