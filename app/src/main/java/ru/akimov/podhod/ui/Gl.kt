package ru.akimov.podhod.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES20.*
import android.opengl.GLES30.GL_COMPARE_REF_TO_TEXTURE
import android.opengl.GLES30.GL_DEPTH_COMPONENT24
import android.opengl.GLES30.GL_RG
import android.opengl.GLES30.GL_RG8
import android.opengl.GLES30.GL_TEXTURE_COMPARE_FUNC
import android.opengl.GLES30.GL_TEXTURE_COMPARE_MODE
import android.opengl.GLES30.glDrawBuffers
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import ru.akimov.podhod.view.*

/** Объёмный вид поля на видеокарте. Кадр готовит Stage, здесь он только рисуется. */
class GlField(ctx: Context, private val art: String, private val geo: Geo) :
    GLSurfaceView(ctx), GLSurfaceView.Renderer {
    @Volatile var snap: Snap? = null
    /** Видеокарта не потянула: показываем карту. */
    @Volatile var broken = false
    @Volatile private var shot: ((Bitmap?) -> Unit)? = null
    private var w = 1
    private var h = 1
    private var pd = 0
    private var fbo = 0
    private var pm = 0
    private var ps = 0
    private var pp = 0
    private val vbo = HashMap<String, IntArray>()
    private var ground = IntArray(2)
    private var solid = IntArray(2)
    private var quad = 0
    private var dyn = 0
    private var dots: FloatBuffer = buf(FloatArray(11))
    private val sun = Sun.dir
    private val one = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)

    init {
        if (
            (ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
                .deviceConfigurationInfo
                .reqGlEsVersion < 0x30000
        )
            broken = true
        setEGLContextClientVersion(if (broken) 2 else 3)
        setEGLConfigChooser(Smooth())
        preserveEGLContextOnPause = true
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    /** Сглаживание, если видеокарта умеет. */
    private class Smooth : EGLConfigChooser {
        override fun chooseConfig(egl: EGL10, d: EGLDisplay): EGLConfig {
            for (extra in
                listOf(
                    intArrayOf(EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, 4),
                    intArrayOf(EGL10.EGL_SAMPLE_BUFFERS, 1, EGL10.EGL_SAMPLES, 2),
                    IntArray(0),
                )) for (z in listOf(24, 16)) {
                val a =
                    intArrayOf(
                        EGL10.EGL_RED_SIZE,
                        8,
                        EGL10.EGL_GREEN_SIZE,
                        8,
                        EGL10.EGL_BLUE_SIZE,
                        8,
                        EGL10.EGL_DEPTH_SIZE,
                        z,
                        EGL10.EGL_STENCIL_SIZE,
                        8,
                        EGL10.EGL_RENDERABLE_TYPE,
                        4,
                    ) + extra + intArrayOf(EGL10.EGL_NONE)
                val n = IntArray(1)
                val c = arrayOfNulls<EGLConfig>(1)
                if (egl.eglChooseConfig(d, a, c, 1, n) && n[0] > 0) return c[0]!!
            }
            error("Нет подходящего режима экрана")
        }
    }

    private fun buf(a: FloatArray, n: Int = a.size): FloatBuffer {
        val b = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        b.put(a, 0, n)
        b.position(0)
        return b
    }

    private fun shader(t: Int, s: String): Int {
        val i = glCreateShader(t)
        glShaderSource(i, s)
        glCompileShader(i)
        val ok = IntArray(1)
        glGetShaderiv(i, GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            android.util.Log.e("Vyshka", glGetShaderInfoLog(i))
            broken = true
        }
        return i
    }

    private fun program(v: String, f: String): Int {
        val p = glCreateProgram()
        glAttachShader(p, shader(GL_VERTEX_SHADER, v))
        glAttachShader(p, shader(GL_FRAGMENT_SHADER, f))
        glLinkProgram(p)
        val ok = IntArray(1)
        glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) broken = true
        return p
    }

    private fun mesh(b: FloatArray, n: Int): IntArray {
        val i = IntArray(1)
        glGenBuffers(1, i, 0)
        glBindBuffer(GL_ARRAY_BUFFER, i[0])
        glBufferData(GL_ARRAY_BUFFER, n * 48, buf(b, n * 12), GL_STATIC_DRAW)
        return intArrayOf(i[0], n)
    }

    private fun wrap(f: Int) {
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, f)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
    }

    private fun tex(unit: Int, name: String) {
        val i = IntArray(1)
        glGenTextures(1, i, 0)
        glActiveTexture(GL_TEXTURE0 + unit)
        glBindTexture(GL_TEXTURE_2D, i[0])
        // На слабых телефонах земля вдвое мельче.
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mx = IntArray(1)
        glGetIntegerv(GL_MAX_TEXTURE_SIZE, mx, 0)
        val b =
            context.assets.open("$name.webp").use {
                BitmapFactory.decodeStream(
                    it,
                    null,
                    BitmapFactory.Options().also { o ->
                        o.inSampleSize =
                            if (
                                unit == 0 &&
                                    (am.isLowRamDevice || am.memoryClass < 192 || mx[0] < 4096)
                            )
                                2
                            else 1
                    },
                )
            }!!
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, b, 0)
        glGenerateMipmap(GL_TEXTURE_2D)
        wrap(GL_LINEAR_MIPMAP_LINEAR)
        b.recycle()
        val an = FloatArray(1)
        if (glGetString(GL_EXTENSIONS)?.contains("texture_filter_anisotropic") == true) {
            glGetFloatv(0x84FF, an, 0)
            glTexParameterf(GL_TEXTURE_2D, 0x84FE, an[0].coerceAtMost(8f))
        }
    }

    override fun onSurfaceCreated(g: GL10?, c: EGLConfig?) {
        if (broken) return
        try {
            vbo.clear()
            pd = program(Glsl.DV, Glsl.DF)
            pm = program(Glsl.MV, Glsl.MF)
            ps = program(Glsl.SV, Glsl.SF)
            pp = program(Glsl.PV, Glsl.PF)
            tex(0, art + "_g")
            tex(1, art + "_r")
            val i = IntArray(1)
            glGenTextures(1, i, 0)
            glActiveTexture(GL_TEXTURE2)
            glBindTexture(GL_TEXTURE_2D, i[0])
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1)
            val l = geo.light()
            val b = ByteBuffer.allocateDirect(l.size)
            b.put(l)
            b.position(0)
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RG8, 256, 512, 0, GL_RG, GL_UNSIGNED_BYTE, b)
            wrap(GL_LINEAR)
            // Карта теней: глубина со стороны солнца.
            glGenTextures(1, i, 0)
            glActiveTexture(GL_TEXTURE3)
            glBindTexture(GL_TEXTURE_2D, i[0])
            glTexImage2D(
                GL_TEXTURE_2D,
                0,
                GL_DEPTH_COMPONENT24,
                Sun.SIZE,
                Sun.SIZE,
                0,
                GL_DEPTH_COMPONENT,
                GL_UNSIGNED_INT,
                null,
            )
            wrap(GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL)
            val old = IntArray(1)
            glGetIntegerv(GL_FRAMEBUFFER_BINDING, old, 0)
            val sh = i[0]
            glGenFramebuffers(1, i, 0)
            fbo = i[0]
            glBindFramebuffer(GL_FRAMEBUFFER, fbo)
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, sh, 0)
            glDrawBuffers(1, intArrayOf(GL_NONE), 0)
            if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) broken = true
            glBindFramebuffer(GL_FRAMEBUFFER, old[0])
            val r = 4000f
            val e = Buf()
            for ((x, z) in listOf(-r to -r, r to -r, r to r, -r to -r, r to r, -r to r)) e.v(
                x,
                0f,
                z,
                0f,
                1f,
                0f,
            )
            ground = mesh(e.f, e.n)
            solid = mesh(geo.solid.f, geo.solid.n)
            glGenBuffers(1, i, 0)
            quad = i[0]
            glBindBuffer(GL_ARRAY_BUFFER, quad)
            glBufferData(
                GL_ARRAY_BUFFER,
                32,
                buf(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)),
                GL_STATIC_DRAW,
            )
            glGenBuffers(1, i, 0)
            dyn = i[0]
        } catch (x: Exception) {
            android.util.Log.e("Vyshka", "3D", x)
            broken = true
        }
    }

    override fun onSurfaceChanged(g: GL10?, ww: Int, hh: Int) {
        w = ww
        h = hh
        glViewport(0, 0, ww, hh)
    }

    private fun u(p: Int, n: String) = glGetUniformLocation(p, n)

    private fun draw(m: IntArray, mat: FloatArray, mode: Float) {
        glUniformMatrix4fv(u(pm, "uM"), 1, false, mat, 0)
        glUniform1f(u(pm, "uMode"), mode)
        glBindBuffer(GL_ARRAY_BUFFER, m[0])
        for ((i, a) in at.withIndex()) if (a >= 0) {
            glEnableVertexAttribArray(a)
            glVertexAttribPointer(a, sizes[i], GL_FLOAT, false, 48, offs[i])
        }
        glDrawArrays(GL_TRIANGLES, 0, m[1])
    }

    private var at = IntArray(4)
    private val sizes = intArrayOf(3, 3, 4, 2)
    private val offs = intArrayOf(0, 12, 24, 40)
    /** Не успевает за экраном — рисуем мельче, картинку растянет сам телефон. */
    private var lastAt = 0L
    private var slow = 0f
    private var seen = 0
    private var part = 1f
    private var full = 0 to 0

    private fun pace() {
        val t = System.nanoTime()
        val d = (t - lastAt) / 1e6f
        lastAt = t
        if (d > 250) return
        if (full.first == 0) full = w to h
        slow += (d - slow) * 0.05f
        if (++seen > 90 && slow > 27 && part > 0.5f) {
            part = if (part > 0.9f) 0.72f else 0.5f
            seen = 0
            slow = 16f
            val a = (full.first * part).toInt()
            val b = (full.second * part).toInt()
            post { holder.setFixedSize(a, b) }
        }
    }

    override fun onDrawFrame(g: GL10?) {
        pace()
        val s = snap
        if (s == null || broken) {
            glClearColor(0.6f, 0.7f, 0.75f, 1f)
            glClear(GL_COLOR_BUFFER_BIT)
            return
        }
        fun m(k: String) = vbo.getOrPut(k) { Models.get(k).let { mesh(it.f, it.n) } }
        // Сначала кадр глазами солнца, потом обычный.
        val back = IntArray(1)
        glGetIntegerv(GL_FRAMEBUFFER_BINDING, back, 0)
        glBindFramebuffer(GL_FRAMEBUFFER, fbo)
        glViewport(0, 0, Sun.SIZE, Sun.SIZE)
        glDepthMask(true)
        glDisable(GL_BLEND)
        glEnable(GL_DEPTH_TEST)
        glDepthFunc(GL_LESS)
        glClear(GL_DEPTH_BUFFER_BIT)
        glUseProgram(pd)
        glEnable(GL_POLYGON_OFFSET_FILL)
        glPolygonOffset(1.5f, 2f)
        glUniformMatrix4fv(u(pd, "uVP"), 1, false, s.sun, 0)
        val dp = glGetAttribLocation(pd, "aP")
        val dm = u(pd, "uM")
        glEnableVertexAttribArray(dp)
        fun depth(v: IntArray, mat: FloatArray) {
            glUniformMatrix4fv(dm, 1, false, mat, 0)
            glBindBuffer(GL_ARRAY_BUFFER, v[0])
            glVertexAttribPointer(dp, 3, GL_FLOAT, false, 48, 0)
            glDrawArrays(GL_TRIANGLES, 0, v[1])
        }
        depth(solid, one)
        for (i in s.items) depth(m(i.key), i.m)
        glDisableVertexAttribArray(dp)
        glDisable(GL_POLYGON_OFFSET_FILL)
        glBindFramebuffer(GL_FRAMEBUFFER, back[0])
        glViewport(0, 0, w, h)
        glDepthMask(true)
        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT or GL_STENCIL_BUFFER_BIT)
        glDisable(GL_DEPTH_TEST)
        glUseProgram(ps)
        glUniformMatrix4fv(u(ps, "uI"), 1, false, s.inv, 0)
        glUniform1f(u(ps, "uDark"), s.dark)
        glUniform1f(u(ps, "uCl"), s.cloudy)
        glUniform1f(u(ps, "uT"), s.t % 600)
        glUniform1f(u(ps, "uFlash"), s.flash)
        glUniform3fv(u(ps, "uSun"), 1, sun, 0)
        val q = glGetAttribLocation(ps, "aP")
        glBindBuffer(GL_ARRAY_BUFFER, quad)
        glEnableVertexAttribArray(q)
        glVertexAttribPointer(q, 2, GL_FLOAT, false, 0, 0)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        glDisableVertexAttribArray(q)
        glEnable(GL_DEPTH_TEST)
        glDepthFunc(GL_LESS)
        glUseProgram(pm)
        at =
            intArrayOf(
                glGetAttribLocation(pm, "aP"),
                glGetAttribLocation(pm, "aN"),
                glGetAttribLocation(pm, "aC"),
                glGetAttribLocation(pm, "aU"),
            )
        glUniformMatrix4fv(u(pm, "uVP"), 1, false, s.vp, 0)
        glUniform3fv(u(pm, "uSun"), 1, sun, 0)
        glUniform3fv(u(pm, "uEye"), 1, s.eye, 0)
        glUniform2f(u(pm, "uSize"), geo.w, geo.h)
        for ((n, v) in
            listOf(
                "uDark" to s.dark,
                "uSnow" to s.snow,
                "uWet" to s.wet,
                "uFog" to s.fog,
                "uSeason" to s.season.toFloat(),
                "uCl" to s.cloudy,
                "uT" to s.t % 600,
                "uFlash" to s.flash,
            )) glUniform1f(u(pm, n), v)
        glUniform1i(u(pm, "uG"), 0)
        glUniform1i(u(pm, "uR"), 1)
        glUniform1i(u(pm, "uL"), 2)
        glUniform1i(u(pm, "uS"), 3)
        glUniformMatrix4fv(u(pm, "uSV"), 1, false, s.sun, 0)
        draw(ground, one, 2f)
        draw(solid, one, 0f)
        for (i in s.items) draw(m(i.key), i.m, 3f)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        for (a in at) if (a >= 0) glDisableVertexAttribArray(a)
        // Дым и точки света.
        if (s.dotN > 0) {
            val need = s.dotN * 66
            if (dots.capacity() < need) dots = buf(FloatArray(need * 2))
            dots.clear()
            var n = 0
            for (pass in listOf(1f, 0f)) for (i in 0 until s.dotN) {
                val o = i * 9
                if (s.dots[o + 8] != pass) continue
                for (c in corners) {
                    dots.put(s.dots, o, 3).put(c[0]).put(c[1]).put(s.dots, o + 3, 6)
                    n++
                }
            }
            dots.position(0)
            glDepthMask(false)
            glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
            glUseProgram(pp)
            glBindBuffer(GL_ARRAY_BUFFER, dyn)
            glBufferData(GL_ARRAY_BUFFER, n * 44, dots, GL_DYNAMIC_DRAW)
            glUniformMatrix4fv(u(pp, "uVP"), 1, false, s.vp, 0)
            val f = 1 / kotlin.math.tan(Math.toRadians((s.cam?.fov ?: 42f) / 2.0)).toFloat()
            glUniform3f(u(pp, "uPx"), f * h / w, f, s.sprPx / f)
            val l =
                listOf(
                        Triple("aP", 3, 0),
                        Triple("aQ", 2, 12),
                        Triple("aS", 1, 20),
                        Triple("aC", 4, 24),
                        Triple("aK", 1, 40),
                    )
                    .map { (nm, sz, of) ->
                        glGetAttribLocation(pp, nm).also {
                            glEnableVertexAttribArray(it)
                            glVertexAttribPointer(it, sz, GL_FLOAT, false, 44, of)
                        }
                    }
            glDrawArrays(GL_TRIANGLES, 0, n)
            l.forEach { glDisableVertexAttribArray(it) }
            glDepthMask(true)
        }
        shot?.let { f ->
            shot = null
            val b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, b)
            b.position(0)
            val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bm.copyPixelsFromBuffer(b)
            val mx = android.graphics.Matrix()
            mx.setScale(1f, -1f)
            val r = Bitmap.createBitmap(bm, 0, 0, w, h, mx, false)
            post { f(r) }
        }
    }

    private val corners =
        arrayOf(
            floatArrayOf(-1f, -1f),
            floatArrayOf(1f, -1f),
            floatArrayOf(1f, 1f),
            floatArrayOf(-1f, -1f),
            floatArrayOf(1f, 1f),
            floatArrayOf(-1f, 1f),
        )

    fun show(s: Snap) {
        snap = s
        requestRender()
    }

    fun grab(f: (Bitmap?) -> Unit) {
        shot = f
        requestRender()
    }
}

/** Подписи и метки поверх объёмного вида. */
internal class SpacePen(val tm: TextMeasurer) : Pen {
    lateinit var d: DrawScope
    lateinit var cam: Cam3
    /** Точек экрана в единице плашки. */
    var kk = 3f
    /** Плашки за краем экрана придвигаем внутрь на столько точек. */
    var edge = 0f
    val rects = LinkedHashMap<Int, Rect>()
    override val window
        get() = true

    override var up = 0f

    private fun p(x: Float, y: Float) = cam.at(x, up + 0.4f, y)

    private var pin: Offset? = null
    private var hide = false
    private var px = 0f
    private var py = 0f
    private var pid = 0

    override fun pin(x: Float, y: Float, id: Int) {
        val a = p(x, y)
        px = x
        py = y
        pid = id
        hide = a == null
        pin =
            if (a == null) Offset(-9999f, -9999f)
            else if (edge > 0)
                Offset(
                    if (a[0] > cam.pxW - edge * 3 && a[1] > cam.pxH - edge * 5)
                        cam.pxW - edge * 3.4f
                    else a[0].coerceIn(edge, max(edge, cam.pxW - edge)),
                    a[1].coerceIn(edge * 0.4f, max(edge, cam.pxH - edge * 0.4f)),
                )
            else Offset(a[0], a[1])
    }

    override fun unpin() {
        pin = null
        hide = false
    }

    private fun q(x: Float, y: Float): Offset {
        val a = pin!!
        return Offset(a.x + (x - px) * kk, a.y + (y - py) * kk)
    }

    private val texts = HashMap<String, TextLayoutResult>()

    private fun layout(s: String, size: Float, c: Long): TextLayoutResult {
        if (texts.size > 400) texts.clear()
        val z = (size * kk).roundToInt().coerceAtLeast(4)
        return texts.getOrPut("$s|$z|$c") {
            tm.measure(
                s,
                TextStyle(
                    color = Color(c),
                    fontSize = with(d) { z.toFloat().toSp() },
                    fontFamily = Cond,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }

    override fun img(
        name: String,
        x: Float,
        y: Float,
        size: Float,
        rot: Float,
        alpha: Float,
        dim: Float,
        shadow: Boolean,
        tint: Long,
    ) {}

    override fun line(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        w: Float,
        c: Long,
        dash: Boolean,
    ) {
        val a = p(x1, y1) ?: return
        val b = p(x2, y2) ?: return
        d.drawLine(
            Color(c),
            Offset(a[0], a[1]),
            Offset(b[0], b[1]),
            (w * (a[2] + b[2]) / 2).coerceIn(2f, 60f),
            StrokeCap.Round,
        )
    }

    override fun circle(x: Float, y: Float, r: Float, c: Long, stroke: Float) {
        if (hide) return
        if (pin != null) {
            d.drawCircle(
                Color(c),
                r * kk,
                q(x, y),
                style = if (stroke > 0) Stroke(stroke * kk) else Fill,
            )
            return
        }
        val path = Path()
        for (i in 0..24) {
            val a = i * PI.toFloat() / 12
            val o = p(x + cos(a) * r, y + sin(a) * r) ?: return
            if (i == 0) path.moveTo(o[0], o[1]) else path.lineTo(o[0], o[1])
        }
        path.close()
        d.drawPath(
            path,
            Color(c),
            style =
                if (stroke > 0) Stroke((stroke * (p(x, y)?.get(2) ?: 1f)).coerceAtLeast(2f))
                else Fill,
        )
    }

    override fun arc(x: Float, y: Float, r: Float, part: Float, w: Float, c: Long) {
        if (pin == null || hide) return
        val o = q(x, y)
        d.drawArc(
            Color(c),
            -90f,
            360f * part,
            false,
            Offset(o.x - r * kk, o.y - r * kk),
            Size(2 * r * kk, 2 * r * kk),
            style = Stroke(w * kk),
        )
    }

    override fun box(x: Float, y: Float, w: Float, h: Float, r: Float, c: Long, stroke: Float) {
        if (hide) return
        if (pin != null) {
            val a = q(x, y)
            val z = Size(w * kk, h * kk)
            d.drawRoundRect(
                Color(c),
                a,
                z,
                CornerRadius(r * kk),
                style = if (stroke > 0) Stroke(stroke * kk) else Fill,
            )
            if (stroke == 0f) rects[pid] = Rect(a, z)
            return
        }
        val l =
            listOf(
                p(x, y) ?: return,
                p(x + w, y) ?: return,
                p(x + w, y + h) ?: return,
                p(x, y + h) ?: return,
            )
        val path = Path()
        l.forEachIndexed { i, o ->
            if (i == 0) path.moveTo(o[0], o[1]) else path.lineTo(o[0], o[1])
        }
        path.close()
        d.drawPath(
            path,
            Color(c),
            style = if (stroke > 0) Stroke((stroke * l[0][2]).coerceAtLeast(2f)) else Fill,
        )
    }

    override fun text(s: String, x: Float, y: Float, size: Float, c: Long) {
        if (hide) return
        val l = layout(s, size, c)
        val o = if (pin != null) q(x, y) else p(x, y)?.let { Offset(it[0], it[1]) } ?: return
        d.drawText(l, topLeft = Offset(o.x - l.size.width / 2f, o.y - l.size.height / 2f))
    }

    override fun textW(s: String, size: Float) = layout(s, size, 0xFFFFFFFF).size.width / kk

    /** Капли и снег перед стеклом. */
    fun fall(wx: ru.akimov.podhod.engine.Wx, t: Float) {
        val w = cam.pxW
        val h = cam.pxH
        fun fr(v: Float) = v - kotlin.math.floor(v)
        when (wx) {
            ru.akimov.podhod.engine.Wx.RAIN,
            ru.akimov.podhod.engine.Wx.STORM ->
                for (i in 0 until 90) {
                    val x = fr(i * 0.618f) * w
                    val y = fr(i * 0.371f + t * (1.6f + i % 5 * 0.25f)) * h
                    d.drawLine(
                        Color(0x66D6E6F2),
                        Offset(x, y),
                        Offset(x - h * 0.006f, y + h * (0.025f + i % 3 * 0.012f)),
                        1.6f,
                    )
                }
            ru.akimov.podhod.engine.Wx.SNOW ->
                for (i in 0 until 110) {
                    val k = 0.4f + (i * 0.37f % 1f)
                    d.drawCircle(
                        Color(0xCCFFFFFF),
                        h * 0.0022f * k * 1.6f,
                        Offset(
                            fr(i * 0.618f + 0.05f * sin(t * 0.8f + i) + t * 0.03f * k) * w,
                            fr(i * 0.371f + t * 0.12f * k) * h,
                        ),
                    )
                }
            else -> {}
        }
    }
}

/** Снимок в галерею. На старых телефонах файл ложится в папку игры. */
object Shots {
    fun save(ctx: Context, b: Bitmap): String =
        try {
            val name = "Vyshka_${System.currentTimeMillis()}.png"
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                val v = android.content.ContentValues()
                v.put("_display_name", name)
                v.put("mime_type", "image/png")
                v.put("relative_path", "Pictures/Вышка")
                val u =
                    ctx.contentResolver.insert(
                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        v,
                    )!!
                ctx.contentResolver.openOutputStream(u)!!.use {
                    b.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                "Снимок в галерее, альбом «Вышка»."
            } else {
                val f = java.io.File(ctx.getExternalFilesDir(null), name)
                f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                "Снимок сохранён: ${f.path}"
            }
        } catch (e: Exception) {
            "Не получилось сохранить снимок."
        }
}
