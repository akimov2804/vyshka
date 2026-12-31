package ru.akimov.podhod.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import ru.akimov.podhod.engine.*
import ru.akimov.podhod.view.Cam3
import ru.akimov.podhod.view.Cinema
import ru.akimov.podhod.view.Geo
import ru.akimov.podhod.view.Glass
import ru.akimov.podhod.view.Pen
import ru.akimov.podhod.view.Scene
import ru.akimov.podhod.view.Stage
import ru.akimov.podhod.view.Views

object Art {
    private val cache = HashMap<String, ImageBitmap>()

    fun get(ctx: Context, name: String): ImageBitmap =
        cache.getOrPut(name) {
            if ((name == "own" || name.startsWith("own_")) && World.own != null)
                OwnArt.paint(ctx, World.own!!, name)
            else
                ctx.assets.open("$name.webp").use { BitmapFactory.decodeStream(it).asImageBitmap() }
        }

    /** Чертёж поменялся: картинку рисуем заново. */
    fun forgetOwn() {
        cache.keys.filter { it.startsWith("own") }.toList().forEach { cache.remove(it) }
    }

    /** Фон аэродрома большой, держим в памяти только текущий. */
    fun keep(prefix: String) {
        cache.entries.removeAll { (k, v) ->
            v.width > 900 && k != prefix && !k.startsWith(prefix + "_")
        }
    }
}

private val SHADOW = ColorFilter.tint(Color(0xFF08101A), BlendMode.SrcIn)
private val tints = HashMap<Long, ColorFilter>()
private val DIM =
    ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                0.62f,
                0f,
                0f,
                0f,
                0f,
                0f,
                0.62f,
                0f,
                0f,
                0f,
                0f,
                0f,
                0.7f,
                0f,
                0f,
                0f,
                0f,
                0f,
                1f,
                0f,
            )
        )
    )

internal class ScreenPen(val tm: TextMeasurer, val ctx: Context) : Pen {
    lateinit var d: DrawScope
    var k = 1f
    var ox = 0f
    var oy = 0f
    private val texts = HashMap<String, TextLayoutResult>()
    /** Ширина поля, если карта лежит на боку; иначе ноль. Верх поля тогда слева. */
    var side = 0f
    override val turned
        get() = side > 0

    private var at: Offset? = null
    private var ax = 0f
    private var ay = 0f

    override fun pin(x: Float, y: Float, id: Int) {
        if (side > 0) {
            at = flat(x, y)
            ax = x
            ay = y
        }
    }

    override fun unpin() {
        at = null
    }

    private fun flat(x: Float, y: Float) =
        if (side > 0) Offset(ox + y * k, oy + (side - x) * k) else Offset(ox + x * k, oy + y * k)

    private fun p(x: Float, y: Float): Offset {
        val a = at
        return if (a != null) Offset(a.x + (x - ax) * k, a.y + (y - ay) * k) else flat(x, y)
    }

    private fun layout(s: String, size: Float, c: Long): TextLayoutResult {
        if (texts.size > 400) texts.clear()
        val px = (size * k).roundToInt()
        return texts.getOrPut("$s|$px|$c") {
            tm.measure(
                s,
                TextStyle(
                    color = Color(c),
                    fontSize = with(d) { px.toFloat().toSp() },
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
    ) {
        val im = Art.get(ctx, name)
        val o = p(x, y)
        val s = size * k
        d.withTransform({ rotate(if (side > 0) rot - 90 else rot, o) }) {
            drawImage(
                im,
                IntOffset.Zero,
                IntSize(im.width, im.height),
                IntOffset((o.x - s / 2).roundToInt(), (o.y - s / 2).roundToInt()),
                IntSize(s.roundToInt(), s.roundToInt()),
                alpha,
                colorFilter =
                    if (tint != 0L)
                        tints.getOrPut(tint) { ColorFilter.tint(Color(tint), BlendMode.SrcIn) }
                    else if (shadow) SHADOW else if (dim < 1f) DIM else null,
                filterQuality = FilterQuality.Medium,
            )
        }
    }

    override fun line(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        w: Float,
        c: Long,
        dash: Boolean,
    ) = d.drawLine(Color(c), p(x1, y1), p(x2, y2), w * k, StrokeCap.Round)

    override fun circle(x: Float, y: Float, r: Float, c: Long, stroke: Float) =
        d.drawCircle(
            Color(c),
            r * k,
            p(x, y),
            style =
                if (stroke > 0) Stroke(stroke * k) else androidx.compose.ui.graphics.drawscope.Fill,
        )

    override fun arc(x: Float, y: Float, r: Float, part: Float, w: Float, c: Long) =
        d.drawArc(
            Color(c),
            -90f,
            360f * part,
            false,
            p(x - r, y - r),
            Size(2 * r * k, 2 * r * k),
            style = Stroke(w * k),
        )

    override fun box(x: Float, y: Float, w: Float, h: Float, r: Float, c: Long, stroke: Float) =
        if (side > 0 && at == null)
            d.drawRoundRect(
                Color(c),
                p(x + w, y),
                Size(h * k, w * k),
                CornerRadius(r * k),
                style =
                    if (stroke > 0) Stroke(stroke * k)
                    else androidx.compose.ui.graphics.drawscope.Fill,
            )
        else
            d.drawRoundRect(
                Color(c),
                p(x, y),
                Size(w * k, h * k),
                CornerRadius(r * k),
                style =
                    if (stroke > 0) Stroke(stroke * k)
                    else androidx.compose.ui.graphics.drawscope.Fill,
            )

    override fun poly(p: FloatArray, c: Long) {
        val q = Path()
        for (i in p.indices step 2) {
            val o = p(p[i], p[i + 1])
            if (i == 0) q.moveTo(o.x, o.y) else q.lineTo(o.x, o.y)
        }
        q.close()
        d.drawPath(q, Color(c))
    }

    override fun text(s: String, x: Float, y: Float, size: Float, c: Long) {
        val l = layout(s, size, c)
        val o = p(x, y)
        d.drawText(l, topLeft = Offset(o.x - l.size.width / 2f, o.y - l.size.height / 2f))
    }

    override fun textW(s: String, size: Float) = layout(s, size, 0xFFFFFFFF).size.width / k
}

class Cam {
    var window by mutableStateOf(false)
    /** Объёмный вид: облёт или следом за выбранным бортом. */
    var chase by mutableStateOf<Int?>(null)
    val eye = Cam3()
    var side = 128f
    var rise = 15f
    var far = 2.2f
    /** Линия, которую ведёт палец. */
    var ink by mutableStateOf<List<V>>(emptyList())
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    var size = Size.Zero
    /** Стоим на вышке: куда смотрим и каким увеличением. */
    var tower by mutableStateOf(false)
    var glass by mutableStateOf(false)
    var yaw = -999f
    var tilt = 6f
    var fov = 60f
    /** Сидим в кабине борта, за которым следим. */
    var cab by mutableStateOf(false)
    var head = 0f
    var nod = 0f
    var nose = -999f
    /** Экран шире, чем выше: поле кладём набок. */
    val lying
        get() = size.width > size.height * 1.15f

    private fun fw(f: Field) = if (lying) f.h else f.w

    private fun fh(f: Field) = if (lying) f.w else f.h

    fun k(f: Field) = min(size.width / fw(f), size.height / fh(f)).toFloat() * zoom

    fun ox(f: Field) = (size.width - fw(f).toFloat() * k(f)) / 2 + pan.x

    fun oy(f: Field) = (size.height - fh(f).toFloat() * k(f)) / 2 + pan.y

    /** Точка поля под пальцем. */
    fun spot(f: Field, o: Offset): V {
        val k = k(f)
        val a = ((o.x - ox(f)) / k).toDouble()
        val b = ((o.y - oy(f)) / k).toDouble()
        return if (lying) V(f.w - b, a) else V(a, b)
    }

    fun fix(f: Field) {
        zoom = zoom.coerceIn(1f, 3f)
        val mx = max(0f, (fw(f).toFloat() * k(f) - size.width) / 2)
        val my = max(0f, (fh(f).toFloat() * k(f) - size.height) / 2)
        pan = Offset(pan.x.coerceIn(-mx, mx), pan.y.coerceIn(-my, my))
    }
}

/** Имя фона: аэропорт, этап стройки, время года. */
fun artName(sim: Sim, season: Int) =
    if (sim.airport.id == "own") "own" + (if (sim.wx == Wx.SNOW) "_s" else "")
    else
        sim.airport.art +
            when {
                sim.wx == Wx.SNOW || season == 3 || sim.airport.id == "sev" -> "_s"
                season == 1 -> "_a"
                season == 2 -> "_p"
                else -> ""
            }

fun nightName(sim: Sim, season: Int) =
    sim.airport.art +
        if (
            sim.airport.id != "own" && (sim.wx == Wx.SNOW || season == 3 || sim.airport.id == "sev")
        )
            "_ns"
        else "_n"

/** Картинка шире самого поля: по бокам и сверху видно, что за забором. */
private const val EDGE = 50f
private const val RIM = 30f
private val geos = HashMap<String, Geo>()

fun geoOf(ctx: Context, name: String): Geo? =
    if (name == "own") null
    else
        geos.getOrPut(name) {
            if (geos.size > 1) geos.clear()
            Geo(ctx.assets.open("$name.geo").use { it.readBytes().decodeToString() })
        }

/**
 * Аэродром во весь экран: касание — по самолёту или стоянке, два пальца — масштаб, линия от
 * выбранного борта — маршрут.
 */
@Composable
fun FieldView(
    sim: Sim,
    scene: Scene,
    tick: Int,
    sel: Int?,
    cam: Cam,
    mod: Modifier,
    onPlane: (Plane?) -> Unit,
    onStand: (Plane, Stand) -> Unit,
    onThing: (Int) -> Unit,
    onTrace: (Plane, List<V>) -> Unit = { _, _ -> },
    onExit: (Plane, Exit) -> Unit = { _, _ -> },
) {
    val ctx = LocalContext.current
    val tm = rememberTextMeasurer(0)
    val selNow by rememberUpdatedState(sel)
    val onP by rememberUpdatedState(onPlane)
    val onS by rememberUpdatedState(onStand)
    val onC by rememberUpdatedState(onThing)
    val onT by rememberUpdatedState(onTrace)
    val onE by rememberUpdatedState(onExit)
    val f = sim.field
    remember(sim) {
        scene.geo = geoOf(ctx, sim.airport.art)
        0
    }
    scene.refresh(sim.plane(sel))
    val geo = scene.geo
    if (cam.window && geo != null) {
        val pen = remember { SpacePen(tm) }
        val stage = remember(geo) { Stage(geo) }
        val flat = remember { ScreenPen(tm, ctx) }
        val gl = remember(geo) { GlField(ctx, sim.airport.art, geo) }
        LaunchedEffect(tick) { if (gl.broken) cam.window = false }
        remember(geo) {
            cam.eye.apply {
                tx = geo.w / 2
                tz = geo.h * 0.49f
                ty = 0f
                yaw = 0f
                pitch = 36f
                fov = 42f
                dist = 0f
            }
            0
        }
        Box(mod.clipToBounds()) {
            AndroidView({ gl }, Modifier.fillMaxSize())
            Canvas(
                Modifier.fillMaxSize().pointerInput(sim) {
                    val slop = 12.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var moved = false
                        var multi = false
                        var last = down.position
                        val e3 = cam.eye
                        while (true) {
                            val e = awaitPointerEvent()
                            val on = e.changes.filter { it.pressed }
                            if (on.isEmpty()) break
                            if (on.size > 1) multi = true
                            val pos = on[0].position
                            if ((pos - down.position).getDistance() > slop) moved = true
                            val looking = cam.tower && cam.chase == null
                            val inside = cam.cab && cam.chase != null
                            if (looking) {
                                if (multi)
                                    cam.fov =
                                        (cam.fov / e.calculateZoom()).coerceIn(9f, 72f).also {
                                            cam.glass = it < 24f
                                        }
                                else if (moved) {
                                    val q = cam.fov / size.height
                                    cam.yaw -= (pos.x - last.x) * q
                                    cam.tilt = (cam.tilt - (pos.y - last.y) * q).coerceIn(-20f, 40f)
                                }
                            } else if (inside) {
                                if (moved && !multi) {
                                    cam.head =
                                        (cam.head - (pos.x - last.x) * 0.08f).coerceIn(-75f, 75f)
                                    cam.nod =
                                        (cam.nod - (pos.y - last.y) * 0.05f).coerceIn(-18f, 25f)
                                }
                            } else if (multi) {
                                val z = e.calculateZoom()
                                val r = e.calculateRotation()
                                val pan = e.calculatePan()
                                if (cam.chase != null) {
                                    cam.far = (cam.far / z).coerceIn(1.1f, 7f)
                                    cam.side -= r
                                } else {
                                    e3.dist = (e3.dist / z).coerceIn(60f, 1000f)
                                    e3.yaw -= r
                                    e3.pitch = (e3.pitch + pan.y * 0.06f).coerceIn(8f, 80f)
                                }
                            } else if (moved) {
                                if (cam.chase != null) {
                                    cam.side += (pos.x - last.x) * 0.22f
                                    cam.rise =
                                        (cam.rise + (pos.y - last.y) * 0.1f).coerceIn(2f, 75f)
                                } else {
                                    val a = e3.ground(last.x, last.y)
                                    val b = e3.ground(pos.x, pos.y)
                                    if (
                                        a != null &&
                                            b != null &&
                                            hypot(a[0] - b[0], a[1] - b[1]) < 160
                                    ) {
                                        e3.tx = (e3.tx + a[0] - b[0]).coerceIn(-20f, geo.w + 20)
                                        e3.tz = (e3.tz + a[1] - b[1]).coerceIn(-20f, geo.h + 20)
                                    }
                                }
                            }
                            last = pos
                            e.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                        if (!moved && !multi) {
                            val s = sim.plane(selNow)
                            val b =
                                pen.rects.entries
                                    .lastOrNull { it.value.inflate(6f).contains(down.position) }
                                    ?.key
                            val g = e3.ground(down.position.x, down.position.y)
                            val x = s?.let { q -> g?.let { scene.hitExit(q, it[0], it[1], 16f) } }
                            val st =
                                if (s != null && g != null) scene.hitStand(s, g[0], g[1]) else null
                            if (s != null && x != null) onE(s, x)
                            else if (s != null && st != null && b != s.id) onS(s, st)
                            else if (b != null && b < 0) onC(b)
                            else if (b != null) onP(sim.plane(b))
                            else {
                                val near =
                                    sim.planes
                                        .mapNotNull { p ->
                                            e3.at(
                                                    p.p.x.toFloat(),
                                                    (p.lift * 75).toFloat() + 3,
                                                    p.p.y.toFloat(),
                                                )
                                                ?.let { q ->
                                                    p to
                                                        hypot(
                                                            q[0] - down.position.x,
                                                            q[1] - down.position.y,
                                                        )
                                                }
                                        }
                                        .filter { it.second < 30.dp.toPx() }
                                        .minByOrNull { it.second }
                                        ?.first
                                if (near != null) onP(near)
                                else {
                                    val th = g?.let { scene.hitThing(it[0], it[1]) }
                                    if (th != null) onC(th) else onP(null)
                                }
                            }
                        }
                    }
                }
            ) {
                tick.let {}
                val e = cam.eye
                if (e.dist < 1f)
                    e.dist =
                        if (size.width > size.height * 1.15f) {
                            e.yaw = 90f
                            430f
                        } else
                            (geo.w * 0.565f / (0.384f * size.width / size.height)).coerceIn(
                                420f,
                                860f,
                            )
                val c = sim.plane(cam.chase)
                if (cam.chase != null && c == null) {
                    cam.chase = null
                    cam.cab = false
                    e.fov = 42f
                    e.dist = 0f
                    e.ty = 0f
                    e.tx = geo.w / 2
                    e.tz = geo.h * 0.49f
                    e.yaw = 0f
                    e.pitch = 36f
                }
                val now = sim.time
                if (c != null && cam.cab && c.st != St.DONE) {
                    val dh = ((c.hdg.toFloat() - cam.nose + 540) % 360 + 360) % 360 - 180
                    cam.nose = if (cam.nose < -900) c.hdg.toFloat() else cam.nose + dh * 0.18f
                    Views.cabin(e, c, cam.nose, Views.pitch(c, now), cam.head, cam.nod)
                } else if (c == null && cam.tower) {
                    val s = sim.plane(sel)
                    if (cam.yaw < -900) {
                        val q = Views.aim(geo, geo.w / 2, 0f, geo.h / 2)
                        cam.yaw = q.first
                        cam.tilt = 8f
                    }
                    // За выбранным бортом голова поворачивается сама.
                    if (s != null && s.st != St.DONE) {
                        val q =
                            Views.aim(
                                geo,
                                s.p.x.toFloat(),
                                (s.lift * 75).toFloat() + 3,
                                s.p.y.toFloat(),
                            )
                        val dy = ((q.first - cam.yaw + 540) % 360 + 360) % 360 - 180
                        cam.yaw += dy * 0.12f
                        cam.tilt += (q.second - cam.tilt) * 0.12f
                    }
                    Views.tower(e, geo, cam.yaw, cam.tilt, cam.fov)
                } else if (c != null) {
                    e.fov = 42f
                    val y = (c.lift * 75).toFloat() + c.size.len.toFloat() * 0.1f
                    val q =
                        if (hypot(e.tx - c.p.x.toFloat(), e.tz - c.p.y.toFloat()) > 120) 1f
                        else 0.25f
                    e.tx += (c.p.x.toFloat() - e.tx) * q
                    e.tz += (c.p.y.toFloat() - e.tz) * q
                    e.ty += (y - e.ty) * q
                    val goal = c.hdg.toFloat() + cam.side
                    val dy = ((goal - e.yaw + 540) % 360 + 360) % 360 - 180
                    e.yaw += dy * 0.08f
                    e.pitch += (cam.rise - e.pitch) * 0.15f
                    e.dist += (c.size.len.toFloat() * cam.far - e.dist) * 0.12f
                }
                val inside = c != null && cam.cab
                val looking = c == null && cam.tower
                e.update(size.width, size.height)
                gl.show(stage.live(sim, scene, e, 0f, if (inside) c!!.id else -1))
                pen.d = this
                pen.cam = e
                pen.rects.clear()
                pen.up = 0f
                pen.kk = 14.dp.toPx() / 12.5f
                pen.edge = if (cam.chase == null) 44.dp.toPx() else 0f
                pen.fall(sim.wx, (System.nanoTime() / 1e9 % 1000).toFloat())
                if (inside || looking) {
                    val dp = 1.dp.toPx()
                    flat.d = this
                    flat.k = dp
                    flat.ox = 0f
                    flat.oy = 0f
                    val w = size.width / dp
                    val h = size.height / dp
                    val rain = sim.wx == Wx.RAIN || sim.wx == Wx.STORM
                    val t = (System.nanoTime() / 1e9 % 1000).toFloat()
                    if (looking && cam.glass) Glass.binoculars(flat, w, h)
                    else {
                        if (rain) Glass.drops(flat, w, h, t, scene.dark)
                        if (inside)
                            Glass.cabin(flat, w, h, c!!, sim, scene.dark, Views.pitch(c, now))
                        else Glass.tower(flat, w, h, cam.yaw, cam.tilt, cam.fov, sim, scene.dark)
                    }
                }
                scene.overlay(pen, sel, 1f, cam.chase == null, if (inside) c!!.id else -1)
            }
        }
        return
    }
    val pen = remember { ScreenPen(tm, ctx) }
    // День и ночь — две картинки: к вечеру и к утру одна проступает сквозь другую.
    val day =
        remember(sim) {
            Art.keep(sim.airport.art)
            Art.get(ctx, artName(sim, scene.season))
        }
    val dusk = remember(sim) { Art.get(ctx, nightName(sim, scene.season)) }
    Canvas(
        mod.background(
                if (scene.dark > 0.5f) Color(0xFF10201C)
                else if (artName(sim, scene.season).endsWith("_s")) Color(0xFFE9EDF1)
                else if (scene.season == 1) Color(0xFF858440)
                else if (scene.season == 2) Color(0xFF8C7F55) else Color(0xFF6F9A5A)
            )
            .clipToBounds()
            .pointerInput(sim) {
                val slop = 12.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var moved = false
                    var multi = false
                    fun at(o: Offset): V = cam.spot(f, o)
                    // Палец начал с выбранного рулящего борта: это маршрут, а не сдвиг карты.
                    val mine =
                        sim.plane(selNow)?.takeIf {
                            (it.st == St.TAXI_IN || it.st == St.TAXI_OUT) &&
                                it.ask == Ask.NONE &&
                                (it.p - at(down.position)).len() < 30.dp.toPx() / cam.k(f)
                        }
                    val ink = ArrayList<V>()
                    while (true) {
                        val e = awaitPointerEvent()
                        val on = e.changes.filter { it.pressed }
                        if (on.isEmpty()) break
                        if (on.size > 1) multi = true
                        if ((on[0].position - down.position).getDistance() > slop) moved = true
                        if (mine != null && !multi) {
                            if (moved) {
                                val v = at(on[0].position)
                                if (ink.isEmpty() || (ink.last() - v).len() > 5) {
                                    ink += v
                                    cam.ink = listOf(mine.p) + ink
                                }
                            }
                        } else if (multi || moved) {
                            val c = e.calculateCentroid(false)
                            if (c != Offset.Unspecified) {
                                val old = cam.zoom
                                if (multi) cam.zoom = (old * e.calculateZoom()).coerceIn(1f, 3f)
                                val r = cam.zoom / old
                                val mid = Offset(cam.size.width / 2, cam.size.height / 2)
                                cam.pan = (cam.pan - (c - mid)) * r + (c - mid) + e.calculatePan()
                                cam.fix(f)
                            }
                        }
                        e.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                    cam.ink = emptyList()
                    if (mine != null && moved && !multi && ink.size > 1) onT(mine, ink)
                    else if (!moved && !multi) {
                        val k = cam.k(f)
                        val v = at(down.position)
                        val x = v.x.toFloat()
                        val y = v.y.toFloat()
                        val s = sim.plane(selNow)
                        val ex = s?.let { scene.hitExit(it, x, y, 22.dp.toPx() / k) }
                        val st = s?.let { scene.hitStand(it, x, y) }
                        val car = scene.hitThing(x, y)
                        if (s != null && ex != null) onE(s, ex)
                        else if (car != null) onC(car)
                        else if (s != null && st != null) onS(s, st)
                        else onP(scene.hit(x, y, 26.dp.toPx() / k))
                    }
                }
            }
    ) {
        tick.let {}
        cam.size = size
        val k = cam.k(f)
        pen.d = this
        pen.k = k
        pen.ox = cam.ox(f)
        pen.oy = cam.oy(f)
        pen.side = if (cam.lying) f.w.toFloat() else 0f
        val ex = if (sim.airport.id == "own") 0f else EDGE
        val ey = if (sim.airport.id == "own") 0f else RIM
        // Набок картинка поворачивается вокруг левого нижнего угла поля.
        fun plain(bg: ImageBitmap, a: Float, x: Float, y: Float, s: DrawScope) =
            s.drawImage(
                bg,
                IntOffset.Zero,
                IntSize(bg.width, bg.height),
                IntOffset((x - ex * k).roundToInt(), (y - ey * k).roundToInt()),
                IntSize(((f.w + 2 * ex) * k).roundToInt(), ((f.h + 2 * ey) * k).roundToInt()),
                a,
                filterQuality = FilterQuality.Medium,
            )
        fun back(bg: ImageBitmap, a: Float) {
            if (cam.lying) {
                val y0 = pen.oy + f.w.toFloat() * k
                withTransform({ rotate(-90f, Offset(pen.ox, y0)) }) {
                    plain(bg, a, pen.ox, y0, this)
                }
            } else plain(bg, a, pen.ox, pen.oy, this)
        }
        val n = scene.dark
        if (n < 0.995f) back(day, 1f)
        if (n > 0.01f) back(dusk, n)
        // На закате и рассвете всё поле в тёплом свете.
        val warm = (n * (1 - n) * 4).coerceIn(0f, 1f)
        if (warm > 0.03f)
            drawRect(Color(0xFFFF8A3C), alpha = warm * 0.42f, blendMode = BlendMode.Softlight)
        // Подпись «Посадка» должна быть не мельче 14 dp при любом масштабе.
        scene.draw(pen, sel, (14.dp.toPx() / 12.5f / k).coerceIn(0.45f, 1.5f))
        val l = cam.ink
        for (i in 1 until l.size) pen.line(
            l[i - 1].x.toFloat(),
            l[i - 1].y.toFloat(),
            l[i].x.toFloat(),
            l[i].y.toFloat(),
            3.4f,
            0xFFFFE27A,
        )
    }
}

/** Запись: сверху по карте или объёмно. u — миг записи, auto — монтаж из трёх точек. */
@Composable
fun ReplayView(
    sim: Sim,
    scene: Scene,
    clip: Clip,
    u: Double,
    mod: Modifier,
    window: Boolean = false,
    auto: Boolean = false,
    grab: ((GlField) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val tm = rememberTextMeasurer(0)
    val geo = remember(sim) { geoOf(ctx, sim.airport.art).also { scene.geo = it } }
    if (window && geo != null) {
        val stage = remember(clip) { Stage(geo) }
        val gl = remember(clip) { GlField(ctx, sim.airport.art, geo) }
        val cam = remember(clip) { Cam3() }
        val turn = remember(clip) { floatArrayOf(0f, 24f, 4.2f) }
        LaunchedEffect(gl) { grab?.invoke(gl) }
        Box(mod.clipToBounds()) {
            AndroidView({ gl }, Modifier.fillMaxSize())
            Canvas(
                Modifier.fillMaxSize().pointerInput(clip) {
                    detectTransformGestures { _, pan, zoom, rot ->
                        turn[0] += pan.x * 0.2f - rot
                        turn[1] = (turn[1] + pan.y * 0.1f).coerceIn(3f, 80f)
                        turn[2] = (turn[2] / zoom).coerceIn(1.2f, 14f)
                    }
                }
            ) {
                scene.clock = u
                if (auto) Cinema.shoot(stage, clip, u, cam)
                else
                    stage.hero(clip, u)?.let { h ->
                        cam.tx = h[0]
                        cam.ty = h[2] + 2
                        cam.tz = h[1]
                        cam.yaw = turn[0]
                        cam.pitch = turn[1]
                        cam.dist = h[4] * turn[2]
                        cam.fov = 42f
                    }
                cam.update(size.width, size.height)
                gl.show(stage.film(clip, u, scene, cam, sim.wx, sim.snow))
                if (!auto) {
                    val pen = SpacePen(tm)
                    pen.d = this
                    pen.cam = cam
                    pen.kk = 14.dp.toPx() / 12.5f
                    clip.frames
                        .lastOrNull { it.t <= u }
                        ?.marks
                        ?.filter { it.id in clip.who }
                        ?.forEach { k ->
                            pen.up = k.lift * 75 + 12
                            val w = pen.textW(k.code, 11f) + 8
                            pen.pin(k.x, k.y, k.id)
                            pen.box(
                                k.x - w / 2,
                                k.y - 8,
                                w,
                                15f,
                                3f,
                                ru.akimov.podhod.view.Scene.RED,
                            )
                            pen.text(k.code, k.x, k.y - 0.5f, 11f, 0xFFFFFFFF)
                            pen.unpin()
                        }
                }
            }
        }
        return
    }
    val pen = remember { ScreenPen(tm, ctx) }
    val bg =
        remember(sim) {
            Art.get(
                ctx,
                if (scene.night) nightName(sim, scene.season) else artName(sim, scene.season),
            )
        }
    val f = sim.field
    Canvas(mod.clipToBounds()) {
        val k = min(size.width / f.w, size.height / f.h).toFloat()
        pen.d = this
        pen.k = k
        pen.ox = (size.width - f.w.toFloat() * k) / 2
        pen.oy = (size.height - f.h.toFloat() * k) / 2
        val ex = if (sim.airport.id == "own") 0f else EDGE
        val ey = if (sim.airport.id == "own") 0f else RIM
        drawImage(
            bg,
            IntOffset.Zero,
            IntSize(bg.width, bg.height),
            IntOffset((pen.ox - ex * k).roundToInt(), (pen.oy - ey * k).roundToInt()),
            IntSize(((f.w + 2 * ex) * k).roundToInt(), ((f.h + 2 * ey) * k).roundToInt()),
            filterQuality = FilterQuality.Medium,
        )
        clip.frames
            .lastOrNull { it.t <= u }
            ?.let {
                scene.replay(pen, it, clip.who, (14.dp.toPx() / 12.5f / k).coerceIn(0.45f, 1.5f))
            }
    }
}
