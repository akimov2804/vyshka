package ru.akimov.podhod.web

import kotlin.math.PI
import kotlin.math.tan
import ru.akimov.podhod.view.*

/** The same frame as ui/Gl.kt draws on a phone, in WebGL 2. Shaders are shared. */
class Gl(canvas: dynamic) {
    private val g: dynamic =
        canvas.getContext("webgl2", js("({antialias:true,alpha:false,powerPreference:'high-performance'})"))
            ?: error("WebGL 2")

    private class Mesh(val vbo: dynamic, val n: Int)

    private class Prog(val g: dynamic, val p: dynamic) {
        private val us = HashMap<String, dynamic>()

        fun u(n: String): dynamic = us.getOrPut(n) { g.getUniformLocation(p, n) }

        fun a(n: String): Int = g.getAttribLocation(p, n)
    }

    private val pd = program(Glsl.DV, Glsl.DF)
    private val pm = program(Glsl.MV, Glsl.MF)
    private val ps = program(Glsl.SV, Glsl.SF)
    private val pp = program(Glsl.PV, Glsl.PF)
    private val depthP = pd.a("aP")
    private val skyP = ps.a("aP")
    private val at = listOf("aP" to 3, "aN" to 3, "aC" to 4, "aU" to 2).map { (n, k) -> pm.a(n) to k }
    private val dotAt =
        listOf(Triple("aP", 3, 0), Triple("aQ", 2, 12), Triple("aS", 1, 20), Triple("aC", 4, 24), Triple("aK", 1, 40))
            .map { (n, k, o) -> Triple(pp.a(n), k, o) }
    private val models = HashMap<String, Mesh>()
    private val one = floatArrayOf(1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
    private val quad = buffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val dyn: dynamic = g.createBuffer()
    private var dots = FloatArray(0)
    private val ground: Mesh
    private val fbo: dynamic
    private var solid: Mesh? = null
    private var geo: Geo? = null

    init {
        val r = 4000f
        val b = Buf()
        for ((x, z) in listOf(-r to -r, r to -r, r to r, -r to -r, r to r, -r to r)) b.v(x, 0f, z, 0f, 1f, 0f)
        ground = mesh(b)
        // The shadow map: depth as the sun sees it.
        g.activeTexture(g.TEXTURE3)
        val t: dynamic = g.createTexture()
        g.bindTexture(g.TEXTURE_2D, t)
        g.texImage2D(g.TEXTURE_2D, 0, g.DEPTH_COMPONENT24, Sun.SIZE, Sun.SIZE, 0, g.DEPTH_COMPONENT, g.UNSIGNED_INT, null)
        wrap(g.LINEAR)
        g.texParameteri(g.TEXTURE_2D, g.TEXTURE_COMPARE_MODE, g.COMPARE_REF_TO_TEXTURE)
        g.texParameteri(g.TEXTURE_2D, g.TEXTURE_COMPARE_FUNC, g.LEQUAL)
        fbo = g.createFramebuffer()
        g.bindFramebuffer(g.FRAMEBUFFER, fbo)
        g.framebufferTexture2D(g.FRAMEBUFFER, g.DEPTH_ATTACHMENT, g.TEXTURE_2D, t, 0)
        g.drawBuffers(arrayOf(g.NONE))
        g.bindFramebuffer(g.FRAMEBUFFER, null)
    }

    private fun program(v: String, f: String): Prog {
        val p: dynamic = g.createProgram()
        for (i in 0..1) {
            val s: dynamic = g.createShader(if (i == 0) g.VERTEX_SHADER else g.FRAGMENT_SHADER)
            g.shaderSource(s, if (i == 0) v else f)
            g.compileShader(s)
            if (g.getShaderParameter(s, g.COMPILE_STATUS) == false) error("${g.getShaderInfoLog(s)}")
            g.attachShader(p, s)
        }
        g.linkProgram(p)
        if (g.getProgramParameter(p, g.LINK_STATUS) == false) error("${g.getProgramInfoLog(p)}")
        return Prog(g, p)
    }

    private fun buffer(a: dynamic): dynamic {
        val b: dynamic = g.createBuffer()
        g.bindBuffer(g.ARRAY_BUFFER, b)
        g.bufferData(g.ARRAY_BUFFER, a, g.STATIC_DRAW)
        return b
    }

    private fun mesh(b: Buf) = Mesh(buffer(b.f.asDynamic().subarray(0, b.n * 12)), b.n)

    private fun wrap(min: dynamic) {
        g.texParameteri(g.TEXTURE_2D, g.TEXTURE_MIN_FILTER, min)
        g.texParameteri(g.TEXTURE_2D, g.TEXTURE_MAG_FILTER, g.LINEAR)
        g.texParameteri(g.TEXTURE_2D, g.TEXTURE_WRAP_S, g.CLAMP_TO_EDGE)
        g.texParameteri(g.TEXTURE_2D, g.TEXTURE_WRAP_T, g.CLAMP_TO_EDGE)
    }

    private val textures = arrayOfNulls<Any>(3)

    private fun texture(unit: Int) {
        textures[unit]?.let { g.deleteTexture(it) }
        val t: dynamic = g.createTexture()
        textures[unit] = t
        g.activeTexture(g.TEXTURE0.unsafeCast<Int>() + unit)
        g.bindTexture(g.TEXTURE_2D, t)
    }

    private fun picture(unit: Int, im: dynamic) {
        texture(unit)
        g.texImage2D(g.TEXTURE_2D, 0, g.RGBA, g.RGBA, g.UNSIGNED_BYTE, im)
        g.generateMipmap(g.TEXTURE_2D)
        wrap(g.LINEAR_MIPMAP_LINEAR)
        val e: dynamic = g.getExtension("EXT_texture_filter_anisotropic")
        if (e != null) g.texParameterf(g.TEXTURE_2D, e.TEXTURE_MAX_ANISOTROPY_EXT, 8)
    }

    fun load(geo: Geo, land: dynamic, roofs: dynamic) {
        this.geo = geo
        solid?.let { g.deleteBuffer(it.vbo) }
        solid = mesh(geo.solid)
        picture(0, land)
        picture(1, roofs)
        texture(2)
        g.pixelStorei(g.UNPACK_ALIGNMENT, 1)
        val l = geo.light().asDynamic()
        g.texImage2D(g.TEXTURE_2D, 0, g.RG8, 256, 512, 0, g.RG, g.UNSIGNED_BYTE, js("new Uint8Array(l.buffer, l.byteOffset, l.length)"))
        wrap(g.LINEAR)
    }

    private fun model(k: String) = models.getOrPut(k) { mesh(Models.get(k)) }

    private fun depth(m: Mesh, mat: FloatArray) {
        g.uniformMatrix4fv(pd.u("uM"), false, mat)
        g.bindBuffer(g.ARRAY_BUFFER, m.vbo)
        g.vertexAttribPointer(depthP, 3, g.FLOAT, false, 48, 0)
        g.drawArrays(g.TRIANGLES, 0, m.n)
    }

    private fun draw(m: Mesh, mat: FloatArray, mode: Float) {
        g.uniformMatrix4fv(pm.u("uM"), false, mat)
        g.uniform1f(pm.u("uMode"), mode)
        g.bindBuffer(g.ARRAY_BUFFER, m.vbo)
        var off = 0
        for ((a, k) in at) {
            if (a >= 0) {
                g.enableVertexAttribArray(a)
                g.vertexAttribPointer(a, k, g.FLOAT, false, 48, off)
            }
            off += k * 4
        }
        g.drawArrays(g.TRIANGLES, 0, m.n)
    }

    fun frame(s: Snap, w: Int, h: Int) {
        val geo = geo ?: return
        val solid = solid ?: return
        // First through the eyes of the sun, then the usual frame.
        g.bindFramebuffer(g.FRAMEBUFFER, fbo)
        g.viewport(0, 0, Sun.SIZE, Sun.SIZE)
        g.depthMask(true)
        g.disable(g.BLEND)
        g.enable(g.DEPTH_TEST)
        g.depthFunc(g.LESS)
        g.clear(g.DEPTH_BUFFER_BIT)
        g.useProgram(pd.p)
        g.enable(g.POLYGON_OFFSET_FILL)
        g.polygonOffset(1.5, 2)
        g.uniformMatrix4fv(pd.u("uVP"), false, s.sun)
        g.enableVertexAttribArray(depthP)
        depth(solid, one)
        for (i in s.items) depth(model(i.key), i.m)
        g.disableVertexAttribArray(depthP)
        g.disable(g.POLYGON_OFFSET_FILL)

        g.bindFramebuffer(g.FRAMEBUFFER, null)
        g.viewport(0, 0, w, h)
        g.clear(g.COLOR_BUFFER_BIT.unsafeCast<Int>() or g.DEPTH_BUFFER_BIT.unsafeCast<Int>())
        g.disable(g.DEPTH_TEST)
        g.useProgram(ps.p)
        g.uniformMatrix4fv(ps.u("uI"), false, s.inv)
        g.uniform1f(ps.u("uDark"), s.dark)
        g.uniform1f(ps.u("uCl"), s.cloudy)
        g.uniform1f(ps.u("uT"), s.t % 600)
        g.uniform1f(ps.u("uFlash"), s.flash)
        g.uniform3fv(ps.u("uSun"), Sun.dir)
        g.bindBuffer(g.ARRAY_BUFFER, quad)
        g.enableVertexAttribArray(skyP)
        g.vertexAttribPointer(skyP, 2, g.FLOAT, false, 0, 0)
        g.drawArrays(g.TRIANGLE_STRIP, 0, 4)
        g.disableVertexAttribArray(skyP)

        g.enable(g.DEPTH_TEST)
        g.useProgram(pm.p)
        g.uniformMatrix4fv(pm.u("uVP"), false, s.vp)
        g.uniformMatrix4fv(pm.u("uSV"), false, s.sun)
        g.uniform3fv(pm.u("uSun"), Sun.dir)
        g.uniform3fv(pm.u("uEye"), s.eye)
        g.uniform2f(pm.u("uSize"), geo.w, geo.h)
        g.uniform1f(pm.u("uDark"), s.dark)
        g.uniform1f(pm.u("uSnow"), s.snow)
        g.uniform1f(pm.u("uWet"), s.wet)
        g.uniform1f(pm.u("uFog"), s.fog)
        g.uniform1f(pm.u("uSeason"), s.season)
        g.uniform1f(pm.u("uCl"), s.cloudy)
        g.uniform1f(pm.u("uT"), s.t % 600)
        g.uniform1f(pm.u("uFlash"), s.flash)
        for ((n, i) in listOf("uG" to 0, "uR" to 1, "uL" to 2, "uS" to 3)) g.uniform1i(pm.u(n), i)
        draw(ground, one, 2f)
        draw(solid, one, 0f)
        for (i in s.items) draw(model(i.key), i.m, 3f)
        for ((a, _) in at) if (a >= 0) g.disableVertexAttribArray(a)
        if (s.dotN > 0) dots(s, w, h)
    }

    /** Smoke and lights. */
    private fun dots(s: Snap, w: Int, h: Int) {
        if (dots.size < s.dotN * 66) dots = FloatArray(s.dotN * 132)
        val d = dots.asDynamic()
        var k = 0
        for (pass in 1 downTo 0) for (i in 0 until s.dotN) {
            val o = i * 9
            if (s.dots[o + 8].toInt() != pass) continue
            for (c in 0 until 6) {
                for (j in 0 until 3) d[k++] = s.dots[o + j]
                d[k++] = CORNERS[c * 2]
                d[k++] = CORNERS[c * 2 + 1]
                for (j in 3 until 9) d[k++] = s.dots[o + j]
            }
        }
        g.enable(g.BLEND)
        g.blendFunc(g.ONE, g.ONE_MINUS_SRC_ALPHA)
        g.depthMask(false)
        g.useProgram(pp.p)
        g.bindBuffer(g.ARRAY_BUFFER, dyn)
        g.bufferData(g.ARRAY_BUFFER, d.subarray(0, k), g.DYNAMIC_DRAW)
        g.uniformMatrix4fv(pp.u("uVP"), false, s.vp)
        val f = 1 / tan((s.cam?.fov ?: 42f) / 360.0 * PI)
        g.uniform3f(pp.u("uPx"), f * h / w, f, s.sprPx / f)
        for ((a, n, o) in dotAt) {
            g.enableVertexAttribArray(a)
            g.vertexAttribPointer(a, n, g.FLOAT, false, 44, o)
        }
        g.drawArrays(g.TRIANGLES, 0, k / 11)
        for ((a, _, _) in dotAt) g.disableVertexAttribArray(a)
        g.depthMask(true)
        g.disable(g.BLEND)
    }

    private companion object {
        val CORNERS = floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)
    }
}
