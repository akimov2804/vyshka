package ru.akimov.podhod.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import ru.akimov.podhod.Audio
import ru.akimov.podhod.Buzz
import ru.akimov.podhod.Ear
import ru.akimov.podhod.engine.*
import ru.akimov.podhod.view.Scene

@Composable
fun ShiftScreen(
    sim: Sim,
    light: Light,
    audio: Audio,
    ear: Ear,
    background: Int,
    tutorial: Tutorial?,
    task: Task?,
    paint: Pair<Long, Long>,
    window: Boolean,
    duo: Boolean,
    career: Career,
    saved: () -> Unit,
    season: Int,
    ghost: Pair<Int, List<Int>>?,
    solo: Solo?,
    onWindow: (Boolean) -> Unit,
    keep: ((Sim) -> Unit)? = null,
    back: Boolean = false,
    onRewind: ((Double) -> Unit)? = null,
    later: () -> Unit = {},
    onEnd: () -> Unit,
    onQuit: () -> Unit,
) {
    var tick by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(back) }
    var fast by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf<Int?>(null) }
    var showLog by remember { mutableStateOf(false) }
    var tape by remember { mutableStateOf(false) }
    var up by remember { mutableStateOf(sim.k.sky && !sim.u.runway && sim.setup.start) }
    var hall by remember { mutableStateOf(false) }
    var quit by remember { mutableStateOf(false) }
    var leave by remember { mutableStateOf(false) }
    var signs by remember { mutableStateOf(false) }
    var hints by remember { mutableStateOf(career.hints) }
    val cam = remember { Cam().also { it.window = window && !duo } }
    var heard by remember { mutableStateOf("") }
    var heardAt by remember { mutableLongStateOf(0L) }
    var hears by remember { mutableStateOf(false) }
    var brief by remember {
        mutableStateOf(sim.has(Rule.BRIEF) && tutorial == null && !back || task != null)
    }
    var board by remember { mutableStateOf(false) }
    val scene =
        remember(sim) {
            Scene(sim, light).also {
                it.paint = paint
                it.season = season
            }
        }
    var post by remember { mutableIntStateOf(if (solo == null) 1 else 0) }
    var whyAt by remember { mutableDoubleStateOf(-99.0) }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = false
            ear.stop()
            audio.mute(false)
            audio.hush()
            audio.calm()
        }
    }
    val bg0 = remember { background }
    LaunchedEffect(background) {
        if (background != bg0) {
            paused = true
            if (!sim.over) keep?.invoke(sim)
        }
    }
    val noise = remember(sim) { ru.akimov.podhod.Noise(audio, sim) }

    LaunchedEffect(sim) {
        var last = withFrameNanos { it }
        var acc = 0.0
        var alerts = sim.newAlert + (solo?.app?.alert ?: 0)
        var talk: Dialog? = null
        var node: Node? = null
        var kept = 0
        var lesson = -1
        var heardApp = -1.0
        var line: Line? = sim.log.lastOrNull()
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1e9).coerceIn(0.0, 0.1)
            last = now
            val hold =
                paused ||
                    quit ||
                    showLog ||
                    tape ||
                    brief ||
                    sim.dialog != null ||
                    tutorial?.step?.pause == true
            if (!hold) {
                acc += dt * (if (sim.u.slow) 0.16 else if (fast) 2.0 else 1.0)
                while (acc >= 0.02 && !sim.over && sim.dialog == null) {
                    sim.step(Replay.TICK)
                    solo?.app?.step(0.02)
                    acc -= 0.02
                }
            }
            tick++
            if (keep != null && !sim.over && sim.ink.steps - kept > 100) {
                kept = sim.ink.steps
                keep(sim)
            }
            if (sel != null && sim.plane(sel) == null) sel = null
            if (tutorial != null && !tutorial.finished) tutorial.update(sel)
            if (sim.newAlert + (solo?.app?.alert ?: 0) != alerts) {
                alerts = sim.newAlert + (solo?.app?.alert ?: 0)
                audio.alert()
                Buzz.alarm()
            }
            // Всё новое в эфире читаем по порядку.
            val at = sim.log.indexOfLast { it === line }
            for (k in
                (if (at < 0 && line != null) sim.log.size - 1 else at + 1).coerceAtLeast(0) until
                    sim.log.size) {
                val l = sim.log[k]
                audio.line(
                    l.who,
                    l.from,
                    l.text,
                    "МЭЙДЭЙ" in l.text,
                    l.who == Who.PILOT &&
                        sim.readbacks.any { b ->
                            b.wrong && !b.closed && b.heard.substringBeforeLast(",") in l.text
                        },
                    l.who == Who.PILOT && sim.readbacks.any { b -> !b.wrong && b.heard in l.text },
                )
            }
            line = sim.log.lastOrNull()
            solo?.app?.let { g ->
                for ((q, t) in g.log.filter { it.first > heardApp }) {
                    heardApp = q
                    if (t.startsWith("Вы: ")) audio.line(Who.ATC, "", t.substring(4))
                    else audio.line(Who.PILOT, t.substringBefore(":"), t.substringAfter(": "))
                }
            }
            audio.fast = fast
            noise.step(
                if (cam.window) cam.eye else null,
                if (cam.window) sim.plane(cam.chase) else null,
                hold && sim.dialog == null,
                scene.dark,
            )
            sim.dialog?.let { d ->
                if (d.node !== node) {
                    node = d.node
                    val t = d.text(sim)
                    if (sim.log.takeLast(3).none { it.text == t })
                        audio.line(
                            if (d.node.from == "{cs}") Who.PILOT else Who.INFO,
                            d.ac.call,
                            t,
                            true,
                        )
                }
            }
            if (tutorial != null && !tutorial.finished && tutorial.i != lesson) {
                lesson = tutorial.i
                audio.tell(tutorial.step.text)
            }
            if (sim.dialog !== talk) {
                talk = sim.dialog
                if (talk != null) {
                    audio.call()
                    Buzz.call()
                    fast = false
                }
            }
            if (sim.over || tutorial?.finished == true || task != null && task.check(sim) != 0) {
                onEnd()
                break
            }
        }
    }
    BackHandler {
        if (tape) tape = false
        else if (hall) hall = false
        else if (signs) signs = false
        else if (leave) leave = false
        else if (board) board = false
        else if (showLog) showLog = false else if (sel != null) sel = null else quit = !quit
    }

    fun go(a: Plane) {
        if (sim.ink.cmd("act", a.id)) Buzz.tap() else Buzz.no()
    }
    val t = tick
    Box(Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val bar: @Composable () -> Unit = {
            Column {
                TopBar(
                    sim,
                    t,
                    paused,
                    fast,
                    tutorial != null,
                    task,
                    ghost,
                    { paused = !paused },
                    { fast = !fast },
                    { quit = true },
                )
                // Риск: полоска растёт от ошибок и медленно спадает.
                if (sim.u.risky) {
                    t.let {}
                    val q = (sim.u.risk / 100).toFloat()
                    Box(
                        Modifier.fillMaxWidth().height(5.dp).background(C.raised).semantics {
                            contentDescription = "Риск ${sim.u.risk.toInt()} из 100"
                        }
                    ) {
                        Box(
                            Modifier.fillMaxHeight()
                                .fillMaxWidth(q.coerceIn(0.01f, 1f))
                                .background(
                                    if (q > 0.66f) C.loss else if (q > 0.33f) C.warn else C.good
                                )
                        )
                    }
                }
                // Небо и поле: две карты одной смены, число — сколько бортов там ждут ответа.
                if (sim.k.sky) {
                    t.let {}
                    val a =
                        sim.planes.count { it.ask == Ask.AIRWAY && sim.u.mine(it) } +
                            sim.k.outs.count { it.asks }
                    val b =
                        sim.planes.count {
                            it.ask != Ask.NONE && it.ask != Ask.AIRWAY && sim.u.mine(it)
                        }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Btn(
                            "Поле" + if (b > 0) ", ждут $b" else "",
                            Modifier.weight(1f),
                            h = 38.dp,
                            size = 15.sp,
                            color = if (!up) C.pick else if (b > 0) C.warn else null,
                        ) {
                            up = false
                        }
                        Btn(
                            "Небо" + if (a > 0) ", ждут $a" else "",
                            Modifier.weight(1f),
                            h = 38.dp,
                            size = 15.sp,
                            color = if (up) C.pick else if (a > 0) C.warn else null,
                        ) {
                            up = true
                        }
                    }
                }
                if (solo != null) {
                    t.let {}
                    val (a, b) = solo.calls()
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Btn(
                            "Подход" + if (a > 0) ", ждут $a" else "",
                            Modifier.weight(1f),
                            h = 42.dp,
                            size = 15.sp,
                            color = if (post == 0) C.pick else if (a > 0) C.warn else null,
                        ) {
                            post = 0
                            sel = null
                        }
                        Btn(
                            "Старт" + if (b > 0) ", ждут $b" else "",
                            Modifier.weight(1f),
                            h = 42.dp,
                            size = 15.sp,
                            color = if (post == 1) C.pick else if (b > 0) C.warn else null,
                        ) {
                            post = 1
                            sel = null
                        }
                    }
                }
            }
        }
        // Срочные кнопки: под одну руку они внизу, на лежащем телефоне — поверх карты.
        val acts: @Composable () -> Unit = {
            Column {
                t.let {}
                if (sim.windTurned && !sim.windDone && !sim.setup.tower)
                    Btn(
                        "Ветер сменился. Перейти на полосу ${sim.newRunway}",
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 6.dp),
                        color = C.warn,
                        icon = Ic.cross,
                    ) {
                        sim.ink.cmd("turn")
                        sel = null
                    }
                // Своя строка, чтобы кнопки не закрывали поле.
                val lamps =
                    sim.has(Rule.STOPBAR) && tutorial == null && !sim.setup.tower && !sim.setup.calm
                if (lamps)
                    Btn(
                        if (sim.y.bars) "Огни у полосы горят: погасить"
                        else "Огни у полосы погашены: зажечь",
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 6.dp),
                        h = 38.dp,
                        size = 14.sp,
                        icon = Ic.lamp,
                        color = if (sim.y.bars) C.loss else null,
                    ) {
                        sim.ink.cmd("flip")
                        Buzz.tap()
                    }
                // Со стажёром строка есть всегда, чтобы карта не прыгала под пальцем.
                if (sim.setup.trainee && sim.x.acts().isEmpty())
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(top = 2.dp)
                            .height(44.dp)
                            .background(C.panel),
                        Alignment.Center,
                    ) {
                        T("Аня слушает эфир", 14.sp, C.dim)
                    }
                for ((qi, q) in sim.x.acts().take(2).withIndex()) Btn(
                    q.text,
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 6.dp),
                    color = if (q.hot) C.warn else C.main,
                    h = 46.dp,
                    size = 15.sp,
                ) {
                    Buzz.tap()
                    val now = sim.x.acts()
                    val n =
                        now.indexOfFirst {
                            it.text.substringBefore(',') == q.text.substringBefore(',') &&
                                it.hot == q.hot
                        }
                    sim.ink.cmd("btn", if (now.getOrNull(qi)?.text == q.text || n < 0) qi else n)
                }
            }
        }
        val top: @Composable () -> Unit = {
            Column {
                bar()
                acts()
            }
        }
        val left = career.hand == 2
        val map: @Composable (Modifier) -> Unit = { mod ->
            if (hall) HallView(sim, scene, t, mod) { hall = false }
            else if (up)
                SkyView(
                    sim,
                    scene,
                    t,
                    sel,
                    mod,
                    { id ->
                        val p = sim.plane(id)
                        if (p != null && !sim.u.mine(p)) {
                            Buzz.no()
                            sim.say(Who.INFO, "", sim.u.where(p))
                        } else {
                            sel = id
                            Buzz.tap()
                        }
                    },
                ) { id ->
                    if (sim.ink.cmd("out", id)) Buzz.tap()
                }
            else
                BoxWithConstraints(mod) {
                    val low = maxHeight < 380.dp
                    FieldView(
                        sim,
                        scene,
                        t,
                        sel,
                        cam,
                        Modifier.fillMaxSize(),
                        { a ->
                            // Просьбу выполняем сразу, а стоянку сначала предлагаем выбрать.
                            if (a == null) sel = null
                            else if (!sim.u.mine(a)) {
                                sel = null
                                Buzz.no()
                                sim.say(Who.INFO, "", sim.u.where(a))
                            } else if (
                                a.ask == Ask.NONE || a.ask == Ask.STAND || a.ask == Ask.AIRWAY
                            )
                                sel = if (sel == a.id) null else a.id
                            else {
                                // Полоса занята, но есть другие команды: показываем их.
                                // С предварительного два пути, исполнительный или взлёт с ходу;
                                // занятая полоса тоже требует выбора.
                                val ok =
                                    if (
                                        a.ask == Ask.TAKEOFF &&
                                            sim.has(Rule.LINEUP) &&
                                            a.st == St.TAXI_OUT &&
                                            (sim.u.full || sim.busy(sim.field.dep, a)) ||
                                            a.ask == Ask.LAND && sim.u.shut(a) != null
                                    )
                                        false
                                    else
                                        sim.ink.cmd("act", a.id).also {
                                            if (it) Buzz.tap() else Buzz.no()
                                        }
                                sel = if (ok) null else a.id
                            }
                        },
                        { a, s ->
                            sim.ink.cmd("stand", a.id, s.id)
                            Buzz.tap()
                            sel = null
                        },
                        { id ->
                            Buzz.tap()
                            val c = sim.cars.firstOrNull { it.id == id }
                            if (c != null) sim.ink.cmd("car", id) else sim.ink.cmd("tap", id)
                        },
                        { a, pts ->
                            if (
                                !sim.ink.cmd(
                                    "trace",
                                    a.id,
                                    pts.joinToString(";") { "${it.x},${it.y}" },
                                )
                            ) {
                                Buzz.no()
                                sim.say(
                                    Who.INFO,
                                    "",
                                    "Так не проехать: ведите по рулёжкам до конца пути.",
                                )
                            } else {
                                Buzz.tap()
                                sel = null
                            }
                        },
                        { a, e ->
                            Buzz.tap()
                            sim.ink.cmd(
                                "exit",
                                a.id,
                                "${sim.z.exits(a).indexOfFirst { it.first === e }}",
                            )
                            sel = null
                        },
                    )
                    if (!sim.setup.calm && !sim.airport.retro || sim.windAt < 1e9)
                        WindRose(sim, t, Modifier.align(Alignment.TopStart).padding(8.dp))
                    val fr = sim.z.fresh
                    if (
                        fr != null &&
                            tutorial == null &&
                            sim.time - sim.z.freshAt < 9 &&
                            whyAt != sim.z.freshAt
                    )
                        Row(
                            Modifier.align(Alignment.TopCenter)
                                .padding(start = 8.dp, end = 8.dp, top = 62.dp)
                                .fillMaxWidth()
                                .background(Color(0xF00E161D), R14)
                                .clickable { whyAt = sim.z.freshAt }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(Ic.warn, 20.dp, C.warn)
                            T(
                                fr.text,
                                14.sp,
                                lines = 4,
                                mod = Modifier.padding(start = 8.dp).weight(1f),
                            )
                            Icon(Ic.x, 18.dp, C.dim)
                        }
                    if (tutorial == null)
                        Column(
                            Modifier.align(if (left) Alignment.BottomStart else Alignment.BottomEnd)
                                .padding(
                                    start = 8.dp,
                                    end = 8.dp,
                                    bottom = if (low) 8.dp else 46.dp,
                                ),
                            horizontalAlignment = if (left) Alignment.Start else Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (hears || System.currentTimeMillis() - heardAt < 4000)
                                T(
                                    if (hears) "Слушаю…" else heard,
                                    14.sp,
                                    C.text,
                                    bold = true,
                                    lines = 2,
                                    mod =
                                        Modifier.widthIn(max = 230.dp)
                                            .background(Color(0xE60E161D), R14)
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            val bs = ArrayList<@Composable () -> Unit>()
                            if (cam.window) {
                                val who =
                                    cam.chase
                                        ?: sel
                                        ?: sim.planes
                                            .filter {
                                                it.st == St.FINAL && it.eta < 20 ||
                                                    it.st == St.ROLLOUT ||
                                                    it.st == St.TAKEOFF
                                            }
                                            .minByOrNull { if (it.st == St.FINAL) it.eta else 0.0 }
                                            ?.id
                                if (cam.chase != null) {
                                    val on = sim.plane(cam.chase)
                                    if (cam.cab)
                                        bs += { MapBtn(Ic.plane, "Снаружи") { cam.cab = false } }
                                    else if (on != null && on.st != St.STAND && on.st != St.PUSH)
                                        bs += {
                                            MapBtn(Ic.plane, "Кабина") {
                                                cam.cab = true
                                                cam.head = 0f
                                                cam.nod = 0f
                                                cam.nose = -999f
                                            }
                                        }
                                    bs += {
                                        MapBtn(Ic.home, "Обзор", C.main) {
                                            cam.chase = -1
                                            cam.cab = false
                                            cam.tower = false
                                        }
                                    }
                                } else {
                                    if (cam.tower)
                                        bs += {
                                            MapBtn(
                                                Ic.eye,
                                                "Бинокль",
                                                if (cam.glass) C.main else null,
                                            ) {
                                                cam.glass = !cam.glass
                                                cam.fov = if (cam.glass) 14f else 60f
                                            }
                                        }
                                    if (who != null)
                                        bs += {
                                            MapBtn(Ic.cam, "За ним") {
                                                cam.chase = who
                                                cam.cab = false
                                            }
                                        }
                                    bs += {
                                        MapBtn(
                                            if (cam.tower) Ic.home else Ic.tower,
                                            if (cam.tower) "Обзор" else "Вышка",
                                        ) {
                                            if (cam.tower) {
                                                cam.chase = -1
                                                cam.tower = false
                                            } else {
                                                cam.tower = true
                                                cam.glass = false
                                                cam.fov = 60f
                                                cam.yaw = -999f
                                            }
                                        }
                                    }
                                }
                            }
                            if (low)
                                for (q in bs.chunked(2)) Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    for (b in q) b()
                                }
                            else for (b in bs) b()
                            if (sim.airport.id != "own")
                                MapBtn(
                                    if (cam.window) Ic.map else Ic.cube,
                                    if (cam.window) "Карта" else "3D",
                                ) {
                                    cam.window = !cam.window
                                    if (!duo) onWindow(cam.window)
                                }
                            MapBtn(Ic.mic, "Голос", if (hears) C.good else null) {
                                hears = true
                                audio.mute(true)
                                ear.listen { said, err ->
                                    hears = false
                                    audio.mute(false)
                                    heard =
                                        if (said != null)
                                            (if (sim.over) ""
                                            else
                                                sim.ink
                                                    .run {
                                                        cmd("voice", 0, said)
                                                        heard
                                                    }
                                                    .let {
                                                        if (it.startsWith("Не понял"))
                                                            "$it: «$said»"
                                                        else it
                                                    })
                                        else err ?: ""
                                    heardAt = System.currentTimeMillis()
                                }
                            }
                        }
                    if (!cam.window && cam.zoom > 1.05f)
                        Btn(
                            "Весь аэродром",
                            Modifier.align(Alignment.TopEnd).padding(8.dp),
                            h = 42.dp,
                            size = 14.sp,
                            icon = Ic.zoom,
                        ) {
                            cam.zoom = 1f
                            cam.fix(sim.field)
                        }
                }
        }
        val air: @Composable () -> Unit = {
            if (hints && tutorial == null && !duo && !sim.setup.tower)
                TipLine(sim, t) { id -> sel = id }
            if (sim.has(Rule.READBACK) && tutorial == null) Readbacks(sim, t) { showLog = true }
            else RadioLines(sim, t) { showLog = true }
        }
        // Кому принадлежит борт в игре вдвоём: перрону сверху или полосе снизу.
        fun ground(a: Plane) =
            a.st == St.STAND ||
                a.st == St.PUSH ||
                a.st == St.TAXI_IN ||
                a.st == St.TAXI_OUT && a.ask != Ask.TAKEOFF ||
                a.st == St.ROLLOUT
        val panel: @Composable (Boolean?) -> Unit = { side ->
            val a =
                sim.plane(sel)?.takeIf { (side == null || ground(it) == side) && sim.u.mine(it) }
            Box(Modifier.fillMaxWidth().height((122 * C.scale).dp).background(C.scope)) {
                if (a != null)
                    Controls(
                        sim,
                        scene,
                        a,
                        t,
                        career.fav,
                        {
                            hall = true
                            sel = null
                        },
                        {
                            go(a)
                            if (a.ask == Ask.NONE) sel = null
                        },
                        { sel = it },
                    ) {
                        sel = null
                    }
                else
                    Queue(
                        sim,
                        scene,
                        t,
                        { board = true },
                        { (side == null || ground(it) == side) && sim.u.mine(it) },
                        side != true && sim.u.runway,
                    ) { id ->
                        val p = sim.plane(id)
                        if (
                            duo &&
                                p != null &&
                                p.ask != Ask.NONE &&
                                p.ask != Ask.STAND &&
                                p.ask != Ask.MOVE
                        )
                            go(p)
                        else sel = id
                    }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val bw = maxWidth
            val bh = maxHeight
            if (solo != null && post == 0)
                Column(Modifier.fillMaxSize()) {
                    top()
                    ApproachBody(solo.app, t, Modifier.weight(1f).fillMaxWidth())
                }
            else if (duo)
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.rotate(180f).fillMaxWidth()) {
                        T(
                            "Перрон и руление",
                            13.sp,
                            C.dep,
                            bold = true,
                            mod = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                        )
                        panel(true)
                    }
                    map(Modifier.weight(1f).fillMaxWidth())
                    top()
                    air()
                    T(
                        "Полоса",
                        13.sp,
                        C.arr,
                        bold = true,
                        mod = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                    panel(false)
                }
            else if (bw > bh) {
                // Телефон лежит: карта набок, справа или слева узкая колонка с бортами.
                val low = bh < 520.dp
                val col: @Composable () -> Unit = {
                    Column(
                        Modifier.width(if (bw > 1000.dp) 420.dp else if (low) 320.dp else 340.dp)
                            .fillMaxHeight()
                    ) {
                        if (low) bar() else top()
                        air()
                        if (bh > 520.dp) SideLog(sim, t, Modifier.weight(1f))
                        else Spacer(Modifier.weight(1f))
                        panel(null)
                    }
                }
                Row(Modifier.fillMaxSize()) {
                    if (left) col()
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        map(Modifier.fillMaxSize())
                        if (low)
                            Box(
                                Modifier.align(Alignment.TopCenter)
                                    .widthIn(max = 420.dp)
                                    .padding(top = 6.dp)
                            ) {
                                acts()
                            }
                    }
                    if (!left) col()
                }
            } else if (career.hand > 0)
                Column(Modifier.fillMaxSize()) {
                    map(Modifier.weight(1f).fillMaxWidth())
                    air()
                    acts()
                    bar()
                    panel(null)
                }
            else
                Column(Modifier.fillMaxSize()) {
                    top()
                    map(Modifier.weight(1f).fillMaxWidth())
                    air()
                    panel(null)
                }
        }
        if (tutorial != null && !tutorial.finished)
            TutorCard(tutorial, t, Modifier.align(Alignment.TopCenter).padding(top = 70.dp))
        if (board)
            StripBoard(sim, scene, t, Modifier.align(Alignment.BottomCenter)) { board = false }
        sim.dialog?.let { RadioCard(sim, it, t) }
        if (brief)
            Shade {
                Panel(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Badge(if (task != null) Ic.puzzle else Ic.log)
                        T(
                            task?.name ?: "Приём смены",
                            22.sp,
                            bold = true,
                            mod = Modifier.padding(start = 12.dp),
                        )
                    }
                    if (task != null) T(task.text, 17.sp, mod = Modifier.padding(top = 10.dp))
                    else
                        Column(
                            Modifier.weight(1f, false)
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 10.dp)
                        ) {
                            if (sim.w.chart.isNotEmpty()) Wave(sim)
                            sim.brief.forEach {
                                T(it, 17.sp, mod = Modifier.padding(vertical = 5.dp))
                            }
                        }
                    T(
                        if (task != null) "На всё ${task.limit.toInt()} секунд."
                        else "Запомните: в конце смены вы будете докладывать сами.",
                        15.sp,
                        C.dim,
                    )
                    Btn(
                        if (task != null) "Начать" else "Смену принял",
                        Modifier.fillMaxWidth().padding(top = 14.dp),
                        main = true,
                    ) {
                        brief = false
                    }
                }
            }
        if (showLog) LogSheet(sim) { showLog = false }
        if (tape)
            Box(Modifier.fillMaxSize().background(C.ground).clickable(false) {}) {
                TapeScreen(sim, light, season, paint, onRewind) { tape = false }
            }
        if (quit)
            Shade {
                Panel(Modifier.padding(16.dp)) {
                    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState())) {
                        if (leave) {
                            T(
                                if (tutorial != null) "Прервать обучение?"
                                else if (sim.setup.calm) "Закончить?" else "Сдать смену раньше?",
                                22.sp,
                                bold = true,
                            )
                            T(
                                if (tutorial != null) "К нему можно вернуться из раздела «Ещё»."
                                else if (keep != null)
                                    "Можно отложить её и доиграть позже. Если сдать, результат не сохранится."
                                else "Результат этой смены не сохранится.",
                                16.sp,
                                C.dim,
                                mod = Modifier.padding(vertical = 10.dp),
                            )
                            Btn(
                                "Продолжить работу",
                                Modifier.fillMaxWidth(),
                                main = true,
                                h = 54.dp,
                            ) {
                                quit = false
                                leave = false
                            }
                            if (keep != null) {
                                Spacer(Modifier.height(8.dp))
                                Btn("Отложить и выйти", Modifier.fillMaxWidth(), h = 54.dp) {
                                    keep(sim)
                                    later()
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Btn("Выйти", Modifier.fillMaxWidth(), h = 54.dp, click = onQuit)
                        } else {
                            @Composable
                            fun Line(
                                d: String,
                                n: String,
                                about: String,
                                end: @Composable () -> Unit = { Icon(Ic.right, 22.dp, C.dim) },
                                go: () -> Unit,
                            ) =
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clip(R14)
                                        .clickable {
                                            Buzz.click()
                                            go()
                                        }
                                        .padding(vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Badge(d, C.dep)
                                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                        T(n, 16.sp, bold = true)
                                        T(about, 13.sp, C.dim)
                                    }
                                    end()
                                }
                            T(
                                "Смена на паузе",
                                22.sp,
                                bold = true,
                                mod = Modifier.padding(bottom = 8.dp),
                            )
                            if (tutorial == null) {
                                val f = sim.u.forecast()
                                if (f.isNotEmpty())
                                    T(
                                        "Прогноз: " +
                                            f.joinToString("; ") {
                                                "через ${it.first} с ${it.second}"
                                            } +
                                            ".",
                                        15.sp,
                                        C.dep,
                                        mod = Modifier.padding(bottom = 6.dp),
                                    )
                                if (sim.u.risky)
                                    T(
                                        "Риск ${sim.u.risk.toInt()} из 100. На сотне смену прерывают." +
                                            if (sim.u.due > 0)
                                                " На стоянке вовремя: ${sim.u.inTime} из ${sim.u.due}."
                                            else "",
                                        15.sp,
                                        C.dim,
                                        mod = Modifier.padding(bottom = 6.dp),
                                    )
                            }
                            if (tutorial == null)
                                Line(
                                    Ic.bulb,
                                    "Подсказки",
                                    "Строка под картой: что сейчас важнее",
                                    { Switch(hints) },
                                ) {
                                    hints = !hints
                                    career.hints = hints
                                    saved()
                                }
                            if (
                                tutorial == null &&
                                    task == null &&
                                    !duo &&
                                    !sim.setup.tower &&
                                    !sim.setup.calm &&
                                    !sim.setup.quiet &&
                                    !sim.setup.start
                            )
                                Line(
                                    Ic.helper,
                                    "Помощник на перроне",
                                    "Сам назначает стоянки и ведёт руление",
                                    { Switch(sim.mate != null) },
                                ) {
                                    sim.ink.cmd("share")
                                }
                            Line(Ic.help, "Обозначения", "Что значат цвета и значки") {
                                signs = true
                            }
                            Line(
                                Ic.log,
                                "Журнал смены",
                                if (onRewind != null) "Отмотать к любой минуте и переиграть с неё"
                                else "Отмотать к любой минуте: карта и эфир вместе",
                            ) {
                                quit = false
                                tape = true
                            }
                            if (sim.airport.id != "own")
                                Line(
                                    Ic.team,
                                    "Заглянуть в терминал",
                                    "Табло, окна на перрон и очередь к выходам",
                                ) {
                                    quit = false
                                    hall = true
                                }
                            Line(Ic.radio, "Журнал эфира", "Всё, что сказали за смену") {
                                quit = false
                                showLog = true
                            }
                            Line(
                                Ic.exit,
                                "Закончить смену",
                                if (tutorial != null) "Обучение можно пройти позже"
                                else "Без сохранения результата",
                            ) {
                                leave = true
                            }
                            Btn(
                                "Продолжить",
                                Modifier.fillMaxWidth().padding(top = 10.dp),
                                main = true,
                                h = 56.dp,
                                size = 18.sp,
                                icon = Ic.play,
                            ) {
                                quit = false
                            }
                        }
                    }
                }
            }
        if (signs)
            Shade {
                Panel(Modifier.padding(16.dp)) {
                    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState())) {
                        T("Обозначения", 22.sp, bold = true, mod = Modifier.padding(bottom = 8.dp))
                        Legend()
                    }
                    Btn("Понятно", Modifier.fillMaxWidth().padding(top = 12.dp), main = true) {
                        signs = false
                    }
                }
            }
    }
}

@Composable
fun Shade(body: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xCC0A1012)).clickable(
            enabled = true,
            indication = null,
            interactionSource =
                remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
        ) {},
        Alignment.Center,
        content = body,
    )
}

@Composable
private fun TopBar(
    sim: Sim,
    tick: Int,
    paused: Boolean,
    fast: Boolean,
    lesson: Boolean,
    task: Task?,
    ghost: Pair<Int, List<Int>>?,
    onPause: () -> Unit,
    onFast: () -> Unit,
    onQuit: () -> Unit,
) {
    tick.let {}
    Row(
        Modifier.fillMaxWidth().height((62 * C.scale).dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBtn(Ic.menu, "Меню смены", click = onQuit)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            val left = max(0.0, sim.length - sim.time).toInt()
            T(
                if (task != null) "${task.name}  ${max(0.0, task.limit - sim.time).toInt()} с"
                else if (sim.setup.endless)
                    "${sim.airport.name}, ${sim.time.toInt() / 60}:${"%02d".format(sim.time.toInt() % 60)}, ошибок ${sim.w.slips} из 3"
                else if (lesson) "Учебная смена"
                else if (sim.setup.calm) "${sim.airport.name}, спокойно"
                else "${sim.airport.name}, ещё ${left / 60}:${"%02d".format(left % 60)}",
                17.sp,
                bold = true,
                lines = 1,
            )
            val shut = sim.closedUntil - sim.time
            if (paused) T("Пауза, командовать можно", 13.sp, C.main, lines = 1)
            else if (shut > 0)
                T(
                    sim.closedWhy +
                        if (shut < 900) ", ещё ${ceil(shut).toInt()} с" else ", нужна уборка",
                    13.sp,
                    C.loss,
                    lines = 1,
                )
            else if (sim.has(Rule.FREQ) && sim.queued > 0)
                T("Эфир занят, команд в очереди: ${sim.queued}", 13.sp, C.warn, lines = 1)
            else if (sim.y.state() != null) T(sim.y.state()!!, 13.sp, C.warn, lines = 1)
            else if (sim.x.state() != null) T(sim.x.state()!!, 13.sp, C.warn, lines = 1)
            else if (sim.u.outlook() != null && (sim.time / 5).toInt() % 2 == 0)
                T(sim.u.outlook()!!, 13.sp, C.dep, lines = 1)
            else {
                val gh = ghost?.let { sim.z.lead(it.second) }
                T(
                    "Сели ${sim.rep.landed}, улетели ${sim.rep.departed}" +
                        (if (sim.wx != Wx.CLEAR) ", ${sim.wx.ru}" else "") +
                        if (gh != null)
                            if (gh > 0) ", +$gh к рекорду"
                            else if (gh < 0) ", −${-gh} к рекорду" else ""
                        else "",
                    13.sp,
                    if ((gh ?: 0) > 0) C.good else if ((gh ?: 0) < 0) C.warn else C.dim,
                    lines = 1,
                )
            }
        }
        Btn(
            if (fast) "×2" else "×1",
            Modifier.width(50.dp).semantics { contentDescription = "Скорость времени" },
            h = 46.dp,
            color = if (fast) C.dep else null,
            click = onFast,
        )
        Spacer(Modifier.width(6.dp))
        IconBtn(
            if (paused) Ic.play else Ic.pause,
            if (paused) "Продолжить" else "Пауза",
            color = if (paused) C.main else null,
            click = onPause,
        )
    }
}

@Composable
private fun RadioLines(sim: Sim, tick: Int, open: () -> Unit) {
    tick.let {}
    val l = sim.log.takeLast(2)
    Column(
        Modifier.fillMaxWidth()
            .height((46 * C.scale).dp)
            .clickable(onClickLabel = "Открыть журнал эфира", onClick = open)
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        l.forEach {
            T(
                it.text,
                14.sp,
                if (sim.time - it.t < 12) tint(it.who) else C.dim.copy(alpha = 0.7f),
                lines = 1,
            )
        }
    }
}

/** Одна строка о самом срочном. Касание выбирает борт, о котором речь. */
@Composable
private fun TipLine(sim: Sim, tick: Int, pick: (Int) -> Unit) {
    // Совет меняется не чаще раза в полсекунды, иначе его не успеть прочесть.
    val tip = remember(tick / 30) { Coach.tip(sim) }
    Row(
        Modifier.fillMaxWidth()
            .height((50 * C.scale).dp)
            .background(if (tip?.hot == true) Color(0xFF4A2A1C) else C.panel)
            .clickable(enabled = tip?.id != null) { tip?.id?.let(pick) }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (tip == null) Ic.check else Ic.bulb, 22.dp, if (tip == null) C.good else C.main)
        T(
            tip?.text ?: "Всё под контролем. Следите за небом и полосой.",
            14.sp,
            if (tip == null) C.dim else C.text,
            lines = 2,
            mod = Modifier.padding(start = 10.dp),
        )
    }
}

/** Полоса стоит прямо, стрелка летит по ветру: вниз — встречный, вверх — попутный. */
@Composable
private fun WindRose(sim: Sim, tick: Int, mod: Modifier) {
    tick.let {}
    val v = sim.v
    val h = v.head(sim.rwLand)
    val c = v.cross(sim.rwLand)
    val tone = if (h < -5 || c > 13) C.loss else if (h < -2.5 || c > 9) C.warn else C.good
    Row(
        mod.background(Color(0xD90E161D), R14)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .semantics { contentDescription = "Ветер ${v.speed.roundToInt()} метров в секунду" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(34.dp)) {
            val w = size.width
            val o = Offset(w / 2, w / 2)
            drawRoundRect(
                C.line,
                Offset(w * 0.4f, 0f),
                androidx.compose.ui.geometry.Size(w * 0.2f, w),
                androidx.compose.ui.geometry.CornerRadius(3f),
            )
            rotate(v.angle + 180f, o) {
                val k = 3.dp.toPx()
                drawLine(
                    tone,
                    Offset(w / 2, w * 0.92f),
                    Offset(w / 2, w * 0.1f),
                    k,
                    StrokeCap.Round,
                )
                drawLine(
                    tone,
                    Offset(w / 2, w * 0.1f),
                    Offset(w * 0.32f, w * 0.34f),
                    k,
                    StrokeCap.Round,
                )
                drawLine(
                    tone,
                    Offset(w / 2, w * 0.1f),
                    Offset(w * 0.68f, w * 0.34f),
                    k,
                    StrokeCap.Round,
                )
            }
        }
        Column(Modifier.padding(start = 8.dp)) {
            T("${v.speed.roundToInt()} м/с, полоса ${sim.rwLand.id}", 13.sp, bold = true, lines = 1)
            T(
                if (c > abs(h)) "боковой ${c.roundToInt()}"
                else if (h >= 0) "встречный ${h.roundToInt()}" else "попутный ${(-h).roundToInt()}",
                13.sp,
                tone,
                lines = 1,
            )
        }
    }
}

/** Когда ждать прилёт: столбик на каждую шестнадцатую часть смены. */
@Composable
private fun Wave(sim: Sim) =
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        val hi = sim.w.chart.max()
        T("Прилёт по минутам", 14.sp, C.dim)
        Row(
            Modifier.fillMaxWidth().height(58.dp).padding(top = 6.dp),
            Arrangement.spacedBy(3.dp),
            Alignment.Bottom,
        ) {
            for (v in sim.w.chart) Box(
                Modifier.weight(1f)
                    .fillMaxHeight(v / hi)
                    .background(if (v > 1.25f) C.main else C.line, RoundedCornerShape(3.dp))
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 3.dp)) {
            T("0:00", 13.sp, C.dim, mod = Modifier.weight(1f))
            T("${sim.length.toInt() / 60}:${"%02d".format(sim.length.toInt() % 60)}", 13.sp, C.dim)
        }
    }

/** Что вы сказали и что ответил экипаж. Ошибку надо успеть поправить за несколько секунд. */
@Composable
private fun Readbacks(sim: Sim, tick: Int, open: () -> Unit) {
    tick.let {}
    val l = sim.freshReadbacks.takeLast(2)
    Column(
        Modifier.fillMaxWidth()
            .height((84 * C.scale).dp)
            .clickable(onClickLabel = "Открыть журнал эфира", onClick = open)
            .padding(horizontal = 14.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        if (l.isEmpty())
            sim.log.takeLast(3).forEach {
                T(
                    it.text,
                    14.sp,
                    if (sim.time - it.t < 12) tint(it.who) else C.dim.copy(alpha = 0.7f),
                    lines = 1,
                )
            }
        else
            l.forEach { b ->
                Row(
                    Modifier.fillMaxWidth().height((39 * C.scale).dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        T("${b.plane.code}: ${b.said}", 13.sp, C.dim, lines = 1)
                        T(
                            if (sim.time > b.until - 6.5) b.heard else "…",
                            15.sp,
                            C.arr,
                            bold = true,
                            lines = 1,
                        )
                    }
                    Btn("Неверно", Modifier.width(92.dp), h = 36.dp, size = 14.sp) {
                        sim.ink.cmd("wrong", b.plane.id)
                    }
                }
            }
    }
}

/** Табло стрипов: порядок вылетов задаёт диспетчер. */
@Composable
private fun StripBoard(sim: Sim, scene: Scene, tick: Int, mod: Modifier, close: () -> Unit) {
    tick.let {}
    Column(
        mod.fillMaxWidth()
            .height(400.dp)
            .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .background(C.panel)
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T("Стрипы", 20.sp, bold = true, mod = Modifier.weight(1f))
            Btn("Закрыть", h = 40.dp, click = close)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            T("Вылет, по порядку", 14.sp, C.dim, mod = Modifier.padding(top = 6.dp, bottom = 4.dp))
            val q = sim.plan.mapNotNull { sim.plane(it) }
            if (q.isEmpty()) T("Пока никто не готов.", 15.sp, C.dim)
            q.forEachIndexed { i, a ->
                Row(
                    Modifier.fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .height(50.dp)
                        .background(C.dep, RoundedCornerShape(12.dp))
                        .padding(start = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T("${i + 1}", 18.sp, C.ink, bold = true, mod = Modifier.width(24.dp))
                    Column(Modifier.weight(1f)) {
                        T(
                            "${a.code}  ${a.type.code}, ${a.size.ru}",
                            15.sp,
                            C.ink,
                            bold = true,
                            lines = 1,
                        )
                        T(
                            stateOf(sim, a) + if (a.slotTo > 0) ", ${scene.slot(a)}" else "",
                            13.sp,
                            C.ink,
                            lines = 1,
                        )
                    }
                    for ((s, d) in listOf("▲" to -1, "▼" to 1)) Box(
                        Modifier.size(48.dp, 50.dp).clickable(
                            onClickLabel = if (d < 0) "Выше" else "Ниже"
                        ) {
                            sim.ink.cmd("plan", a.id, "$d")
                        },
                        Alignment.Center,
                    ) {
                        T(s, 17.sp, C.ink, bold = true)
                    }
                }
            }
            T("Прилёт", 14.sp, C.dim, mod = Modifier.padding(top = 8.dp, bottom = 4.dp))
            sim.planes
                .filter { it.arriving }
                .sortedBy { if (it.st == St.FINAL) it.eta else -1.0 }
                .forEach { a ->
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(bottom = 4.dp)
                            .background(C.arr, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        T(
                            "${a.code}  ${a.type.code}, ${a.size.ru}",
                            15.sp,
                            C.ink,
                            bold = true,
                            lines = 1,
                        )
                        T(stateOf(sim, a), 13.sp, C.ink, lines = 1)
                    }
                }
        }
    }
}

/** На планшете журнал эфира виден всё время. */
@Composable
private fun SideLog(sim: Sim, tick: Int, mod: Modifier) {
    tick.let {}
    LazyColumn(mod.fillMaxWidth().padding(horizontal = 10.dp), reverseLayout = true) {
        items(sim.log.takeLast(40).reversed()) { l ->
            T(l.text, 14.sp, tint(l.who), mod = Modifier.padding(vertical = 3.dp))
        }
    }
}

internal fun tint(w: Who) =
    when (w) {
        Who.ATC -> C.text
        Who.PILOT -> C.arr
        Who.INFO -> C.dim
        Who.ALERT -> C.loss
    }

@Composable
private fun LogSheet(sim: Sim, close: () -> Unit) {
    Shade {
        Column(Modifier.fillMaxSize().background(C.panel).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Журнал эфира", 22.sp, bold = true, mod = Modifier.weight(1f))
                Btn("Закрыть", click = close)
            }
            LazyColumn(Modifier.weight(1f).padding(top = 10.dp), reverseLayout = true) {
                items(sim.log.reversed()) { l ->
                    Row(Modifier.padding(vertical = 4.dp)) {
                        val s = l.t.toInt()
                        T(
                            "${s / 60}:${"%02d".format(s % 60)}",
                            13.sp,
                            C.dim,
                            mod = Modifier.width(42.dp),
                            mono = true,
                        )
                        T(l.text, 15.sp, tint(l.who))
                    }
                }
            }
        }
    }
}

private fun stateOf(sim: Sim, a: Plane) =
    if (a.app && a.st == St.FINAL)
        (if (a.leg < 0) "у точки ${sim.k.doors[a.door].name}, ждёт маршрут"
        else "${Zone.LEGS[a.leg]} заход, посадка через ${ceil(a.eta).toInt()} с")
    else
        when (a.st) {
            St.HOLD ->
                if (sim.v.burning(a))
                    "вырабатывает топливо, ещё ${ceil(a.burn - sim.time).toInt()} с"
                else "кружит в зоне ожидания, ${(sim.time - a.landAt).toInt()} с"
            St.FINAL ->
                (if (a.mute) "без связи"
                else if (sim.x.blind) "на прямой"
                else "на прямой, ${ceil(a.eta / a.rate).toInt()} с до полосы") +
                    (if (a.rate > 1.1) ", быстро" else if (a.rate < 0.75) ", медленно" else "") +
                    (a.stand?.let { ", стоянка ${it.id}" } ?: "")
            St.AWAY -> if (a.circuit >= 0) "на учебном круге" else "заходит снова"
            St.ROLLOUT -> "на пробеге"
            St.TAXI_IN ->
                if (a.broke) "сломался, стоит"
                else if (a.ask == Ask.STAND) "ждёт стоянку"
                else if (a.ask == Ask.CROSS) "ждёт у полосы"
                else if (a.ask == Ask.PASS) "сошёл с полосы, передайте Рулению"
                else "рулит на ${a.stand?.id ?: "перрон"}"
            St.STAND ->
                if (a.link != null) "ждёт пассажиров с ${sim.plane(a.link)?.code ?: "рейса"}"
                else if (a.fuelWait) "ждёт заправщик"
                else if (sim.time < a.iceUntil) "облив от льда"
                else if (sim.time < a.doneAt)
                    "${ru.akimov.podhod.view.Crowd.step(sim, a)}, ещё ${ceil(a.doneAt - sim.time).toInt()} с"
                else "готов к вылету"
            St.PUSH -> "выталкивание"
            St.TAXI_OUT ->
                if (a.broke) "сломался, стоит"
                else if (a.hang) "едет в ангар"
                else if (a.ask == Ask.START) "ждёт запуска двигателей"
                else if (a.ask == Ask.TAXI) "просит руление"
                else if (a.ask == Ask.PASS) "на предварительном, передайте"
                else if (a.give != null) "пропускает другого"
                else if (a.limit >= 0) "рулит до ${a.limitAt}"
                else if (a.after != null) "займёт полосу после севшего"
                else if (a.ask == Ask.STUCK) "не может разъехаться"
                else if (a.ask == Ask.TAKEOFF) "у полосы, готов"
                else if (a.ask == Ask.CROSS) "ждёт у полосы"
                else if (a.ask == Ask.PASS) "сошёл с полосы, передайте Рулению"
                else "рулит к полосе"
            St.LINEUP -> if (a.ask == Ask.TAKEOFF) "на полосе, ждёт взлёта" else "занимает полосу"
            St.TAKEOFF ->
                if (a.halt) "прекращает взлёт"
                else if (a.ask == Ask.BYE) "улетает, передайте Подходу" else "взлетает"
            St.DONE -> ""
        }

private fun sign(a: Ask, dep: Boolean) =
    when (a) {
        Ask.LAND -> Ic.land
        Ask.STAND,
        Ask.MOVE -> Ic.park
        Ask.PUSH,
        Ask.TUG,
        Ask.HANGAR -> Ic.tug
        Ask.CROSS -> Ic.cross
        Ask.TAKEOFF -> Ic.take
        Ask.STUCK -> Ic.warn
        Ask.ICE -> Ic.ice
        Ask.START -> Ic.engine
        Ask.TAXI -> Ic.right
        Ask.BYE,
        Ask.PASS -> Ic.radio
        Ask.CLEAR -> Ic.log
        else -> if (dep) Ic.take else Ic.land
    }

/** Карточка просьбы: что сделать, кому и сколько осталось. */
@Composable
private fun Ticket(
    d: String,
    what: String,
    who: String,
    note: String,
    bg: Color,
    part: Float,
    hot: Boolean,
    go: () -> Unit,
) {
    Column(
        Modifier.width(150.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .clickable(onClick = go)
    ) {
        Column(
            Modifier.weight(1f).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(d, 21.dp, C.ink)
                T(what, 16.sp, C.ink, bold = true, lines = 1, mod = Modifier.padding(start = 7.dp))
            }
            T(who, 14.sp, C.ink, lines = 1, mod = Modifier.padding(top = 2.dp))
            T(note, 14.sp, if (hot) Color(0xFFB3261E) else C.ink, bold = true, lines = 1)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).background(C.ink.copy(alpha = 0.14f))) {
            Box(
                Modifier.fillMaxHeight()
                    .fillMaxWidth(part.coerceIn(0f, 1f))
                    .background(if (hot) Color(0xFFD23B30) else C.ink.copy(alpha = 0.55f))
            )
        }
    }
}

/** Очередь просьб: сначала тот, кто вот-вот сядет, потом кто ждёт дольше. */
@Composable
private fun Queue(
    sim: Sim,
    scene: Scene,
    tick: Int,
    board: () -> Unit,
    mine: (Plane) -> Boolean,
    field: Boolean,
    pick: (Int) -> Unit,
) {
    tick.let {}
    val q =
        sim.planes
            .filter { mine(it) && (it.ask != Ask.NONE || it.st == St.FINAL || it.st == St.HOLD) }
            .sortedBy {
                if (it.app) (if (it.ask == Ask.AIRWAY) -700.0 + it.eta else 200.0 + it.eta)
                else if (it.st == St.FINAL)
                    (if (!it.cleared && it.eta < 14) it.eta - 1000
                    else if (!it.cleared && sim.w.rank(it) > 1) it.eta - 500 else it.eta - 14)
                else if (it.st == St.HOLD) 0.0 else -(sim.time - it.askAt)
            }
    Row(Modifier.fillMaxSize()) {
        val cars = if (field) sim.cars.filter { !it.on } else emptyList()
        if (sim.has(Rule.STRIPS) || sim.airport.retro)
            Column(
                Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp)
                    .width(70.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(C.raised)
                    .clickable(onClick = board),
                Arrangement.Center,
                Alignment.CenterHorizontally,
            ) {
                Icon(Ic.strips, 24.dp)
                T("Стрипы", 13.sp, bold = true, lines = 1)
            }
        val hel = if (field) sim.x.helis.filter { it.asks } else emptyList()
        val hop = if (field) sim.z.hops.filter { it.asks } else emptyList()
        val outs = sim.k.outs.filter { it.asks }
        if (q.isEmpty() && cars.isEmpty() && hel.isEmpty() && hop.isEmpty() && outs.isEmpty())
            Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) {
                T("Все при деле. Ждём следующих", 16.sp, C.dim)
            }
        else {
            // Лента помнит место по карточке, поэтому новое срочное встаёт левее экрана:
            // возвращаемся к началу.
            val roll = androidx.compose.foundation.lazy.rememberLazyListState()
            val head = q.firstOrNull()?.id
            LaunchedEffect(head) { roll.scrollToItem(0) }
            LazyRow(
                Modifier.weight(1f).fillMaxHeight(),
                state = roll,
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                fun late(t: Double) = ((sim.time - t) / 30).toFloat()
                items(cars, key = { it.id }) { c ->
                    Ticket(Ic.car, "Пустить", c.kind, "на полосу", C.warn, late(c.askAt), false) {
                        sim.ink.cmd("car", c.id)
                    }
                }
                items(hop, key = { it.id }) { h ->
                    Ticket(
                        if (h.st == 0) Ic.land else Ic.take,
                        if (h.st == 0) "Посадка" else "Взлёт",
                        h.name,
                        "на грунтовой",
                        C.good,
                        late(h.askAt),
                        false,
                    ) {
                        sim.ink.cmd("tap", h.id)
                    }
                }
                items(hel, key = { it.id }) { h ->
                    Ticket(
                        Ic.heli,
                        if (h.st == 0) "Посадка" else "Вылет",
                        "Вертолёт ${h.num}",
                        "площадка",
                        C.good,
                        late(h.askAt),
                        false,
                    ) {
                        sim.ink.cmd("tap", h.id)
                    }
                }
                // Просьба улетевшего терпит, посадка нет: срочные прилетающие стоят левее.
                val soon =
                    q.count {
                        it.ask == Ask.LAND && it.st == St.FINAL && it.eta < 14 && !it.cleared
                    }
                for ((n, l) in listOf(q.take(soon), q.drop(soon)).withIndex()) {
                    if (n == 1)
                        items(outs, key = { -100000 - it.id }) { o ->
                            val bad = sim.k.cross(o)
                            Ticket(
                                Ic.take,
                                if (o.st == 0) "Набор" else "Контроль",
                                o.code,
                                if (bad != null) "на пути ${bad.code}"
                                else if (o.st == 0) "на ${o.door.name}" else "у границы",
                                if (bad != null) C.warn else C.dep,
                                late(o.askAt),
                                bad != null,
                            ) {
                                sim.ink.cmd("out", o.id)
                            }
                        }
                    items(l, key = { it.id }) { a ->
                        val dep =
                            a.st == St.STAND ||
                                a.st == St.TAXI_OUT ||
                                a.st == St.TAKEOFF ||
                                a.st == St.LINEUP
                        val eta = ceil(a.eta / a.rate).toInt()
                        val wait = (sim.time - a.askAt).toInt()
                        val hot =
                            a.st == St.FINAL && !a.cleared && a.eta < 8 ||
                                a.st != St.FINAL && a.ask != Ask.NONE && wait > 24 ||
                                a.fuel > 0
                        Ticket(
                            if (a.trouble != null) Ic.warn else sign(a.ask, dep),
                            if (a.st == St.HOLD) "Кружит"
                            else if (a.ask == Ask.AIRWAY) "Маршрут"
                            else if (a.app)
                                Zone.LEGS[max(0, a.leg)].replaceFirstChar { it.uppercase() }
                            else if (a.st == St.FINAL) (if (a.cleared) "Садится" else "Посадка")
                            else a.ask.ru,
                            sim.w.tag(a)?.let { "${a.code}, ${it.lowercase()}" }
                                ?: "${a.code}, ${a.type.code}",
                            if (a.fuel > 0) "топливо ${max(0, ceil(a.fuel - sim.time).toInt())} с"
                            else if (a.deadline > 0 && (a.st != St.FINAL || a.flag == null))
                                "срочно, ${ceil(a.deadline - sim.time).toInt()} с"
                            else if (a.link != null) "ждёт пересадку"
                            else if (a.slotTo > 0) scene.slot(a)
                            else if (a.st == St.HOLD) "${(sim.time - a.landAt).toInt()} с"
                            else if (a.st == St.FINAL)
                                (if (sim.x.blind) "на прямой" else "через $eta с")
                            else "ждёт $wait с",
                            if (sim.w.tag(a) != null)
                                Color(ru.akimov.podhod.view.SOFT[sim.w.rank(a).coerceAtLeast(1)])
                            else if (a.trouble != null) C.warn else if (dep) C.dep else C.arr,
                            if (a.st == St.FINAL) (if (sim.x.blind) 0f else eta / 40f)
                            else if (a.st == St.HOLD) 0f else wait / 30f,
                            hot,
                        ) {
                            pick(a.id)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Controls(
    sim: Sim,
    scene: Scene,
    a: Plane,
    tick: Int,
    fav: List<String>,
    hall: () -> Unit,
    act: () -> Unit,
    show: (Int) -> Unit,
    close: () -> Unit,
) {
    tick.let {}
    val why =
        if (a.ask != Ask.NONE) remember(tick / 15, a.id, a.ask) { Coach.block(sim, a) } else null
    Column(Modifier.fillMaxSize().padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(
                    "${a.call}, ${a.type.code}, ${a.size.ru}" +
                        (a.cap?.let { ", командир ${it.name}" } ?: ""),
                    15.sp,
                    bold = true,
                    lines = 1,
                )
                T(
                    why
                        ?: (stateOf(sim, a) +
                            if (a.deadline > 0) ". Срочно, ${ceil(a.deadline - sim.time).toInt()} с"
                            else if (a.slotTo > 0) ", ${scene.slot(a)}"
                            else sim.u.clock(a)?.let { ", $it" } ?: ""),
                    13.sp,
                    if (why != null || a.deadline > 0) C.warn else C.dim,
                    lines = if (why != null) 2 else 1,
                )
                sim.w.mark(a)?.let { T(it, 13.sp, C.dep, lines = 1) }
            }
            Box(
                Modifier.size(44.dp, 38.dp)
                    .clickable(onClickLabel = "Снять выбор", onClick = close),
                Alignment.Center,
            ) {
                Icon(Ic.x, 22.dp, C.dim)
            }
        }
        val b = ArrayList<Cmd>()
        val x = sim.x
        val y0 = sim.y
        if (sim.u.canCancel(a))
            b +=
                Cmd("Отменить взлёт", C.warn, Ic.warn) {
                    sim.ink.cmd("cancel", a.id)
                    close()
                }
        if (sim.u.canStop(a))
            b +=
                Cmd("Прекратить взлёт", C.loss, Ic.warn) {
                    sim.ink.cmd("stop", a.id)
                    close()
                }
        val none = (a.ask == Ask.STAND || a.ask == Ask.MOVE) && sim.options(a).isEmpty()
        // Места нет: сразу предлагаем отправить того, кто его занимает.
        val h = if (none) sim.holder(a) else null
        if (none) {
            if (h != null)
                b +=
                    if (h.ask == Ask.PUSH)
                        Cmd("Вытолкнуть ${h.code}", C.main, Ic.tug) {
                            if (sim.ink.cmd("act", h.id)) Buzz.tap() else Buzz.no()
                        }
                    else Cmd("Показать ${h.code}", null, Ic.eye) { show(h.id) }
        } else if (a.mute) {
            b +=
                Cmd("Зелёный", C.good) {
                    sim.ink.cmd("green", a.id)
                    close()
                }
            b +=
                Cmd("Красный", C.loss) {
                    sim.ink.cmd("red", a.id)
                    close()
                }
        } else if (a.ask == Ask.STAND || a.ask == Ask.MOVE)
            b += Cmd("Ближайшая", C.main, Ic.park, act)
        else if (a.ask == Ask.LAND && sim.u.shut(a) != null) {
            if (y0.canCont(a))
                b +=
                    Cmd("Продолжайте заход", C.main, Ic.land) {
                        sim.ink.cmd("cont", a.id)
                        close()
                    }
        } else if (a.ask == Ask.TAKEOFF && a.st == St.TAXI_OUT && sim.u.full) {
            b += Cmd("Взлёт с ходу", if (why == null) C.main else null, Ic.take, act)
        } else if (a.ask == Ask.AIRWAY || sim.k.canRoute(a)) {
            for (l in 0..2) if (l != a.leg) {
                val g = sim.k.gap(a, l)
                b +=
                    Cmd(
                        "${Zone.LEGS[l].replaceFirstChar { it.uppercase() }}, ${ceil(sim.k.eta(a, l)).toInt()} с" +
                            if (g < 0) ", тесно" else "",
                        if (g < 0) null else Color(LEGC[l]),
                    ) {
                        sim.ink.cmd("sky", a.id, "$l")
                        close()
                    }
            }
        } else if (a.ask != Ask.NONE)
            b += Cmd(a.ask.ru, if (why == null) C.main else null, sign(a.ask, true), act)
        if (sim.k.canLoop(a))
            b +=
                Cmd("Вираж, +12 с") {
                    sim.ink.cmd("loop", a.id)
                    close()
                }
        if (sim.canLineup(a))
            b +=
                Cmd("Исполнительный") {
                    sim.ink.cmd("lineup", a.id)
                    close()
                }
        if (sim.leader(a) != null)
            b +=
                Cmd("После севшего") {
                    sim.ink.cmd("after", a.id)
                    close()
                }
        // На кнопке только то, чем маршруты отличаются: полная запись звучит в эфире.
        val all = scene.ways.map { it.name.split(" → ") }
        val diff =
            all.map { n -> n.filter { q -> q != "M" && q != "перрон" && all.any { q !in it } } }
        val names =
            diff.map { d ->
                if (d.isEmpty()) "Прямо"
                else if (diff.count { it.firstOrNull() == d[0] } == 1) "Через ${d[0]}"
                else d.joinToString(", ")
            }
        scene.ways.forEachIndexed { i, w ->
            b +=
                Cmd(names[i], Color(ru.akimov.podhod.view.WAYS[i])) {
                    sim.ink.cmd("way", a.id, w.name)
                    close()
                }
        }
        val y = sim.y
        for ((e, k) in sim.z.exits(a)) b +=
            Cmd(
                "По ${sim.z.name(a, e)}" + if (a.want === e) " ✓" else "",
                when (k) {
                    0 -> C.good
                    1 -> C.warn
                    else -> C.loss
                },
            ) {
                sim.ink.cmd("exit", a.id, "${sim.z.exits(a).indexOfFirst { it.first === e }}")
                close()
            }
        if (sim.z.canGrass(a))
            b +=
                Cmd("На грунтовую", C.warn) {
                    sim.ink.cmd("grass", a.id)
                    close()
                }
        if (y.canHurry(a))
            b +=
                Cmd("Освободить быстрее", C.main) {
                    sim.ink.cmd("hurry", a.id)
                    close()
                }
        if (y.canCont(a) && sim.u.shut(a) == null)
            b +=
                Cmd("Продолжайте заход") {
                    sim.ink.cmd("cont", a.id)
                    close()
                }
        if (y.mid(a) != null)
            b +=
                Cmd("От перемычки") {
                    sim.ink.cmd("mid", a.id)
                    close()
                }
        if (sim.v.canGap(a))
            b +=
                Cmd("Просить окно") {
                    sim.ink.cmd("gap", a.id)
                    close()
                }
        sim.v.rival(a)?.let { q ->
            b +=
                Cmd("Пропустить ${q.code}") {
                    sim.ink.cmd("yield", a.id)
                    close()
                }
        }
        sim.v.bound(a)?.let { q ->
            b +=
                Cmd("Граница ${q.first}") {
                    sim.ink.cmd("limit", a.id)
                    close()
                }
        }
        if (a.st == St.STAND && a.ask == Ask.NONE && !a.airline.cargo && sim.airport.id != "own")
            b += Cmd("В терминал", null, Ic.team, hall)
        if (a.st == St.HOLD && !sim.v.burning(a))
            b +=
                Cmd("На прямую", C.main) {
                    sim.ink.cmd("resume", a.id)
                    close()
                }
        if (a.st == St.STAND && a.fuelWait)
            b +=
                Cmd("Заправить первым", C.main) {
                    sim.ink.cmd("first", a.id)
                    close()
                }
        if (x.canAhead(a))
            b +=
                Cmd("Вперёд соседа") {
                    sim.ink.cmd("ahead", a.id)
                    close()
                }
        if (x.canSpeed(a)) {
            b +=
                Cmd("Быстрее") {
                    sim.ink.cmd("fast", a.id)
                    close()
                }
            b +=
                Cmd("Медленнее") {
                    sim.ink.cmd("slow", a.id)
                    close()
                }
        }
        if (x.canHold(a))
            b +=
                Cmd("Пусть кружит") {
                    sim.ink.cmd("hold", a.id)
                    close()
                }
        if (a.st == St.FINAL && !a.mute && !a.app)
            b +=
                Cmd("Второй круг") {
                    sim.ink.cmd("around", a.id)
                    close()
                }
        if (x.canDivert(a))
            b +=
                Cmd("На запасной") {
                    sim.ink.cmd("divert", a.id)
                    close()
                }
        if ((a.st == St.TAXI_IN || a.st == St.TAXI_OUT) && a.ask == Ask.NONE)
            b += Cmd(if (a.waiting) "Ехать" else "Стоп") { sim.ink.cmd("halt", a.id) }
        // Любимые команды сразу за главной.
        if (fav.isNotEmpty()) {
            val head = if (a.ask != Ask.NONE) b.take(1) else emptyList()
            val rest =
                b.drop(head.size).sortedBy { c ->
                    fav.indexOfFirst { c.s.startsWith(it) }.let { if (it < 0) 99 else it }
                }
            b.clear()
            b += head
            b += rest
        }
        if (b.size <= 4)
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (c in b) Btn(
                    c.s,
                    Modifier.weight(1f),
                    h = 48.dp,
                    size = if (b.size > 2) 13.sp else 16.sp,
                    color = c.c,
                    icon = if (b.size < 3) c.d else null,
                    click = c.go,
                )
            }
        // Команд много: лента листается вбок.
        else
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (c in b) Btn(
                    c.s,
                    h = 48.dp,
                    size = 15.sp,
                    color = c.c,
                    icon = c.d,
                    click = c.go,
                )
            }
    }
}

private class Cmd(val s: String, val c: Color? = null, val d: String? = null, val go: () -> Unit)

@Composable
private fun RadioCard(sim: Sim, d: Dialog, tick: Int) {
    tick.let {}
    var ver by remember(d) { mutableIntStateOf(0) }
    ver.let {}
    var shown by remember(d) { mutableLongStateOf(System.currentTimeMillis()) }
    Shade {
        Column(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(C.panel)
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Badge(Ic.radio, C.warn)
                Column(Modifier.padding(start = 12.dp)) {
                    T(d.from(sim), 19.sp, bold = true)
                    T(d.ev.title, 14.sp, C.warn)
                }
            }
            T(d.text(sim), 18.sp, C.arr, mod = Modifier.padding(top = 14.dp, bottom = 16.dp))
            d.node.choices.forEachIndexed { i, c ->
                Box(
                    Modifier.fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(C.raised)
                        .clickable {
                            if (System.currentTimeMillis() - shown > 400) {
                                sim.ink.cmd("say", i)
                                shown = System.currentTimeMillis()
                                ver++
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    Alignment.CenterStart,
                ) {
                    T(d.option(c, sim), 16.sp)
                }
            }
        }
    }
}

@Composable
private fun TutorCard(t: Tutorial, tick: Int, mod: Modifier) {
    tick.let {}
    Column(
        mod.padding(horizontal = 10.dp)
            .fillMaxWidth()
            .background(C.panel, R18)
            .outline(C.main)
            .padding(14.dp)
    ) {
        Row {
            Badge(Ic.person)
            Column(Modifier.padding(start = 12.dp)) {
                T("Воронцов", 14.sp, C.main, bold = true)
                T(t.step.text, 16.sp)
            }
        }
        if (t.step.next)
            Btn("Понятно", Modifier.fillMaxWidth().padding(top = 10.dp), main = true) {
                t.advance()
            }
    }
}
