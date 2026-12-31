package ru.akimov.podhod.web

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import ru.akimov.podhod.engine.*
import ru.akimov.podhod.view.*
import ru.akimov.podhod.view.Scene

private val window: dynamic = js("window")
private val document: dynamic = js("document")

private fun el(id: String): dynamic = document.getElementById(id)

private fun text(id: String, s: String) {
    val e = el(id)
    if (e.textContent != s) e.textContent = s
}

private fun show(id: String, on: Boolean) {
    val e = el(id)
    if (e.hidden != !on) e.hidden = !on
}

private fun wrap180(a: Float) = ((a + 540) % 360 + 360) % 360 - 180

private enum class Mode { MENU, WATCH, PLAY, LESSON }

private enum class View { AROUND, FOLLOW, TOWER, CABIN }

private class Shift(val sim: Sim, val scene: Scene, val stage: Stage, val lesson: Tutorial?)

/** The page: loads an airport, runs the shift, draws a frame, passes clicks to the engine. */
private class App {
    val canvas = el("gl")
    val top = el("top")
    val d: dynamic = top.getContext("2d")
    val gl = Gl(canvas)
    val pen = SpacePen(d)
    val flat = FlatPen(d)
    val cam = Cam3()
    var mode = Mode.MENU
    var view = View.AROUND
    var run: Shift? = null
    var loading = 0
    var sel: Int? = null
    var chase: Int? = null
    var paused = false
    var fast = false
    var airport = "led"
    var light = Light.DAY
    var season = 0
    var last = 0.0
    var acc = 0.0
    var frames = 0
    var slow = 16.0
    var part = 1.0
    // Where each camera looks.
    var side = 128f
    var rise = 15f
    var far = 2.2f
    var yaw = -999f
    var tilt = 6f
    var fov = 60f
    var head = 0f
    var nod = 0f
    var nose = -999f
    var list: List<Order> = emptyList()
    var listKey = ""

    // ---------- Shift ----------
    fun start(m: Mode, id: String = airport) {
        val a = World.airport(id)
        val my = ++loading
        show("wait", true)
        val base = "data/${a.art}"
        fun image(src: String): dynamic {
            val im: dynamic = js("new Image()")
            im.src = src
            return im.decode().then { im }
        }
        val all: dynamic =
            arrayOf<dynamic>(
                window.fetch("$base.geo").then { r: dynamic -> r.text() },
                image("${base}_g.webp"),
                image("${base}_r.webp"),
                document.fonts.load("700 20px 'Roboto Condensed'", "Ая"),
            )
        js("Promise").all(all).then({ l: dynamic ->
            if (my == loading) {
                val geo = Geo(l[0].unsafeCast<String>())
                gl.load(geo, l[1], l[2])
                begin(m, a, geo)
                show("wait", false)
            }
        }, { e: dynamic ->
            console.error(e)
            text("waitText", say("Не удалось загрузить аэропорт", "Could not load the airport"))
        })
    }

    fun begin(m: Mode, a: Airport, geo: Geo) {
        val seed = window.Date.now().unsafeCast<Double>().toLong()
        // Snow falls on some winter days only, but it lies on the ground on all of them.
        val snow = if (season == 3 && seed % 3 == 0L) Wx.SNOW else null
        val lesson = m == Mode.LESSON
        val sim =
            when (m) {
                Mode.LESSON -> Sim(a, 1, 1e9, 7, events = false, tutorial = true, variant = 0, setup = Setup(full = true))
                Mode.PLAY -> Sim(a, max(1, a.maxDensity - 1), 360.0, seed, weather = snow, night = light != Light.DAY)
                else ->
                    Sim(
                        a, a.maxDensity, 1500.0, seed, events = false, weather = snow,
                        setup = Setup(calm = true), night = light != Light.DAY,
                    )
            }
        val scene = Scene(sim, if (lesson) Light.DAY else light)
        scene.season = if (lesson) 0 else season
        scene.geo = geo
        run = Shift(sim, scene, Stage(geo), if (lesson) Tutorial(sim) else null)
        mode = m
        sel = null
        chase = null
        paused = false
        fast = false
        acc = 0.0
        listKey = "?"
        // The first aircraft should not keep anyone waiting.
        if (m == Mode.MENU || m == Mode.WATCH) repeat(1800) { sim.step(0.05) }
        around(geo)
        shell()
    }

    fun around(geo: Geo) {
        view = View.AROUND
        chase = null
        cam.fov = 42f
        cam.tx = geo.w / 2
        cam.tz = geo.h * 0.49f
        cam.ty = 0f
        cam.pitch = 36f
        val wide = cam.pxW > cam.pxH * 1.15f
        cam.yaw = if (wide) 90f else 0f
        cam.dist = if (wide) 430f else (geo.w * 0.565f / (0.384f * cam.pxW / cam.pxH)).coerceIn(420f, 860f)
    }

    fun look(v: View) {
        val r = run ?: return
        val who = chase ?: sel ?: interesting(r.sim)
        when (v) {
            View.AROUND -> around(r.stage.geo)
            View.TOWER -> {
                view = v
                chase = null
                fov = 60f
                yaw = -999f
            }
            else ->
                if (who != null) {
                    view = v
                    chase = who
                    nose = -999f
                    head = 0f
                    nod = 0f
                }
        }
        shell()
    }

    fun interesting(sim: Sim) =
        (sim.planes
                .filter { it.st == St.FINAL && it.eta < 20 || it.st == St.ROLLOUT || it.st == St.TAKEOFF }
                .minByOrNull { if (it.st == St.FINAL) it.eta else 0.0 }
                ?: sim.planes.firstOrNull { it.st == St.TAXI_IN || it.st == St.TAXI_OUT || it.st == St.PUSH }
                ?: sim.planes.firstOrNull())
            ?.id

    // ---------- Frame ----------
    fun frame(now: Double) {
        window.requestAnimationFrame(::frame)
        val dt = ((now - last) / 1000).coerceIn(0.0, 0.1)
        slow += ((now - last).coerceAtMost(100.0) - slow) * 0.05
        last = now
        frames++
        // A weak graphics card gets a smaller picture instead of a slideshow.
        if (frames > 120 && slow > 30 && part > 0.5) {
            part -= 0.25
            frames = 0
            slow = 16.0
        }
        size()
        val r = run ?: return
        val sim = r.sim
        if (!paused && sim.dialog == null && r.lesson?.step?.pause != true) {
            acc += dt * if (fast) 3 else 1
            while (acc >= 0.02 && !sim.over && sim.dialog == null) {
                sim.step(0.02)
                acc -= 0.02
            }
        }
        if (sel != null && sim.plane(sel) == null) sel = null
        r.lesson?.let { if (!it.finished) it.update(sel) }
        draw(r)
        panels(r)
        if (sim.over && (mode == Mode.MENU || mode == Mode.WATCH)) start(mode)
        else if (sim.over || r.lesson?.finished == true) end(r)
    }

    fun size() {
        val k = min(window.devicePixelRatio.unsafeCast<Double>(), 2.0)
        val w = canvas.clientWidth.unsafeCast<Int>()
        val h = canvas.clientHeight.unsafeCast<Int>()
        fun fit(c: dynamic, q: Double) {
            val a = max(1, (w * q).roundToInt())
            val b = max(1, (h * q).roundToInt())
            if (c.width != a || c.height != b) {
                c.width = a
                c.height = b
            }
        }
        fit(canvas, k * part)
        fit(top, k)
    }

    fun dp() = (top.width.unsafeCast<Int>().toDouble() / max(1, top.clientWidth.unsafeCast<Int>())).toFloat()

    fun aim(r: Shift) {
        val sim = r.sim
        val geo = r.stage.geo
        val c = sim.plane(chase)
        if (chase != null && (c == null || c.st == St.DONE)) {
            chase = null
            // While watching, move on to the next aircraft.
            val next = if (mode == Mode.WATCH) interesting(sim) else null
            if (next != null) {
                chase = next
                nose = -999f
            } else {
                around(geo)
                shell()
            }
            return
        }
        if (mode == Mode.MENU) cam.yaw += 0.03f
        if (view == View.TOWER) {
            val s = sim.plane(sel)
            if (yaw < -900) {
                yaw = Views.aim(geo, geo.w / 2, 0f, geo.h / 2).first
                tilt = 8f
            }
            if (s != null && s.st != St.DONE) {
                val q = Views.aim(geo, s.p.x.toFloat(), (s.lift * 75).toFloat() + 3, s.p.y.toFloat())
                yaw += wrap180(q.first - yaw) * 0.12f
                tilt += (q.second - tilt) * 0.12f
            }
            Views.tower(cam, geo, yaw, tilt, fov)
        } else if (c != null && view == View.CABIN) {
            val h = c.hdg.toFloat()
            nose = if (nose < -900) h else nose + wrap180(h - nose) * 0.18f
            Views.cabin(cam, c, nose, Views.pitch(c, sim.time), head, nod)
        } else if (c != null) {
            cam.fov = 42f
            val len = c.size.len.toFloat()
            val x = c.p.x.toFloat()
            val z = c.p.y.toFloat()
            val q = if (hypot(cam.tx - x, cam.tz - z) > 120) 1f else 0.25f
            cam.tx += (x - cam.tx) * q
            cam.tz += (z - cam.tz) * q
            cam.ty += ((c.lift * 75).toFloat() + len * 0.1f - cam.ty) * q
            cam.yaw += wrap180(c.hdg.toFloat() + side - cam.yaw) * 0.08f
            cam.pitch += (rise - cam.pitch) * 0.15f
            cam.dist += (len * far - cam.dist) * 0.12f
        }
    }

    fun draw(r: Shift) {
        val sim = r.sim
        val scene = r.scene
        aim(r)
        val w = top.width.unsafeCast<Int>()
        val h = top.height.unsafeCast<Int>()
        val dp = dp()
        cam.update(w.toFloat(), h.toFloat())
        scene.refresh(sim.plane(sel))
        val inside = if (view == View.CABIN) sim.plane(chase) else null
        gl.frame(r.stage.live(sim, scene, cam, 0f, inside?.id ?: -1), canvas.width, canvas.height)
        d.clearRect(0, 0, w, h)
        val t = (last / 1000 % 1000).toFloat()
        pen.cam = cam
        pen.rects.clear()
        pen.up = 0f
        pen.kk = 14 * dp / 12.5f
        pen.edge = if (chase == null) 44 * dp else 0f
        pen.fall(sim.wx, t)
        if (inside != null || view == View.TOWER) {
            flat.k = dp
            val fw = w / dp
            val fh = h / dp
            if (view == View.TOWER && fov < 24) Glass.binoculars(flat, fw, fh)
            else {
                if (sim.wx == Wx.RAIN || sim.wx == Wx.STORM) Glass.drops(flat, fw, fh, t, scene.dark)
                if (inside != null) Glass.cabin(flat, fw, fh, inside, sim, scene.dark, Views.pitch(inside, sim.time))
                else Glass.tower(flat, fw, fh, yaw, tilt, fov, sim, scene.dark)
            }
        }
        if (mode != Mode.MENU) scene.overlay(pen, sel, 1f, chase == null, inside?.id ?: -1)
    }

    // ---------- Panels ----------
    fun shell() {
        document.body.className = mode.name.lowercase() + " " + view.name.lowercase()
        for (v in View.values()) el("view${v.name}").classList.toggle("on", v == view)
        el("pause").classList.toggle("on", paused)
        el("fast").classList.toggle("on", fast)
        show("end", false)
        for (a in js("Array.from(document.querySelectorAll('[data-airport]'))").unsafeCast<Array<dynamic>>())
            a.classList.toggle("on", a.dataset.airport == airport)
        for (a in js("Array.from(document.querySelectorAll('[data-light]'))").unsafeCast<Array<dynamic>>())
            a.classList.toggle("on", a.dataset.light == light.name)
        for (a in js("Array.from(document.querySelectorAll('[data-season]'))").unsafeCast<Array<dynamic>>())
            a.classList.toggle("on", a.dataset.season == season.toString())
    }

    fun panels(r: Shift) {
        if (mode == Mode.MENU || frames % 6 != 0) return
        val sim = r.sim
        val t = sim.time.toInt()
        pen.above = el("bar").getBoundingClientRect().bottom.unsafeCast<Double>().toFloat() * dp()
        pen.below = (top.clientHeight - el("bottom").getBoundingClientRect().top).unsafeCast<Double>().toFloat() * dp()
        text("name", tr(sim.airport.name))
        text(
            "score",
            (if (mode == Mode.PLAY) clock(max(0, sim.length.toInt() - t)) + "   " else "") +
                "↓ ${sim.rep.landed}   ↑ ${sim.rep.departed}",
        )
        text("log", sim.log.takeLast(3).joinToString("\n") { it.text })
        // Urgent buttons over the field.
        val a = sim.plane(sel)
        val now = ArrayList<Order>()
        if (mode == Mode.PLAY) {
            if (sim.windTurned && !sim.windDone)
                now += Order(say("Ветер сменился: перейти на полосу ", "The wind has turned: change to runway ") + sim.newRunway, "warn", true) { sim.turnField() }
            for (q in sim.x.acts().take(2)) now += Order(q.text, if (q.hot) "warn" else "main", true) { q.go() }
        }
        val urgent = now.size
        if (a != null && mode != Mode.WATCH) now += orders(sim, r.scene, a) { sel = it }
        list = now
        val why = if (a != null && a.ask != Ask.NONE) Coach.block(sim, a) else null
        text("who", if (a == null) "" else "${a.code}, ${a.type.name}" + if (why != null) ". $why" else "")
        show("orders", now.isNotEmpty() || a != null)
        val key = now.joinToString("|") { it.text + it.color } + urgent
        if (key != listKey) {
            listKey = key
            val box = el("buttons")
            box.replaceChildren()
            now.forEachIndexed { i, o ->
                val b = document.createElement("button")
                b.textContent = tr(o.text)
                b.className = o.color
                b.dataset.i = i
                box.appendChild(b)
            }
        }
        r.lesson?.let {
            show("tip", !it.finished)
            if (!it.finished) {
                text("tipText", it.step.text)
                show("tipNext", it.step.next)
            }
        } ?: show("tip", false)
        dialog(sim)
    }

    private var talk: Node? = null

    fun dialog(sim: Sim) {
        val q = sim.dialog
        show("talk", q != null)
        if (q == null || q.node === talk) {
            if (q == null) talk = null
            return
        }
        talk = q.node
        text("talkFrom", q.from(sim))
        text("talkText", q.text(sim))
        val box = el("talkButtons")
        box.replaceChildren()
        q.node.choices.forEachIndexed { i, c ->
            val b = document.createElement("button")
            b.textContent = q.option(c, sim)
            b.onclick = { q.choose(i, sim) }
            box.appendChild(b)
        }
    }

    fun clock(s: Int) = "${s / 60}:${(s % 60).toString().padStart(2, '0')}"

    var ended: Shift? = null

    fun end(r: Shift) {
        if (ended === r) return
        ended = r
        val p = r.sim.rep
        text("endTitle", if (r.lesson != null) say("Вышка твоя", "The tower is yours") else tr(p.grade))
        text(
            "endText",
            if (r.lesson != null) say("Обучение пройдено. Попробуй настоящую смену.", "That is all. Now try a real shift.")
            else
                say("Оценка", "Score") + " ${p.score}. " + say("Сели", "Landed") + " ${p.landed}, " +
                    say("вылетели", "departed") + " ${p.departed}." +
                    (if (english) "" else p.notes.takeLast(4).joinToString("") { "\n$it" }),
        )
        show("talk", false)
        show("end", true)
    }

    fun press(i: Int) {
        val o = list.getOrNull(i) ?: return
        val old = sel
        o.go()
        if (!o.keep && sel == old) sel = null
        listKey = ""
    }

    // ---------- Mouse and fingers ----------
    fun tap(x: Float, y: Float) {
        val r = run ?: return
        val sim = r.sim
        val scene = r.scene
        val dp = dp()
        val s = sim.plane(sel)
        val hit = pen.rects.entries.lastOrNull { it.value.has(x, y, 6f) }?.key
        val g = cam.ground(x, y)
        val exit = s?.let { q -> g?.let { scene.hitExit(q, it[0], it[1], 16f) } }
        val stand = if (s != null && g != null) scene.hitStand(s, g[0], g[1]) else null
        if (mode != Mode.WATCH) {
            if (s != null && exit != null) {
                sim.z.pick(s, exit)
                sel = null
                return
            }
            if (s != null && stand != null && hit != s.id) {
                sim.setStand(s, stand)
                sel = null
                return
            }
            if (hit != null && hit < 0) return thing(sim, hit)
        }
        val near =
            sim.plane(hit)
                ?: sim.planes
                    .mapNotNull { p ->
                        cam.at(p.p.x.toFloat(), (p.lift * 75).toFloat() + 3, p.p.y.toFloat())
                            ?.let { q -> p to hypot(q[0] - x, q[1] - y) }
                    }
                    .filter { it.second < 30 * dp }
                    .minByOrNull { it.second }
                    ?.first
        if (near != null) plane(sim, near)
        else {
            val th = g?.let { scene.hitThing(it[0], it[1]) }
            if (th != null && mode != Mode.WATCH) thing(sim, th) else sel = null
        }
    }

    fun thing(sim: Sim, id: Int) {
        val c = sim.cars.firstOrNull { it.id == id }
        if (c != null) sim.allow(c) else sim.x.tap(id)
    }

    /** A request is granted at once, only a stand has to be chosen. */
    fun plane(sim: Sim, a: Plane) {
        if (mode == Mode.WATCH) {
            sel = a.id
            chase = a.id
            nose = -999f
            if (view != View.CABIN) view = View.FOLLOW
            shell()
        } else if (a.ask == Ask.NONE || a.ask == Ask.STAND) sel = if (sel == a.id) null else a.id
        else sel = if (sim.act(a)) null else a.id
    }

    fun drag(ax: Float, ay: Float, bx: Float, by: Float, turn: Boolean) {
        val dx = (bx - ax) / dp()
        val dy = (by - ay) / dp()
        val geo = run?.stage?.geo ?: return
        when (view) {
            View.TOWER -> {
                val q = fov / top.clientHeight.unsafeCast<Int>()
                yaw -= dx * q
                tilt = (tilt - dy * q).coerceIn(-20f, 40f)
                sel = null
            }
            View.CABIN -> {
                head = (head - dx * 0.15f).coerceIn(-75f, 75f)
                nod = (nod - dy * 0.1f).coerceIn(-18f, 25f)
            }
            View.FOLLOW -> {
                side += dx * 0.3f
                rise = (rise + dy * 0.15f).coerceIn(2f, 75f)
            }
            View.AROUND ->
                if (turn) {
                    cam.yaw += dx * 0.3f
                    cam.pitch = (cam.pitch + dy * 0.2f).coerceIn(8f, 80f)
                } else {
                    val a = cam.ground(ax, ay)
                    val b = cam.ground(bx, by)
                    if (a != null && b != null && hypot(a[0] - b[0], a[1] - b[1]) < 160) {
                        cam.tx = (cam.tx + a[0] - b[0]).coerceIn(-20f, geo.w + 20)
                        cam.tz = (cam.tz + a[1] - b[1]).coerceIn(-20f, geo.h + 20)
                    }
                }
        }
    }

    fun zoom(k: Float) {
        when (view) {
            View.TOWER -> fov = (fov / k).coerceIn(9f, 72f)
            View.FOLLOW -> far = (far / k).coerceIn(1.1f, 7f)
            View.AROUND -> cam.dist = (cam.dist / k).coerceIn(60f, 1000f)
            View.CABIN -> {}
        }
    }

    fun listen() {
        val on = LinkedHashMap<Int, FloatArray>()
        var moved = false
        var turn = false
        var sx = 0f
        var sy = 0f
        fun at(e: dynamic): FloatArray {
            val q = dp()
            return floatArrayOf(e.offsetX.unsafeCast<Double>().toFloat() * q, e.offsetY.unsafeCast<Double>().toFloat() * q)
        }
        top.addEventListener("contextmenu") { e: dynamic -> e.preventDefault() }
        top.addEventListener("pointerdown") { e: dynamic ->
            top.setPointerCapture(e.pointerId)
            val p = at(e)
            if (on.isEmpty()) {
                moved = false
                sx = p[0]
                sy = p[1]
            } else moved = true
            turn = e.button == 2 || e.shiftKey == true
            on[e.pointerId.unsafeCast<Int>()] = p
        }
        top.addEventListener("pointermove") { e: dynamic ->
            val id = e.pointerId.unsafeCast<Int>()
            val a = on[id]
            if (a != null && mode != Mode.MENU) {
                val b = at(e)
                if (hypot(b[0] - sx, b[1] - sy) > 6 * dp()) moved = true
                if (on.size > 1) {
                    val o = on.entries.first { it.key != id }.value
                    val old = hypot(a[0] - o[0], a[1] - o[1])
                    val new = hypot(b[0] - o[0], b[1] - o[1])
                    if (old > 1) zoom(new / old)
                    drag(a[0], a[1], (a[0] + b[0]) / 2, (a[1] + b[1]) / 2, true)
                } else if (moved) drag(a[0], a[1], b[0], b[1], turn)
                on[id] = b
            }
        }
        fun up(e: dynamic, cancel: Boolean) {
            val p = on.remove(e.pointerId.unsafeCast<Int>())
            if (p != null && !moved && !cancel && !turn && mode != Mode.MENU) tap(p[0], p[1])
        }
        top.addEventListener("pointerup") { e: dynamic -> up(e, false) }
        top.addEventListener("pointercancel") { e: dynamic -> up(e, true) }
        top.addEventListener("wheel", { e: dynamic ->
            e.preventDefault()
            if (mode != Mode.MENU) zoom(if (e.deltaY.unsafeCast<Double>() < 0) 1.12f else 1 / 1.12f)
        }, js("({passive:false})"))
        document.addEventListener("click") { e: dynamic ->
            val b = e.target.closest("button")
            if (b != null) click(b)
        }
        document.addEventListener("keydown") { e: dynamic ->
            if (mode != Mode.MENU)
                when (e.key.unsafeCast<String>()) {
                    " " -> {
                        e.preventDefault()
                        click(el("pause"))
                    }
                    "Escape" -> if (sel != null) sel = null else menu()
                    "1" -> look(View.AROUND)
                    "2" -> look(View.FOLLOW)
                    "3" -> look(View.TOWER)
                    "4" -> look(View.CABIN)
                }
        }
    }

    fun menu() = start(Mode.MENU)

    fun click(b: dynamic) {
        b.blur()
        val data = b.dataset
        val id = b.id.unsafeCast<String>()
        if (data.i != null) press(data.i.unsafeCast<String>().toInt())
        else if (data.airport != null) {
            airport = data.airport
            start(Mode.MENU)
        } else if (data.light != null) {
            light = Light.valueOf(data.light)
            start(Mode.MENU)
        } else if (data.season != null) {
            season = data.season.unsafeCast<String>().toInt()
            start(Mode.MENU)
        } else if (id.startsWith("view")) look(View.valueOf(id.drop(4)))
        else
            when (id) {
                "play" -> start(Mode.PLAY)
                "watch" -> start(Mode.WATCH)
                "learn" -> start(Mode.LESSON, "oms")
                "again" -> start(Mode.PLAY)
                "home" -> menu()
                "pause" -> {
                    paused = !paused
                    shell()
                }
                "fast" -> {
                    fast = !fast
                    shell()
                }
                "tipNext" -> run?.lesson?.advance()
                "lang" -> {
                    english = !english
                    words()
                    listKey = "?"
                }
            }
    }

    fun words() {
        document.documentElement.lang = if (english) "en" else "ru"
        for (e in js("Array.from(document.querySelectorAll('[data-en]'))").unsafeCast<Array<dynamic>>()) {
            if (e.dataset.ru == null) e.dataset.ru = e.textContent
            e.textContent = if (english) e.dataset.en else e.dataset.ru
        }
        try {
            window.localStorage.setItem("lang", if (english) "en" else "ru")
        } catch (_: Throwable) {}
    }

    fun open() {
        val box = el("airports")
        for (a in World.airports) {
            val b = document.createElement("button")
            b.textContent = a.name
            b.dataset.ru = a.name
            english = true
            b.dataset.en = tr(a.name)
            english = false
            b.dataset.airport = a.id
            box.appendChild(b)
        }
        val saved = try { window.localStorage.getItem("lang") } catch (_: Throwable) { null }
        english = (saved ?: if (window.navigator.language.startsWith("ru")) "ru" else "en") == "en"
        words()
        listen()
        size()
        start(Mode.MENU)
        window.requestAnimationFrame(::frame)
    }
}

fun main() {
    try {
        val app = App()
        window.vyshka = app
        app.open()
    } catch (e: Throwable) {
        console.error(e)
        text("waitText", "Нужен браузер с WebGL 2 / This page needs WebGL 2")
    }
}
