package ru.akimov.podhod.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import ru.akimov.podhod.Audio
import ru.akimov.podhod.Ear
import ru.akimov.podhod.Store
import ru.akimov.podhod.engine.*
import ru.akimov.podhod.view.Scene as FieldScene

enum class Kind {
    LESSON,
    CAREER,
    FREE,
    DAILY,
    ENDLESS,
    TASK,
    TAXI,
    DUO,
    CALM,
    DAYLONG,
    SOLO,
    LEVEL,
}

class Run(
    val sim: Sim,
    val light: Light,
    val kind: Kind,
    val lesson: Tutorial? = null,
    val task: Task? = null,
    val day: Long = 0,
    val code: String? = null,
    val solo: Solo? = null,
    val season: Int = 0,
    /** Начало смены для сохранения. */
    val keep: String? = null,
    val back: Boolean = false,
    val level: Level? = null,
    /** Та же смена с самого начала: для перемотки. */
    val again: (() -> Sim)? = null,
) {
    /** Та же смена с секунды at: команды до неё те же, дальше решает игрок. */
    fun rewind(old: Sim, at: Double, kind: Kind = this.kind): Run? {
        val s = again?.invoke() ?: return null
        s.ink.replay(old.ink.code(), (at / Replay.TICK).toInt())
        s.ink.cmd("back", old.rep.rewinds + 1)
        return Run(
            s,
            light,
            kind,
            season = season,
            keep = if (kind == this.kind) keep else null,
            back = true,
            level = level,
            again = again,
        )
    }
}

private class Pre(val rules: List<Rule>, val go: () -> Unit)

private class Done(
    val run: Run,
    val pay: Career.Pay?,
    val record: String?,
    val news: List<String> = emptyList(),
)

/** Цвета для своей авиакомпании. */
val INKS =
    listOf(
        0xFF1F4F9CL,
        0xFF1B8A8FL,
        0xFF2F7A43L,
        0xFFF2B632L,
        0xFFE2562BL,
        0xFFB51F2EL,
        0xFF8F1D6BL,
        0xFF23272BL,
    )

@Composable
fun App(store: Store, audio: Audio, ear: Ear) {
    var run by remember { mutableStateOf<Run?>(null) }
    var done by remember { mutableStateOf<Done?>(null) }
    var hand by remember { mutableStateOf<Run?>(null) }
    var pre by remember { mutableStateOf<Pre?>(null) }
    var clip by remember { mutableStateOf<Clip?>(null) }
    var inq by remember { mutableStateOf<Inquiry?>(null) }
    var exam by remember { mutableStateOf<Airport?>(null) }
    var qual by remember { mutableStateOf<Qual?>(null) }
    var post by remember { mutableStateOf<Post5?>(null) }
    var build by remember { mutableStateOf(false) }
    var med by remember { mutableStateOf(false) }
    var chat by remember { mutableStateOf<Scene?>(null) }
    var ver by remember { mutableIntStateOf(0) }
    var tab by remember { mutableIntStateOf(0) }
    val c = store.career
    fun saved() {
        store.save()
        ver++
    }
    remember(c) {
        World.own = Draft.parse(c.draft)?.let { World.draft(it) }
        0
    }
    SideEffect {
        C.blind = c.blind
        C.scale = if (c.big) 1.18f else 1f
        FieldScene.palette(c.blind)
        FieldScene.build = (c.at["kzn"] ?: 0) / 14f
        ru.akimov.podhod.Buzz.on = c.buzz
        if (run == null && done == null && hand == null) World.omsk = 0
    }
    LaunchedEffect(c.voice, c.fx, c.vox, c.me, c.amb, ver) {
        audio.fxLevel = c.fx
        audio.voxLevel = c.vox
        audio.me = c.me
        audio.ambient = c.amb
        audio.stereo = c.stereo
        ru.akimov.podhod.view.Bolt.on = c.bolts
        audio.voice = c.voice
        audio.own = c.own?.call
    }

    fun lesson() {
        val s =
            Sim(
                World.airports[0],
                1,
                1e9,
                7,
                events = false,
                tutorial = true,
                variant = 0,
                setup = Setup(full = true),
            )
        run = Run(s, Light.DAY, Kind.LESSON, Tutorial(s))
    }
    fun seed() = System.nanoTime()
    /** back — недоигранная смена: те же условия и команды до той же секунды. */
    fun career(a: Airport, back: List<String>? = null) {
        val go = { fresh: List<Rule> ->
            val seed = back?.get(4)?.toLong() ?: seed()
            val l = if (a.retro) Light.DAY else c.lightOf()
            val seats = if (a.retro || a.id == "own") Seat.ALL else c.seats
            val rules =
                (if (a.retro) c.rules + Rule.STRIPS else c.rules) +
                    (if (seats != Seat.ALL && seats and Seat.APP.bit != 0) setOf(Rule.AIRWAY)
                    else emptySet()) +
                    (if (seats != Seat.ALL && seats and Seat.DEP.bit != 0) setOf(Rule.CLIMB)
                    else emptySet())
            World.omsk = c.omsk
            val wx =
                if (a.season(c.season) == 3 && a.polar || Rule.WEATHER !in rules) null
                else
                    when (c.season) {
                            0 ->
                                listOf(
                                    Wx.CLEAR,
                                    Wx.CLEAR,
                                    Wx.CLEAR,
                                    Wx.RAIN,
                                    Wx.FOG,
                                    if (Rule.STORM in rules) Wx.STORM else Wx.RAIN,
                                )
                            1 -> listOf(Wx.CLEAR, Wx.CLEAR, Wx.RAIN, Wx.RAIN, Wx.FOG)
                            2 -> listOf(Wx.CLEAR, Wx.CLEAR, Wx.FOG, Wx.RAIN, Wx.SNOW)
                            else -> listOf(Wx.CLEAR, Wx.SNOW, Wx.SNOW, Wx.FOG)
                        }
                        .random()
                        .let { w ->
                            if (back != null) Wx.values().firstOrNull { it.name == back[5] } else w
                        }
            val plan =
                Setup(
                    full = c.full && !a.retro,
                    seats = seats,
                    thin = c.thin(a),
                    risk = true,
                    mate = if (seats and Seat.GND.bit == 0) null else Mates.get(c.mate),
                    trainee = c.trainee && "teach" in c.flags && seats and Seat.TWR.bit != 0,
                    force = fresh.toSet(),
                    own = c.own,
                    tired = c.tired,
                    english = c.english,
                    theme = if (a.retro || c.mode == 0) Theme.NONE else c.theme,
                    rel = c.rel.toMap(),
                    deals = c.deals.keys.toSet(),
                    adapt = c.adapt,
                    carry = Carry.parse(c.carry),
                    memo = c.memo.toMap(),
                )
            val flow = c.density(a)
            val long = c.minutes * 60.0
            val mods = c.mods()
            val seen = c.recent.toSet()
            val omsk = c.omsk
            val make = {
                World.omsk = omsk
                Sim(
                    a,
                    flow,
                    long,
                    seed,
                    mods,
                    weather = wx,
                    events = seats and Seat.TWR.bit != 0,
                    skipEvents = seen,
                    rules = rules,
                    setup = plan,
                    night = l != Light.DAY,
                )
            }
            run =
                Run(
                    make(),
                    l,
                    Kind.CAREER,
                    season = a.season(c.season),
                    keep =
                        listOf(
                                Replay.ENGINE,
                                c.shifts,
                                c.day,
                                a.id,
                                seed,
                                wx?.name ?: "-",
                                fresh.joinToString(",") { it.name },
                                listOf(c.mode, c.minutes, c.seats, c.hour, c.full, c.exp)
                                    .joinToString(","),
                            )
                            .joinToString(";"),
                    back = back != null,
                    again = make,
                )
            back?.let { run!!.sim.ink.replay(it[8]) }
        }
        if (back != null) {
            go(back[6].split(",").mapNotNull { n -> Rule.values().firstOrNull { it.name == n } })
            return
        }
        // Больше трёх новых правил за раз не показываем: остальные придут на следующих сменах.
        val fresh =
            Rule.values()
                .filter { it in c.rules && it.name !in c.rulesSeen }
                .let { if (c.mode == 1) it.take(3) else it }
        if (fresh.isEmpty()) go(emptyList())
        else
            pre =
                Pre(fresh) {
                    c.rulesSeen += fresh.map { it.name }
                    saved()
                    pre = null
                    go(if (c.mode == 1) fresh else emptyList())
                }
    }
    /** Недоигранная смена, если она ещё подходит к этой карьере. */
    fun unfinished(): List<String>? =
        store.shift?.split(";", limit = 9)?.takeIf {
            it.size == 9 &&
                it[0] == "${Replay.ENGINE}" &&
                it[1] == "${c.shifts}" &&
                it[2] == "${c.day}" &&
                it[7] == listOf(c.mode, c.minutes, c.seats, c.hour, c.full, c.exp).joinToString(",")
        }
    fun free(p: Plan, seed: Long) {
        val plan =
            Setup(
                full = c.full && !World.airport(p.airport).retro,
                twists = p.twists.toSet(),
                wind = p.wind,
                own = c.own,
                english = c.english,
                calls = p.calls,
            )
        val make = {
            World.omsk = 0
            Sim(
                World.airport(p.airport),
                p.density,
                p.minutes * 60.0,
                seed,
                Mods(look = 34.0, extra = true),
                events = p.events,
                rules = p.rules + p.twists,
                weather = p.wx,
                setup = plan,
                night = p.light != Light.DAY,
            )
        }
        run =
            Run(
                make(),
                p.light,
                Kind.FREE,
                code = if (p.airport == "own") null else p.share(seed),
                again = make,
            )
    }
    fun level(l: Level) {
        val make = {
            World.omsk = 0
            l.sim()
        }
        run =
            Run(
                make(),
                l.light,
                Kind.LEVEL,
                season = if (l.wx == Wx.SNOW) 3 else 0,
                level = l,
                again = make,
            )
    }

    val r = run
    val d = done
    fun close(x: Run) {
        val s = x.sim
        var rec: String? = null
        if (x.keep != null) store.shift = null
        val p = if (x.kind == Kind.CAREER) c.finish(s.airport, s) else null
        val news = ArrayList<String>()
        if (x.kind == Kind.CAREER) {
            Deals.settle(c, s).let { if (it.isNotEmpty()) news += it }
            Mail.after(c, s)?.let { (a, b) ->
                c.mail.add(0, "$a|$b")
                while (c.mail.size > 14) c.mail.removeAt(c.mail.size - 1)
                c.mailNew++
                news += "Пришло письмо: $a. Оно в «Журнале»."
            }
            if (s.airport.id == "kzn" && c.at["kzn"] == 14)
                news += "В Казани открыли новый терминал. Строили четырнадцать ваших смен."
        }
        if (x.kind == Kind.TAXI) rec = "Опыт +${c.post("taxi", s.rep.score)}"
        when (x.kind) {
            Kind.DAILY -> {
                val k = "${x.day}"
                val old = c.daily[k]
                if (old == null) c.streak = if ("${x.day - 1}" in c.daily) c.streak + 1 else 1
                if (s.rep.score > (old ?: -1)) {
                    c.daily[k] = s.rep.score
                    rec =
                        if (old == null) "Смена дня сыграна. Дней подряд: ${c.streak}"
                        else "Лучше, чем в прошлый раз: было $old"
                }
                while (c.daily.size > 60) c.daily.remove(
                    c.daily.keys.minByOrNull { it.toLongOrNull() ?: 0 }!!
                )
            }
            Kind.DAYLONG -> {
                val d = DayPlan.parse(c.dayRun).next(s.rep.score)
                if (d.step >= 4) {
                    val sum = d.scores.sum() / 4
                    val e = c.post("day", sum) + sum
                    c.exp += sum
                    c.dayRun = ""
                    rec = "Сутки закрыты, средний итог $sum. Опыт +$e"
                } else {
                    c.dayRun = d.code()
                    rec =
                        "Дальше: ${DayPlan.parts[d.step].first.lowercase()}. Прогресс сохранён в «Режимах»."
                }
            }
            Kind.SOLO -> {
                val v = x.solo!!.score
                rec =
                    "Подход ${x.solo.app.score}, Старт ${s.rep.score}, вместе $v. Опыт +${c.post("solo", v)}"
            }
            Kind.ENDLESS -> {
                val n =
                    (s.setup.twists?.size ?: 0) +
                        (if (s.wx != Wx.CLEAR) 1 else 0) +
                        (if (s.setup.blow) 1 else 0)
                val e = minOf(60, (s.time / 60 * 6 * (1 + 0.2 * n)).toInt())
                c.exp += e
                c.endless = maxOf(c.endless, s.rep.handled)
                val t = s.time.toInt()
                val old = c.drill
                c.drill = maxOf(old, t)
                val m = { x: Int -> "${x / 60}:${"%02d".format(x % 60)}" }
                rec =
                    "Инструктор остановил на ${m(t)}, бортов ${s.rep.handled}. " +
                        (if (t > old && old > 0) "Дольше, чем раньше: было ${m(old)}. " else "") +
                        "Опыт +$e"
            }
            Kind.LEVEL -> {
                val l = x.level!!
                val g = l.grade(s)
                val old = c.stars[l.id] ?: 0
                val e = max(0, g - old) * 8
                if (g > old) {
                    c.stars[l.id] = g
                    c.exp += e
                }
                rec =
                    "${l.ap.name}, «${l.name}»: оценка ${Levels.LETTERS[g]}. " +
                        (if (old == 0) ""
                        else if (g > old) "Было ${Levels.LETTERS[old]}. "
                        else "Лучшая ${Levels.LETTERS[max(old, g)]}. ") +
                        l.next(s) +
                        if (e > 0) " Опыт +$e" else ""
            }
            Kind.TASK -> {
                val t = x.task!!
                val ok = t.check(s) == 1
                if (ok) {
                    val n = t.stars(s)
                    if (n > (c.stars[t.id] ?: 0)) c.stars[t.id] = n
                    rec = "Решено за ${s.time.toInt()} с, звёзд: $n из 3"
                } else rec = t.why(s)
            }
            else -> {}
        }
        if (x.kind == Kind.CAREER && (s.rep.serious > 0 || s.rep.stopped)) inq = Inquiry(s)
        for (a in
            Awards.check(c, if (x.kind == Kind.TASK || x.kind == Kind.DUO) null else s)) news +=
            "Награда «${a.name}»: ${a.about.lowercase()}."
        saved()
        done = Done(x, p, rec, news)
        hand = null
    }
    val h = hand
    val pr = pre
    val cl = clip
    val iq = inq
    val ex = exam
    val ch = chat
    val scene =
        if (
            r == null &&
                d == null &&
                h == null &&
                pr == null &&
                iq == null &&
                ex == null &&
                !med &&
                ch == null &&
                qual == null &&
                post == null &&
                !build
        )
            Story.pending(c)
        else null
    when {
        r != null ->
            key(r) {
                ShiftScreen(
                    r.sim,
                    r.light,
                    audio,
                    ear,
                    store.background.intValue,
                    r.lesson,
                    r.task,
                    INKS[c.ownA % INKS.size] to INKS[c.ownB % INKS.size],
                    c.window && r.lesson == null,
                    r.kind == Kind.DUO,
                    c,
                    { store.save() },
                    r.season,
                    if (r.kind == Kind.CAREER) c.ghost[c.ghostKey(r.sim.airport.id)] else null,
                    r.solo,
                    {
                        c.window = it
                        store.save()
                    },
                    keep = r.keep?.let { k -> { s: Sim -> store.shift = "$k;${s.ink.code()}" } },
                    back = r.back,
                    onRewind =
                        if (r.again == null) null
                        else { t: Double -> r.rewind(r.sim, t)?.let { run = it } },
                    later = {
                        run = null
                        ver++
                    },
                    onEnd = {
                        if (r.lesson != null) {
                            c.tutorialDone = true
                            saved()
                        } else if (
                            r.kind != Kind.TASK &&
                                r.kind != Kind.ENDLESS &&
                                r.kind != Kind.CALM &&
                                r.kind != Kind.SOLO &&
                                r.sim.has(Rule.BRIEF) &&
                                !r.sim.rep.stopped
                        )
                            hand = r
                        else close(r)
                        run = null
                    },
                    onQuit = {
                        if (r.keep != null) store.shift = null
                        if (r.kind == Kind.CALM) ver++
                        if (r.lesson != null) {
                            c.tutorialDone = true
                            saved()
                        }
                        run = null
                    },
                )
            }
        h != null -> HandoverScreen(h.sim) { close(h) }
        d != null && cl != null && cl.title == "Журнал" ->
            Box(
                Modifier.fillMaxSize()
                    .background(C.ground)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                BackHandler { clip = null }
                TapeScreen(
                    d.run.sim,
                    d.run.light,
                    d.run.season,
                    INKS[c.ownA % INKS.size] to INKS[c.ownB % INKS.size],
                    if (d.run.again == null) null
                    else
                        { t: Double ->
                            d.run
                                .rewind(
                                    d.run.sim,
                                    t,
                                    if (d.run.kind == Kind.LEVEL) Kind.LEVEL else Kind.FREE,
                                )
                                ?.let {
                                    clip = null
                                    done = null
                                    run = it
                                }
                        },
                ) {
                    clip = null
                }
            }
        d != null && cl != null ->
            ReplayScreen(audio, d.run.sim, d.run.light, d.run.season, cl) { clip = null }
        d != null && d.run.kind == Kind.TASK ->
            TaskDone(
                d.run.task!!,
                d.run.sim,
                d.record.orEmpty(),
                { clip = it },
                {
                    val t = d.run.task
                    done = null
                    run = Run(t.sim(), t.light, Kind.TASK, task = t)
                },
            ) {
                done = null
            }
        d != null ->
            ReportScreen(
                audio,
                d.run.sim,
                d.pay,
                d.record,
                d.news,
                d.run.code,
                { clip = it },
                d.run.level
                    ?.let { l ->
                        val n = Levels.of(l.ap).getOrNull(l.n)?.takeIf { Levels.open(c, it) }
                        listOfNotNull(
                            "Ещё раз" to
                                {
                                    done = null
                                    level(l)
                                },
                            n?.let { x ->
                                "Дальше: ${x.name}" to
                                    {
                                        done = null
                                        level(x)
                                    }
                            },
                        )
                    }
                    .orEmpty(),
            ) {
                done = null
            }
        iq != null ->
            InquiryScreen(iq, c) {
                inq = null
                saved()
            }
        qual != null -> {
            val q = qual!!
            ExamScreen(
                q.name,
                { Quals.of(q) },
                "Допуск действует ${Quals.DAYS} дней.",
                { ok ->
                    if (ok) {
                        c.quals[q.id] = c.day
                        saved()
                    }
                    qual = null
                },
            ) {
                qual = null
            }
        }
        post != null ->
            PostScreen(post!!, c, audio) {
                post = null
                Awards.check(c, null)
                saved()
            }
        build ->
            BuilderScreen(c) {
                build = false
                Awards.check(c, null)
                saved()
            }
        ex != null ->
            ExamScreen(
                ex.name,
                { Exam.of(ex) },
                "Допуск в аэропорт «${ex.name}» ваш: за смены там платят на 20 % больше.",
                { ok ->
                    if (ok) {
                        c.exams += ex.id
                        saved()
                    }
                    exam = null
                },
            ) {
                exam = null
            }
        med ->
            MedScreen(c) {
                med = false
                saved()
            }
        ch != null ->
            SceneScreen(ch, c, audio) { reply ->
                reply?.act?.invoke(c)
                c.chatDay = c.day
                chat = null
                saved()
            }
        pr != null -> RuleScreen(pr.rules, pr.go) { pre = null }
        scene != null ->
            SceneScreen(scene, c, audio) { reply ->
                c.scenes += scene.id
                reply?.act?.invoke(c)
                saved()
                if (scene.id == "s1" && !c.tutorialDone) lesson()
            }
        else ->
            Home(
                store,
                ver,
                tab,
                { tab = it },
                { saved() },
                { lesson() },
                { career(it) },
                { p, s -> free(p, s) },
                { level(it) },
                { run = it },
                { exam = it },
                { med = true },
                { chat = it },
                { qual = it },
                { post = it },
                { build = true },
                unfinished()?.let { b ->
                    World.airports.firstOrNull { it.id == b[3] }?.let { a -> a to { career(a, b) } }
                },
            )
    }
}

/** Экран с прокруткой и кнопкой, которая всегда видна внизу. */
@Composable
fun Page(foot: String, onFoot: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            Modifier.weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            content = body,
        )
        Btn(
            foot,
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            main = true,
            h = 56.dp,
            size = 18.sp,
            click = onFoot,
        )
    }
}

@Composable
private fun Home(
    store: Store,
    ver: Int,
    tab: Int,
    setTab: (Int) -> Unit,
    saved: () -> Unit,
    lesson: () -> Unit,
    career: (Airport) -> Unit,
    free: (Plan, Long) -> Unit,
    level: (Level) -> Unit,
    start: (Run) -> Unit,
    exam: (Airport) -> Unit,
    med: () -> Unit,
    chat: (Scene) -> Unit,
    qual: (Qual) -> Unit,
    post: (Post5) -> Unit,
    build: () -> Unit,
    back: Pair<Airport, () -> Unit>?,
) {
    ver.let {}
    val c = store.career
    BackHandler(enabled = tab != 0) { setTab(0) }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val high = maxHeight
        Column(Modifier.fillMaxSize()) {
            key(tab) {
                Column(
                    Modifier.weight(1f)
                        .verticalScroll(rememberScrollState())
                        .then(if (tab == 0) Modifier else Modifier.padding(16.dp))
                ) {
                    when (tab) {
                        0 ->
                            ShiftTab(
                                c,
                                ver,
                                high * 0.42f,
                                saved,
                                career,
                                exam,
                                med,
                                lesson,
                                setTab,
                                back,
                            )
                        1 -> ModesTab(c, ver, saved, free, level, start, post, build)
                        2 -> ServiceTab(c, ver, saved, chat, qual)
                        3 -> LogTab(c, ver, saved)
                        else -> MoreTab(store, ver, saved, lesson)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(68.dp).background(C.scope)) {
                val news =
                    listOf(
                        false,
                        false,
                        c.points > 0 && Skills.all.any { c.skill(it.id) < 3 },
                        c.mailNew > 0,
                        false,
                    )
                listOf(
                        "Смена" to Ic.home,
                        "Режимы" to Ic.modes,
                        "Служба" to Ic.team,
                        "Журнал" to Ic.log,
                        "Ещё" to Ic.gear,
                    )
                    .forEachIndexed { i, (s, d) ->
                        Column(
                            Modifier.weight(1f).fillMaxHeight().clickable { setTab(i) },
                            Arrangement.Center,
                            Alignment.CenterHorizontally,
                        ) {
                            Box {
                                Box(
                                    Modifier.size(58.dp, 32.dp)
                                        .background(
                                            if (tab == i) C.main else Color.Transparent,
                                            R18,
                                        ),
                                    Alignment.Center,
                                ) {
                                    Icon(d, 23.dp, if (tab == i) C.ink else C.dim)
                                }
                                if (news[i] && tab != i)
                                    Box(
                                        Modifier.align(Alignment.TopEnd)
                                            .padding(top = 3.dp, end = 13.dp)
                                            .size(9.dp)
                                            .background(C.main, R12)
                                    )
                            }
                            T(
                                s,
                                12.5.sp,
                                if (tab == i) C.text else C.dim,
                                bold = tab == i,
                                lines = 1,
                            )
                        }
                    }
            }
        }
    }
}

fun mln(v: Double) = "%.1f млн ₽".format(v).replace('.', ',')

/** Снимок аэропорта под сезон и время суток. Маленькие держим в памяти, большой один. */
internal object Covers {
    private val small = HashMap<String, androidx.compose.ui.graphics.ImageBitmap>()
    private var big: Pair<String, androidx.compose.ui.graphics.ImageBitmap>? = null

    fun name(a: Airport, season: Int, l: Light) =
        "cover/${a.id}${when (a.season(season)) { 3 -> 3
 1 -> 1
 else -> 0 }}${when (l) { Light.DAY -> 'd'
 Light.NIGHT -> 'n'
 else -> 'e' }}.webp"

    private fun read(ctx: android.content.Context, n: String, k: Int) =
        ctx.assets.open(n).use {
            android.graphics.BitmapFactory.decodeStream(
                    it,
                    null,
                    android.graphics.BitmapFactory.Options().also { o -> o.inSampleSize = k },
                )!!
                .asImageBitmap()
        }

    fun thumb(ctx: android.content.Context, a: Airport, season: Int, l: Light) =
        if (a.id == "own") Art.get(ctx, "own")
        else
            name(a, season, l).let { n ->
                small.getOrPut(n) {
                    if (small.size > 30) small.clear()
                    read(ctx, n, 4)
                }
            }

    fun hero(
        ctx: android.content.Context,
        a: Airport,
        season: Int,
        l: Light,
    ): androidx.compose.ui.graphics.ImageBitmap {
        if (a.id == "own") return Art.get(ctx, "own")
        val n = name(a, season, l)
        big?.let { if (it.first == n) return it.second }
        return read(ctx, n, 1).also { big = n to it }
    }
}

@Composable
private fun Chip(d: String, s: String, color: Color = C.text) =
    Row(
        Modifier.background(Color(0xD90E161D), R18).padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(d, 17.dp, color)
        Spacer(Modifier.width(6.dp))
        T(s, 14.sp, color, bold = true, lines = 1)
    }

@Composable
private fun ShiftTab(
    c: Career,
    ver: Int,
    high: androidx.compose.ui.unit.Dp,
    saved: () -> Unit,
    go: (Airport) -> Unit,
    exam: (Airport) -> Unit,
    med: () -> Unit,
    lesson: () -> Unit,
    setTab: (Int) -> Unit,
    back: Pair<Airport, () -> Unit>?,
) {
    ver.let {}
    val ctx = LocalContext.current
    val ports = World.airports + listOfNotNull(World.own)
    val a = ports.firstOrNull { it.id == c.port } ?: ports[0]
    val duty = c.duty(c.day)
    val light = c.lightOf()
    val open = c.unlocked(a)
    val due = c.examDue(a)
    val nx = c.nextExp
    val sky = if (a.retro) Light.DAY else light
    Box(Modifier.fillMaxWidth().height(high.coerceIn(220.dp, 420.dp))) {
        Image(
            Covers.hero(ctx, a, c.season, sky),
            a.name,
            Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alpha = if (open || due) 1f else 0.45f,
        )
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to C.ground.copy(alpha = 0.75f),
                        0.22f to Color.Transparent,
                        0.5f to Color.Transparent,
                        1f to C.ground,
                    )
                )
        )
        Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.background(Color(0xD90E161D), R18)
                    .padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ic.star, 17.dp, C.main)
                T(c.rank, 14.sp, bold = true, lines = 1, mod = Modifier.padding(horizontal = 6.dp))
                Bar(if (nx != null) c.exp / nx.toFloat() else 1f, C.main, Modifier.width(44.dp))
            }
            Spacer(Modifier.weight(1f))
            Chip(Ic.cash, mln(c.money))
        }
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp, vertical = 6.dp)) {
            T(a.name, 38.sp, bold = true, lines = 1)
            T(
                listOf("Летняя", "Осенняя", "Весенняя", "Зимняя")[c.season].let { s ->
                    when {
                        a.retro -> "Смена из прошлого"
                        duty == 'В' -> "$s смена, сегодня у вас выходной"
                        light == Light.NIGHT -> "$s ночная смена"
                        light == Light.DAWN -> "$s смена на рассвете"
                        light == Light.DUSK -> "$s смена на закате"
                        else -> "$s дневная смена"
                    }
                } + if (open) ". Поток ${flow(c.density(a))}" else "",
                15.5.sp,
            )
        }
    }
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 18.dp)) {
        if (back != null)
            Item(
                Ic.play,
                "Продолжить смену: ${back.first.name}",
                "Вы вышли не доиграв. Новая смена её сотрёт",
                Modifier.padding(top = 8.dp),
                click = back.second,
            )
        if (open)
            Btn(
                if (c.medDue) "Сначала медкомиссия"
                else if (duty == 'В') "Выйти сверхурочно" else "На смену",
                Modifier.fillMaxWidth().padding(top = 8.dp),
                main = true,
                h = 60.dp,
                size = 19.sp,
                icon = if (c.medDue) Ic.heart else Ic.tower,
            ) {
                if (c.medDue) med() else go(a)
            }
        // То, что меняют чаще всего: какой час и за каким местом работать.
        T("Час смены", 14.sp, C.dim, mod = Modifier.padding(top = 14.dp, bottom = 6.dp))
        Seg(listOf("График") + Flow.hours, c.hour + 1) {
            c.hour = it - 1
            saved()
        }
        if (!a.retro && a.id != "own") {
            T("Рабочие места", 14.sp, C.dim, mod = Modifier.padding(top = 12.dp, bottom = 6.dp))
            Seats(c.seats, a.role) {
                c.seats = it
                saved()
            }
            T(
                (if (c.seats == Seat.ALL) "Вы один на весь аэродром."
                else
                    "Остальное ведут коллеги. Опыта на ${(35 - 6 * Seat.list(c.seats).size)} % меньше.") +
                    (if (c.seats == Seat.ALL && Rule.AIRWAY !in c.rules)
                        " Подход подключится при опыте ${Rule.AIRWAY.exp}, Выход при ${Rule.CLIMB.exp}."
                    else ""),
                14.sp,
                C.dim,
                mod = Modifier.padding(top = 6.dp),
            )
        }
        // Не больше двух советов сразу: сначала то, что мешает работать.
        val next = ArrayList<@Composable () -> Unit>()
        val gap = Modifier.padding(top = 10.dp)
        if (!c.tutorialDone)
            next += {
                Item(
                    Ic.book,
                    "Пройдите обучение",
                    "Воронцов покажет всё за три минуты",
                    gap,
                    click = lesson,
                )
            }
        if (c.medDue)
            next += {
                Item(
                    Ic.heart,
                    "Пора на медкомиссию",
                    "Без неё не выпустят на смену. Проверят реакцию и усталость",
                    gap,
                    C.warn,
                    click = med,
                )
            }
        if (duty == 'В')
            next += {
                Item(
                    Ic.cup,
                    "Отдохнуть",
                    "Усталость упадёт на 45 %. За выход сверхурочно платят в полтора раза больше",
                    gap,
                ) {
                    c.dayOff()
                    saved()
                }
            }
        else if (c.fatigue >= 40)
            next += {
                Item(
                    Ic.bolt,
                    if (c.tired) "Вы сильно устали" else "Можно взять подмену",
                    (if (c.tired) "Борты замечаете позже, опыта дадут меньше. " else "") +
                        "Отдых за счёт коллектива, −6 к отношениям",
                    gap,
                    if (c.tired) C.warn else C.main,
                ) {
                    if (c.swap()) saved()
                }
            }
        if (due)
            next += {
                Item(
                    Ic.book,
                    "Сдать экзамен на допуск",
                    "Не обязательно, но за смены здесь будут платить на 20 % больше",
                    gap,
                ) {
                    exam(a)
                }
            }
        if (c.points > 0 && Skills.all.any { c.skill(it.id) < 3 })
            next += {
                Item(Ic.bulb, "Есть очко навыка", "Выберите в «Службе», чему научиться", gap) {
                    setTab(2)
                }
            }
        if (c.mailNew > 0)
            next += { Item(Ic.mail, "Новое письмо", "Лежит в «Журнале»", gap) { setTab(3) } }
        Chats.today(c)?.let { t ->
            next += {
                Item(Ic.chat, "В комнате отдыха разговаривают", "«${t.title}»", gap) { setTab(2) }
            }
        }
        for (x in next.take(2)) x()
        if (open && c.theme != Theme.NONE && c.mode > 0 && !a.retro)
            Item(Ic.star, c.theme.ru, c.theme.about, gap, end = {})

        Title("Аэропорты", "допусков ${ports.count { c.licensed(it) }}")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            Arrangement.spacedBy(10.dp),
        ) {
            for (p in ports) {
                val on = c.unlocked(p)
                val ex = c.examDue(p)
                val now = p.id == a.id
                Column(
                    Modifier.width(138.dp)
                        .clip(R18)
                        .background(C.panel)
                        .then(if (now) Modifier.outline(C.main) else Modifier)
                        .clickable {
                            ru.akimov.podhod.Buzz.click()
                            c.port = p.id
                            saved()
                        }
                ) {
                    Box(Modifier.fillMaxWidth().height(82.dp)) {
                        Image(
                            Covers.thumb(ctx, p, c.season, if (p.retro) Light.DAY else light),
                            null,
                            Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            alignment = BiasAlignment(0f, 0.1f),
                            alpha = if (on || ex) 1f else 0.35f,
                        )
                        if (!on)
                            Box(Modifier.fillMaxSize(), Alignment.Center) {
                                Icon(
                                    if (ex) Ic.book else Ic.lock,
                                    26.dp,
                                    if (ex) C.main else C.text,
                                )
                            }
                    }
                    Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                        T(p.name, 15.sp, bold = true, lines = 1)
                        T(
                            if (on) "Поток ${flow(c.density(p))}" else "",
                            13.sp,
                            if (ex) C.main else C.dim,
                            lines = 1,
                        )
                    }
                }
            }
        }
        T(a.about, 15.sp, C.dim, mod = Modifier.padding(top = 10.dp))
        Flow.text(a)?.let {
            T(
                "$it. Полосу ведёт ${a.call}, ${Freqs.of(a.id).tower}.",
                14.sp,
                C.dim,
                mod = Modifier.padding(top = 4.dp),
            )
        }

        Fold(
            "Настройки смены",
            (Mates.get(c.mate)?.name?.let { "С вами $it" } ?: "Без помощника") +
                ", ${c.minutes} мин, " +
                listOf("простые правила", "учимся постепенно", "всё как в жизни")[c.mode] +
                if (c.full) ", полный вылет" else ", короткий вылет",
            icon = Ic.tools,
        ) {
            T("Кто с вами", 15.sp, C.dim, mod = Modifier.padding(bottom = 6.dp))
            val crew =
                listOf<Mate?>(null) +
                    Mates.all.filter { c.exp >= it.exp && !(it.id == "vor" && "last" in c.flags) }
            crew.chunked(3).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (m in row) Btn(
                        m?.name ?: "Никто",
                        Modifier.weight(1f),
                        h = 42.dp,
                        size = 14.sp,
                        color = if (c.mate == (m?.id ?: "")) C.pick else null,
                    ) {
                        c.mate = m?.id ?: ""
                        saved()
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            T(
                Mates.get(c.mate)?.let {
                    "${it.about} Берёт на себя перрон и руление, за смену ${mln(it.price)}."
                } ?: "Всё делаете сами.",
                14.sp,
                C.dim,
            )
            if ("teach" in c.flags)
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            c.trainee = !c.trainee
                            saved()
                        }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T("Посадку и взлёт ведёт стажёр Аня", 15.sp, mod = Modifier.weight(1f))
                    Switch(c.trainee)
                }
            T("Длина смены", 15.sp, C.dim, mod = Modifier.padding(top = 14.dp, bottom = 6.dp))
            val mins = listOf(3, 5, 8)
            Seg(mins.map { "$it мин" }, mins.indexOf(c.minutes)) {
                c.minutes = mins[it]
                saved()
            }
            T("Как играть", 15.sp, C.dim, mod = Modifier.padding(top = 14.dp, bottom = 6.dp))
            Seg(listOf("Просто", "Учиться", "Как в жизни"), c.mode) {
                c.mode = it
                saved()
            }
            T(
                when (c.mode) {
                    0 -> "Только посадки, стоянки и взлёты."
                    2 ->
                        "Все правила сразу и настоящий поток этого аэропорта в выбранный час. Это тяжело."
                    else ->
                        "Правила и поток прибавляются от смены к смене, пока не дойдут до настоящих. " +
                            Rule.values()
                                .filter { it.exp > c.exp }
                                .minByOrNull { it.exp }
                                ?.let {
                                    "Следующее правило при опыте ${it.exp}: ${it.title.lowercase()}."
                                } ?: "Открыты все правила."
                },
                14.sp,
                C.dim,
                mod = Modifier.padding(top = 8.dp),
            )
            T("Вылет", 15.sp, C.dim, mod = Modifier.padding(top = 14.dp, bottom = 6.dp))
            Seg(listOf("Коротко", "Как в жизни"), if (c.full) 1 else 0) {
                c.full = it == 1
                saved()
            }
            T(
                if (c.full) "Разрешение, выталкивание с запуском, руление, исполнительный, взлёт."
                else "Вытолкнули, доехал, взлетел.",
                14.sp,
                C.dim,
                mod = Modifier.padding(top = 6.dp),
            )
        }
        Fold(
            "График на неделю",
            "Усталость ${c.fatigue} %. " +
                when (c.duty(c.day + 1)) {
                    'Н' -> "Завтра ночная смена"
                    'В' -> "Завтра выходной"
                    else -> "Завтра дневная смена"
                },
            icon = Ic.day,
        ) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(5.dp)) {
                for (i in 0..6) {
                    val k = c.duty(c.day + i)
                    val now = i == 0
                    val fg =
                        if (now) C.ink
                        else if (k == 'Н') C.dep else if (k == 'В') C.good else C.text
                    Column(
                        Modifier.weight(1f)
                            .background(if (now) C.main else C.raised, R12)
                            .padding(vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            when (k) {
                                'Н' -> Ic.moon
                                'В' -> Ic.cup
                                else -> Ic.sun
                            },
                            21.dp,
                            fg,
                        )
                        T(
                            "${c.day + i + 1}",
                            13.sp,
                            fg,
                            bold = now,
                            lines = 1,
                            mod = Modifier.padding(top = 3.dp),
                        )
                    }
                }
            }
            T(
                "Солнце — дневная смена, луна — ночная, чашка — выходной.",
                14.sp,
                C.dim,
                mod = Modifier.padding(top = 10.dp),
            )
            T("Усталость", 14.sp, C.dim, mod = Modifier.padding(top = 10.dp, bottom = 6.dp))
            Bar(
                c.fatigue / 100f,
                if (c.fatigue >= 85) C.loss else if (c.fatigue >= 60) C.warn else C.good,
                Modifier.fillMaxWidth(),
            )
        }
        T(
            if (nx != null) "Опыт ${c.exp}, следующий класс при $nx"
            else "Опыт ${c.exp}, высший класс",
            14.sp,
            C.dim,
            mod = Modifier.padding(top = 14.dp),
        )
    }
}

fun flow(d: Int) =
    listOf("", "редкий", "спокойный", "средний", "плотный", "очень плотный", "предельный")[d]

@Composable
private fun ServiceTab(
    c: Career,
    ver: Int,
    saved: () -> Unit,
    chat: (Scene) -> Unit,
    qual: (Qual) -> Unit,
) {
    ver.let {}
    T("Служба движения", 28.sp, bold = true)
    Panel(Modifier.padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Stat("Бюджет", mln(c.money), Modifier.weight(1.2f))
            Stat("Коллектив", "${c.team}", Modifier.weight(1f))
            Stat("Руководство", "${c.boss}", Modifier.weight(1f))
        }
        T(
            "С дружным коллективом меньше устаёте, довольное руководство даёт больше денег." +
                if (c.upkeep > 0) " Зарплаты за смену: ${mln(c.upkeep)}." else "",
            14.sp,
            C.dim,
            mod = Modifier.padding(top = 10.dp),
        )
    }
    val talk = Chats.today(c)
    Item(
        Ic.chat,
        "Комната отдыха",
        if (talk != null) "Разговаривают: «${talk.title}»" else "Сейчас пусто. Загляните завтра",
        Modifier.padding(top = 10.dp),
        if (talk != null) C.main else C.dim,
        end = { if (talk != null) Icon(Ic.right, 22.dp, C.dim) },
        click = if (talk != null) ({ chat(talk) }) else null,
    )
    Title("Вы")
    SkillsPart(c, saved)
    QualsPart(c, qual)
    Title("Компании")
    DealsPart(c, saved)
    OwnAirline(c, saved)
    Title("Что купить и построить")
    val st = Omsk.steps.getOrNull(c.omsk)
    Fold(
        "Омск строится",
        if (st != null) "Готово ${c.omsk} из 3. Дальше: ${st.first.lowercase()}"
        else "Всё построено",
        hot = st != null && c.money >= st.second,
        icon = Ic.crane,
    ) {
        for ((i, q) in Omsk.steps.withIndex()) Row(Modifier.padding(top = 6.dp)) {
            Icon(if (i < c.omsk) Ic.check else Ic.clock, 19.dp, if (i < c.omsk) C.good else C.dim)
            T(
                q.first + ". " + q.third,
                15.sp,
                if (i <= c.omsk) C.text else C.dim,
                mod = Modifier.padding(start = 8.dp),
            )
        }
        if (st != null)
            Btn(
                "Построить за ${st.second} млн",
                Modifier.fillMaxWidth().padding(top = 12.dp),
                on = c.money >= st.second,
                main = true,
                icon = Ic.crane,
            ) {
                if (c.build()) {
                    ru.akimov.podhod.Buzz.play?.invoke("build", 0.8f)
                    saved()
                }
            }
        else
            T(
                "Новый Омск виден на поле в карьере.",
                15.sp,
                C.dim,
                mod = Modifier.padding(top = 6.dp),
            )
    }
    for ((g, list) in Shop.all.groupBy { it.group }) {
        val can = list.count { u -> c.price(u)?.let { c.money >= it } == true }
        val left = list.count { c.price(it) != null }
        Fold(
            g,
            if (left == 0) "Всё куплено"
            else if (can > 0) "Хватает денег: $can из $left" else "Пока не хватает денег",
            icon = Ic.wrench,
        ) {
            for (u in list) {
                val l = c.lvl(u.id)
                val p = c.price(u)
                Row(
                    Modifier.padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        T(
                            u.name + if (u.levels.size > 1) ", $l из ${u.levels.size}" else "",
                            16.sp,
                            bold = true,
                        )
                        T(
                            if (p != null) u.levels[l].second
                            else
                                "Сейчас: " +
                                    u.levels.last().second.replaceFirstChar { it.lowercase() },
                            14.sp,
                            C.dim,
                        )
                    }
                    if (p == null) Icon(Ic.check, 24.dp, C.good)
                    else
                        Btn("$p млн", Modifier.width(92.dp), on = c.money >= p, main = true) {
                            if (c.buy(u)) saved()
                        }
                }
            }
        }
    }
}

@Composable
private fun LogTab(c: Career, ver: Int, saved: () -> Unit) {
    ver.let {}
    T("Журнал", 28.sp, bold = true)
    Panel(Modifier.padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Stat("Посадок", "${c.totalLanded}", Modifier.weight(1f))
            Stat("Вылетов", "${c.totalDeparted}", Modifier.weight(1f))
            Stat("Лучшая смена", "${c.best}", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth()) {
            Stat("Нарушений", "${c.losses}", Modifier.weight(1f))
            Stat("Чистых смен подряд", "${c.clean}", Modifier.weight(2f))
        }
    }
    MailPart(c, saved)
    AwardsPart(c)
    CaptainsPart(c)
    StatsPart(c)
    val rare = Fleet.types.values.filter { it.code in listOf("A124", "IL76", "BE20") }
    Title("Редкие гости")
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (t in rare) {
            val got = t.code in c.album
            Column(
                Modifier.weight(1f).background(C.panel, RoundedCornerShape(18.dp)).padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    Art.get(ctx, if (t.sprite == "amphib") "amphib_sps" else t.sprite + "_grz"),
                    null,
                    Modifier.size(76.dp),
                    alpha = if (got) 1f else 0.18f,
                )
                T(
                    if (got) t.name.substringAfter("амфибия ") else "не встречали",
                    13.sp,
                    if (got) C.text else C.dim,
                    lines = 2,
                    align = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
    val fin = Story.scenes.firstOrNull { it.id.startsWith("e_") && it.id in c.scenes }
    if (fin != null)
        T(
            "Ваша история закончилась так: ${fin.title.substringAfter(". ").lowercase()}.",
            15.sp,
            C.dep,
            mod = Modifier.padding(top = 10.dp),
        )
    Title("Последние смены")
    if (c.history.isEmpty()) T("Пока пусто. Первая запись появится после смены.", 16.sp, C.dim)
    c.history.forEach { h ->
        val p = h.split(";")
        if (p.size == 5)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val s = p[1].toIntOrNull() ?: 0
                T(
                    p[1],
                    20.sp,
                    if (s >= 72) C.good else if (s >= 50) C.warn else C.loss,
                    bold = true,
                    mod = Modifier.width(48.dp),
                )
                Column {
                    T(p[0], 16.sp)
                    T("посадок ${p[2]}, вылетов ${p[3]}, нарушений ${p[4]}", 14.sp, C.dim)
                }
            }
    }
}

@Composable
private fun MoreTab(store: Store, ver: Int, saved: () -> Unit, lesson: () -> Unit) {
    ver.let {}
    val c = store.career
    var ask by remember { mutableStateOf(false) }
    T("Ещё", 28.sp, bold = true)
    Item(
        Ic.book,
        "Пройти обучение",
        "Три минуты с Воронцовым на вышке",
        Modifier.padding(top = 12.dp),
        click = lesson,
    )
    Title("Настройки")
    Fold(
        "Звук",
        if (c.fx == 0 && c.vox == 0) "Выключен"
        else "Эффекты: ${LOUD[c.fx].lowercase()}, голоса: ${LOUD[c.vox].lowercase()}",
        icon = Ic.sound,
    ) {
        @Composable
        fun Pickers(n: String, all: List<String>, now: Int, set: (Int) -> Unit) {
            T(n, 15.sp, C.dim, mod = Modifier.padding(top = 10.dp, bottom = 6.dp))
            Seg(all, now) {
                set(it)
                saved()
            }
        }
        Pickers("Эффекты: двигатели, шины, погода", LOUD, c.fx) { c.fx = it }
        Pickers("Голоса экипажей и сюжета", LOUD, c.vox) { c.vox = it }
        Pickers("Ваши команды читает", listOf("Никто", "Мужчина", "Женщина"), c.me) { c.me = it }
        Toggle("Фон аэродрома", "Птицы днём, сверчки ночью, дождь и ветер", c.amb) {
            c.amb = !c.amb
            saved()
        }
        Toggle(
            "Голоса по сторонам",
            "В наушниках экипажи слева, машины и службы справа, вы посередине",
            c.stereo,
        ) {
            c.stereo = !c.stereo
            saved()
        }
        Toggle(
            "Системный голос",
            "Прочитает то, для чего нет записи: например, фразы с незнакомыми именами",
            c.voice,
        ) {
            c.voice = !c.voice
            saved()
        }
        Toggle(
            "Английский для иностранцев",
            "Туркиш и Чайна Саузерн отвечают на английском, как в жизни",
            c.english,
        ) {
            c.english = !c.english
            saved()
        }
    }
    Fold(
        "Во время смены",
        "Подсказки ${if (c.hints) "включены" else "выключены"}, начинать " +
            if (c.window) "в 3D" else "с карты",
        icon = Ic.tower,
    ) {
        Toggle(
            "Подсказки",
            "Строка под картой говорит, что сейчас важнее всего и почему",
            c.hints,
        ) {
            c.hints = !c.hints
            saved()
        }
        Toggle(
            "Подстройка потока",
            "Ошибаетесь — борты в карьере идут реже, справляетесь — чаще",
            c.adapt,
        ) {
            c.adapt = !c.adapt
            saved()
        }
        Toggle(
            "Начинать в 3D",
            "Смена открывается объёмным видом с вышки. Кнопка «3D» есть и на карте",
            c.window,
        ) {
            c.window = !c.window
            saved()
        }
        Toggle(
            "Вибрация",
            "Команда — щелчок, тревога — три коротких, вызов — один длинный",
            c.buzz,
        ) {
            c.buzz = !c.buzz
            saved()
        }
    }
    Fold(
        "Экран",
        (if (c.big) "Крупный шрифт" else "Обычный шрифт") +
            if (c.blind) ", цвета для дальтоников" else "",
        icon = Ic.eye,
    ) {
        Toggle("Крупный шрифт", "Все надписи больше на пятую часть", c.big) {
            c.big = !c.big
            saved()
        }
        T("Кнопки под одну руку", 15.sp, C.dim, mod = Modifier.padding(top = 10.dp, bottom = 6.dp))
        Seg(listOf("Нет", "Правая", "Левая"), c.hand) {
            c.hand = it
            saved()
        }
        T(
            "Пауза, скорость и срочные кнопки переезжают под карту, к большому пальцу.",
            14.sp,
            C.dim,
            mod = Modifier.padding(top = 6.dp),
        )
        Toggle("Вспышки молний", "Выключите, если мелькание мешает. Гром останется", c.bolts) {
            c.bolts = !c.bolts
            saved()
        }
        Toggle("Цвета для дальтоников", "Оранжевый и синий вместо красного и зелёного", c.blind) {
            c.blind = !c.blind
            saved()
        }
    }
    Fold(
        "Быстрые команды",
        if (c.fav.isEmpty()) "Не выбраны"
        else "Первыми: " + c.fav.joinToString(", ") { it.lowercase() },
        icon = Ic.cross,
    ) {
        T(
            "Когда борт выбран, эти команды встанут первыми. До четырёх.",
            14.sp,
            C.dim,
            mod = Modifier.padding(bottom = 6.dp),
        )
        for (row in FAVS.chunked(2)) Row(
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (n in row) Btn(
                n,
                Modifier.weight(1f),
                h = 44.dp,
                size = 14.sp,
                color = if (n in c.fav) C.pick else null,
            ) {
                if (!c.fav.remove(n) && c.fav.size < 4) c.fav += n
                saved()
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    Title("Справка")
    Fold("Обозначения", "Цвета и значки на поле", icon = Ic.help) { Legend() }
    Fold("Памятка", "Что делать в каждом случае", icon = Ic.log) {
        for ((a, b) in
            listOf(
                "Плашки" to
                    "Над самолётом написано, чего он ждёт. Коснитесь плашки или самолёта, и он это сделает. Белая — спокойно, жёлтая — пора, красная — ждёт слишком долго.",
                "Посадка" to
                    "Плашка у торца полосы показывает, сколько секунд осталось. Без разрешения борт уйдёт на второй круг. Если садятся двое подряд, второму разрешают, когда первый прошёл торец.",
                "Стоянка" to
                    "Коснитесь севшего борта, свободные места загорятся зелёным. Тяжёлым нужны большие места, грузовым — грузовые. Место можно выбрать заранее в очереди внизу. На пробеге экипаж не отвлекают: стоянку ему назовут, когда сойдёт с полосы.",
                "Вылет" to
                    "Разрешение, выталкивание с запуском, руление, предварительный старт. Оттуда — исполнительный и ждать или взлёт с ходу. Короткий порядок включается в «Настройках смены».",
                "Отказ на разбеге" to
                    "Время замедлится. До скорости решения — «Прекратить взлёт», после неё — «Пусть взлетает», борт вернётся без очереди.",
                "Приоритет" to
                    "О поломке, больном или буйном пассажире экипаж говорит сразу, в просьбе о посадке. Плашка такого борта цветная. Порядок: бедствие, срочность, больные с санитарными и спасателями, литерные, остальные. Кнопка «Вперёд соседа» пускает борт раньше того, кто перед ним.",
                "Небо" to
                    "Вкладка над картой. Прилетающий ждёт маршрут: короткий, средний или длинный. Каждый следующий на девять секунд дольше, вираж добавит ещё двенадцать. Улетевшему дайте набор, а у края зоны передайте его Контролю. Красная линия — на пути кто-то есть.",
                "Перемотка" to
                    "Журнал смены открывается из паузы и после разбора. Выберите момент и нажмите «Играть отсюда». В карьере каждая перемотка снимает десятую часть опыта, на уровне с ней не дают S.",
                "Риск" to
                    "Полоска вверху растёт от ошибок и медленно спадает. Дойдёт до конца — смену прервут.",
                "Взлёт" to
                    "На полосе всегда один. Если садящемуся меньше восьми секунд, ждите. После тяжёлого борта подождите, пока на плашке не исчезнет «след».",
                "Пересечь" to
                    "В Москве до другого терминала едут через полосу. Проверьте, что по ней никто не садится и не взлетает.",
                "Остановить" to
                    "Выберите рулящий самолёт: его можно придержать, чтобы пропустить другого.",
                "Очередь" to
                    "Выберите борт на прямой, и лента команд внизу листается вбок: пропустить вперёд, ускорить, отправить кружить, увести на запасной.",
                "Фразы" to
                    "Они составлены по правилам радиообмена, которые действуют с марта 2026 года. Время в игре сжато, и на вас сразу вышка, руление и перрон, поэтому для учёбы на диспетчера она не заменит тренажёр.",
                "Голос" to
                    "Нажмите «Голос» и скажите: «Сибирь 136, посадку разрешаю», «Аэрофлот 412, стоянка 7», «ЮТэйр 208, взлёт разрешаю». Если такой борт один, номер можно не называть.",
                "Чужие на поле" to
                    "Собаку, лося, человека, дрон или обломок никто не объявит. Увидели — коснитесь.",
                "Рулёжки" to
                    "Выберите борт на прямой, пока до касания больше семи секунд: у рулёжек загорятся буквы, снизу вверх от Альфы. Зелёный — успеет, жёлтый — как повезёт, красный — откажется.",
                "Маршрут пальцем" to
                    "Коснитесь рулящего борта, потом ведите от него линию по рулёжкам. Стрелки одностороннего движения действуют и здесь.",
                "Объёмный вид" to
                    "Кнопка «3D». Один палец двигает поле, два — приближают, поворачивают и наклоняют. «За бортом» — камера летит следом, один палец её крутит.",
                "Вид с вышки" to
                    "В 3D нажмите «Вышка»: палец поворачивает голову, два пальца приближают, «Бинокль» — сильное увеличение. Выбранный борт держится в середине.",
                "Кабина" to "Нажмите «За ним», потом «Кабина»: увидите посадку глазами экипажа.",
                "Масштаб" to "Два пальца — приблизить, один — сдвинуть карту.",
            )) {
            T(a, 16.sp, bold = true, mod = Modifier.padding(top = 10.dp))
            T(b, 15.sp, C.dim)
        }
    }
    Fold(
        "Правила настоящей работы",
        "Открыто ${c.rules.size} из ${Rule.values().size}",
        icon = Ic.badge,
    ) {
        for (q in Rule.values()) {
            T(
                q.title +
                    if (q in c.rules) ""
                    else if (c.mode == 0) ", выключено"
                    else ", с опыта ${q.exp}" + if (q.twist) ", не каждую смену" else "",
                16.sp,
                if (q in c.rules) C.text else C.dim,
                bold = true,
                mod = Modifier.padding(top = 8.dp),
            )
            T(q.text, 15.sp, C.dim)
        }
    }
    T(
        "Аэродромы нарисованы по схемам OpenStreetMap (© участники OpenStreetMap) и сжаты под экран. Позывные настоящих авиакомпаний, раскраска и люди придуманы. Частоты служб — из сборников и базы X-Plane (GPL). Погода «как сейчас» — данные Open-Meteo.com, позывные — The OpenSky Network. Шрифт Golos Text, значки Material Design Icons.",
        14.sp,
        C.dim,
        mod = Modifier.padding(vertical = 16.dp),
    )
    // Файл с карьерой: перенести на другой телефон или сохранить перед удалением игры.
    val ctx = LocalContext.current
    var word by remember { mutableStateOf("") }
    var sure by remember { mutableStateOf<String?>(null) }
    val out =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
        ) { u ->
            if (u != null)
                word =
                    try {
                        ctx.contentResolver.openOutputStream(u)!!.use {
                            it.write(c.save().toByteArray())
                        }
                        "Карьера сохранена в файл."
                    } catch (e: Exception) {
                        "Не получилось записать файл."
                    }
        }
    val inp =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
        ) { u ->
            if (u != null)
                try {
                    sure =
                        ctx.contentResolver.openInputStream(u)!!.use {
                            it.readBytes().decodeToString()
                        }
                } catch (e: Exception) {
                    word = "Не получилось прочитать файл."
                }
        }
    Fold("Карьера в файле", "Перенести на другой телефон или сохранить копию", icon = Ic.share) {
        Btn("Сохранить в файл", Modifier.fillMaxWidth()) { out.launch("tower-career.txt") }
        Btn("Загрузить из файла", Modifier.fillMaxWidth().padding(top = 8.dp)) {
            inp.launch(arrayOf("*/*"))
        }
        sure?.let { t ->
            T(
                "Нынешняя карьера будет заменена той, что в файле.",
                15.sp,
                C.warn,
                mod = Modifier.padding(top = 10.dp),
            )
            Btn("Заменить", Modifier.fillMaxWidth().padding(top = 8.dp), color = C.loss) {
                word = if (store.load(t)) "Карьера загружена." else "Это не файл карьеры Tower."
                sure = null
                saved()
            }
        }
        if (word.isNotEmpty()) T(word, 15.sp, C.dim, mod = Modifier.padding(top = 8.dp))
    }
    if (!ask) Btn("Начать карьеру заново", Modifier.fillMaxWidth()) { ask = true }
    else {
        T(
            "Опыт, бюджет и сюжет будут стёрты.",
            16.sp,
            C.warn,
            mod = Modifier.padding(bottom = 6.dp),
        )
        Btn("Стереть карьеру", Modifier.fillMaxWidth(), color = C.loss) {
            store.reset()
            ask = false
            saved()
        }
        Spacer(Modifier.height(6.dp))
        Btn("Оставить", Modifier.fillMaxWidth()) { ask = false }
    }
}

private val LOUD = listOf("Нет", "Тихо", "Средне", "Громко")

/** Что значат цвета и значки. Открывается и во время смены. */
/** Рабочие места: любое сочетание, хотя бы одно. */
@Composable
private fun Seats(now: Int, role: String, set: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (row in
            listOf(listOf(Seat.DEL, Seat.GND, Seat.TWR), listOf(Seat.APP, Seat.DEP, null))) Row(
            Modifier.fillMaxWidth(),
            Arrangement.spacedBy(6.dp),
        ) {
            for (q in row) {
                val on = if (q == null) now == Seat.ALL else now and q.bit != 0
                Column(
                    Modifier.weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(R14)
                        .background(if (on) C.pick else C.panel)
                        .clickable {
                            ru.akimov.podhod.Buzz.click()
                            if (q == null) set(if (on) Seat.TOWER else Seat.ALL)
                            else (now xor q.bit).let { if (it != 0) set(it) }
                        }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    Arrangement.Center,
                ) {
                    T(
                        if (q == null) "Все сразу" else if (q == Seat.TWR) role else q.ru,
                        15.sp,
                        if (on) C.ink else C.text,
                        bold = true,
                        lines = 1,
                    )
                    T(
                        when (q) {
                            Seat.DEL -> "разрешения"
                            Seat.GND -> "перрон"
                            Seat.TWR -> "полоса"
                            Seat.APP -> "прилёт в небе"
                            Seat.DEP -> "вылет в небе"
                            null -> "пять мест"
                        },
                        12.sp,
                        if (on) C.ink else C.dim,
                        lines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun Legend() {
    @Composable
    fun Tag(bg: Color, fg: Color, s: String, about: String) =
        Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(92.dp)
                    .background(bg, RoundedCornerShape(8.dp))
                    .padding(vertical = 5.dp),
                Alignment.Center,
            ) {
                T(s, 14.sp, fg, bold = true, lines = 1)
            }
            T(about, 15.sp, mod = Modifier.padding(start = 12.dp).weight(1f))
        }
    @Composable
    fun Sign(d: String, bg: Color, about: String) =
        Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).background(bg, R12), Alignment.Center) {
                Icon(d, 23.dp, C.ink)
            }
            T(about, 15.sp, mod = Modifier.padding(start = 12.dp).weight(1f))
        }
    T("Плашка над самолётом", 14.sp, C.dim, mod = Modifier.padding(bottom = 2.dp))
    Tag(Color.White, C.ink, "Белая", "Есть просьба, время терпит")
    Tag(Color(0xFFFFC23D), C.ink, "Жёлтая", "Пора ответить")
    Tag(Color(0xFFE5483B), Color.White, "Красная", "Ждёт слишком долго или вот-вот сядет")
    Tag(Color(0xFFD2601A), Color.White, "Оранжевая", "Больной, санитарный, спасатели")
    Tag(Color(0xFF6B4BC2), Color.White, "Лиловая", "Литерный рейс")
    Tag(Color(0xFF9A6A12), Color.White, "Горчичная", "Буйный пассажир, очередь обычная")
    T("Карточки внизу", 14.sp, C.dim, mod = Modifier.padding(top = 10.dp, bottom = 2.dp))
    Sign(Ic.land, C.arr, "Бежевая — прилетает. Полоска показывает, сколько осталось")
    Sign(Ic.take, C.dep, "Голубая — улетает. Полоска показывает, сколько ждёт")
    Sign(Ic.warn, C.warn, "Оранжевая — беда на борту или машина у полосы")
    Sign(Ic.heli, C.good, "Зелёная — вертолёт или малый самолёт")
    T("На поле", 14.sp, C.dim, mod = Modifier.padding(top = 10.dp, bottom = 2.dp))
    Sign(Ic.park, C.good, "Зелёное место подходит выбранному самолёту")
    Sign(Ic.clock, C.text, "Кольцо у стоянки — сколько ещё обслуживать")
}

@Composable
private fun Toggle(name: String, about: String, on: Boolean, flip: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(
                onClick = {
                    ru.akimov.podhod.Buzz.click()
                    flip()
                }
            )
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            T(name, 16.sp, bold = true)
            T(about, 14.sp, C.dim)
        }
        Switch(on)
    }
}

@Composable
private fun ReportScreen(
    audio: Audio,
    sim: Sim,
    pay: Career.Pay?,
    record: String?,
    news: List<String>,
    code: String?,
    watch: (Clip) -> Unit,
    more: List<Pair<String, () -> Unit>> = emptyList(),
    close: () -> Unit,
) {
    val r = sim.rep
    LaunchedEffect(sim) {
        if (sim.z.heard.not()) {
            sim.z.heard = true
            audio.fx(if (r.score >= 60) "win" else "lose", 0.7f)
        }
    }
    BackHandler(onBack = close)
    Page(if (pay != null) "Сдать смену" else "Готово", close) {
        val tone = if (r.score >= 72) C.good else if (r.score >= 50) C.warn else C.loss
        Row(
            Modifier.fillMaxWidth().padding(bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(112.dp), Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                    val w =
                        androidx.compose.ui.graphics.drawscope.Stroke(
                            11.dp.toPx(),
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    drawArc(C.raised, 0f, 360f, false, style = w)
                    drawArc(tone, -90f, 360f * r.score.coerceIn(1, 100) / 100f, false, style = w)
                }
                T("${r.score}", 34.sp, bold = true)
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                T("${sim.airport.name}, разбор смены", 14.sp, C.dim)
                T(r.grade, 24.sp, tone, bold = true)
            }
        }
        if (record != null)
            Row(
                Modifier.fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .background(C.main, R18)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ic.medal, 24.dp, C.ink)
                T(record, 16.sp, C.ink, bold = true, mod = Modifier.padding(start = 10.dp))
            }
        if (more.isNotEmpty())
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
                for ((n, f) in more) Btn(n, Modifier.weight(1f), h = 50.dp, size = 15.sp, click = f)
            }
        if (pay != null)
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
                for ((d, a, b) in
                    listOf(
                        Triple(Ic.star, "+${pay.exp}", "опыт"),
                        Triple(Ic.cash, "+${mln(pay.money)}", "бюджет"),
                        Triple(Ic.bolt, "+${pay.fatigue} %", "усталость"),
                    )) Column(
                    Modifier.weight(1f)
                        .background(C.panel, R18)
                        .padding(horizontal = 12.dp, vertical = 11.dp)
                ) {
                    Icon(d, 21.dp, C.main)
                    T(a, 17.sp, bold = true, lines = 1, mod = Modifier.padding(top = 5.dp))
                    T(b, 13.sp, C.dim)
                }
            }
        Panel(Modifier.padding(bottom = 10.dp)) {
            for ((n, v) in listOf("Безопасность" to r.safety, "Скорость работы" to r.flow)) {
                Row(Modifier.padding(vertical = 3.dp)) {
                    T(n, 15.sp, mod = Modifier.weight(1f))
                    T("$v", 15.sp, bold = true)
                }
                Bar(
                    v / 100f,
                    if (v >= 72) C.good else if (v >= 50) C.warn else C.loss,
                    Modifier.fillMaxWidth().padding(bottom = 4.dp),
                )
            }
        }
        Panel {
            Line("Посадок", r.landed)
            Line("Вылетов", r.departed)
            if (r.danger > 0) Line("Полоса занята перед садящимся", r.danger, true)
            if (r.serious > 0) Line("Опасные случаи", r.serious, true)
            if (r.goAround > 0) Line("Уходы на второй круг", r.goAround)
            if (r.wake > 0) Line("Взлёт в спутном следе", r.wake, true)
            if (r.missed + r.caught > 0) Line("Ошибок экипажа поймано", r.caught)
            if (r.missed > 0) Line("Ошибок экипажа пропущено", r.missed, true)
            if (r.tail > 0) Line("Работа с попутным ветром", r.tail, true)
            if (r.slotOk > 0) Line("Слоты выдержаны", r.slotOk)
            if (r.slotLate > 0) Line("Слоты потеряны", r.slotLate, true)
            if (r.planAll > 0) Line("Вылеты по плану, из ${r.planAll}", r.planOk)
            if (r.handover >= 0) Line("Доклад при сдаче, из 5", r.handover, r.handover < 3)
            if (sim.has(Rule.MOOD))
                Line("Настроение пассажиров", r.mood.coerceIn(0, 100), r.mood < 60)
            if (r.diverted > 0) Line("Ушли на запасной", r.diverted, true)
            if (sim.u.due > 0)
                Line(
                    "На стоянке по расписанию, из ${sim.u.due}",
                    sim.u.inTime,
                    sim.u.inTime * 2 < sim.u.due,
                )
            if (r.late >= 5) Line("Борты ждали сверх нормы, с", r.late.toInt())
            if (r.rewinds > 0) Line("Перемоток", r.rewinds)
            if (r.danger + r.serious + r.wake + r.missed + r.tail == 0)
                T("Ни одного нарушения.", 16.sp, C.good, mod = Modifier.padding(top = 6.dp))
        }
        if (sim.w.ends.isNotEmpty()) {
            Title("Что стало с рейсами")
            for ((t, ok) in sim.w.ends) Row(Modifier.padding(vertical = 5.dp)) {
                Icon(if (ok) Ic.check else Ic.clock, 20.dp, if (ok) C.good else C.warn)
                T(t, 16.sp, mod = Modifier.weight(1f).padding(start = 10.dp))
            }
        }
        if (pay != null && !r.stopped) {
            Title("На завтра")
            for (t in sim.w.tomorrow()) T(t, 16.sp, mod = Modifier.padding(vertical = 4.dp))
        }
        for (s in news) Item(
            if (s.startsWith("Награда")) Ic.medal else if ("исьмо" in s) Ic.mail else Ic.bulb,
            s,
            "",
            Modifier.padding(top = 8.dp),
            end = {},
        )
        if (sim.z.cine != null)
            Btn(
                "Лучшая посадка: кино",
                Modifier.fillMaxWidth().padding(top = 10.dp),
                h = 54.dp,
                icon = Ic.film,
            ) {
                watch(sim.z.cine!!)
            }
        if (sim.z.whys.isNotEmpty()) {
            Title("Что можно было сделать иначе")
            for (w in sim.z.whys.take(8)) Row(Modifier.padding(vertical = 4.dp)) {
                T(
                    "${w.t.toInt() / 60}:${"%02d".format(w.t.toInt() % 60)}",
                    16.sp,
                    C.main,
                    bold = true,
                    mod = Modifier.width(48.dp),
                )
                T(w.text, 16.sp, mod = Modifier.weight(1f))
            }
        }
        if (sim.film.size > 20)
            Btn(
                "Журнал: пересмотреть и переиграть",
                Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = Ic.log,
            ) {
                watch(Clip("Журнал", "", -1.0, emptySet()))
            }
        if (code != null) {
            val clip = androidx.compose.ui.platform.LocalClipboardManager.current
            var ok by remember { mutableStateOf(false) }
            Btn(
                if (ok) "Код скопирован" else "Скопировать код этой смены",
                Modifier.fillMaxWidth().padding(top = 8.dp),
                icon = Ic.share,
            ) {
                clip.setText(androidx.compose.ui.text.AnnotatedString(code))
                ok = true
            }
            if (ok)
                T(
                    "Отправьте его другу. У него будут те же условия и те же первые борты.",
                    14.sp,
                    C.dim,
                    mod = Modifier.padding(top = 4.dp),
                )
        }
        val slow =
            r.react
                .filter { it.value[1] > 0 }
                .map { it.key.ru to it.value[0] / it.value[1] }
                .sortedByDescending { it.second }
        if (slow.isNotEmpty() && !r.calm)
            Panel(Modifier.padding(top = 10.dp)) {
                T("Сколько ждали вашего ответа", 15.sp, C.dim)
                for ((n, v) in slow.take(4)) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    T(n, 16.sp, mod = Modifier.weight(1f))
                    T("${"%.1f".format(v).replace('.', ',')} с", 16.sp, bold = true)
                }
            }
        if (r.clips.isNotEmpty()) {
            Title("Записи нарушений")
            r.clips.forEach { k ->
                Row(
                    Modifier.fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .background(C.panel, RoundedCornerShape(18.dp))
                        .clickable { watch(k) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T(k.title, 16.sp, mod = Modifier.weight(1f))
                    T("Смотреть", 15.sp, C.main, bold = true, mod = Modifier.padding(start = 10.dp))
                }
            }
        }
        if (r.notes.isNotEmpty()) {
            Title("Из журнала")
            r.notes.forEach { T(it, 16.sp, mod = Modifier.padding(vertical = 4.dp)) }
        }
    }
}

@Composable
private fun RuleScreen(rules: List<Rule>, go: () -> Unit, back: () -> Unit) {
    BackHandler(onBack = back)
    Page("Понятно, на смену", go) {
        T(if (rules.size == 1) "Новое правило" else "Новые правила", 28.sp, bold = true)
        for (r in rules) Panel(Modifier.padding(top = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Badge(Ic.bulb)
                T(r.title, 19.sp, bold = true, mod = Modifier.padding(start = 12.dp))
            }
            T(r.text, 16.sp, mod = Modifier.padding(top = 10.dp))
        }
        T(
            "Все правила собраны в разделе «Ещё».",
            14.sp,
            C.dim,
            mod = Modifier.padding(vertical = 12.dp),
        )
    }
}

@Composable
private fun HandoverScreen(sim: Sim, close: () -> Unit) {
    val facts = remember(sim) { sim.facts() }
    val said = remember(sim) { mutableStateListOf(*Array(facts.size) { false }) }
    var checked by remember(sim) { mutableStateOf(false) }
    fun done() {
        if (checked) close()
        else {
            checked = true
            val n = facts.indices.count { said[it] == facts[it].second }
            sim.rep.handover = n
            sim.rep.bonus += n - 3
        }
    }
    BackHandler { done() }
    Page(if (checked) "К разбору" else "Смену сдал", { done() }) {
        T("Сдача смены", 28.sp, bold = true)
        T(
            if (checked) "Зелёным отмечено верное."
            else "Что вы передадите сменщику? Отметьте только правду.",
            16.sp,
            C.dim,
            mod = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )
        facts.forEachIndexed { i, (t, ok) ->
            val right = said[i] == ok
            Row(
                Modifier.fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (said[i]) C.pick else C.panel)
                    .clickable(enabled = !checked) {
                        ru.akimov.podhod.Buzz.click()
                        said[i] = !said[i]
                    }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(26.dp)
                        .background(if (said[i]) C.ink else C.raised, RoundedCornerShape(8.dp)),
                    Alignment.Center,
                ) {
                    if (said[i]) Icon(Ic.check, 20.dp, C.pick)
                }
                T(
                    t,
                    17.sp,
                    if (said[i]) C.ink else C.text,
                    mod = Modifier.weight(1f).padding(start = 12.dp),
                )
                if (checked)
                    T(
                        if (right) "верно" else if (ok) "забыли сказать" else "неправда",
                        15.sp,
                        if (right) (if (said[i]) Color(0xFF1D7A46) else C.good)
                        else if (said[i]) Color(0xFFB3261E) else C.loss,
                        bold = true,
                    )
            }
        }
    }
}

@Composable
private fun ReplayScreen(
    audio: Audio,
    sim: Sim,
    light: Light,
    season: Int,
    clip: Clip,
    close: () -> Unit,
) {
    val scene = remember(sim) { FieldScene(sim, light).also { it.season = season } }
    val cine = clip === sim.z.cine
    val three = sim.airport.id != "own"
    val t0 = clip.frames.firstOrNull()?.t ?: 0.0
    val t1 = clip.frames.lastOrNull()?.t ?: 1.0
    var u by remember(clip) { mutableDoubleStateOf(t0) }
    var u0 = t0
    var gl by remember { mutableStateOf<GlField?>(null) }
    var saidShot by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    var win by remember { mutableStateOf(cine && three) }
    var play by remember(clip) { mutableStateOf(true) }
    DisposableEffect(clip, play) { onDispose { audio.calm() } }
    val full = clip.who.isEmpty() && clip.at < 0
    LaunchedEffect(clip, play) {
        var last = withFrameNanos { it }
        while (play) {
            val now = withFrameNanos { it }
            u += ((now - last) / 1e9).coerceIn(0.0, 0.1) * if (full) 6.0 else if (cine) 0.9 else 1.4
            last = now
            if (cine) {
                val was = u0
                u0 = u
                val prop =
                    clip.frames
                        .first()
                        .marks
                        .firstOrNull { it.id in clip.who }
                        ?.sprite
                        ?.substringBefore('|') in setOf("prop", "ga", "il14", "li2", "il18")
                audio.loop(
                    if (prop) "prop_l" else "taxi_l",
                    (0.7 - kotlin.math.abs(u - clip.at) * 0.055).toFloat().coerceIn(0.1f, 0.6f),
                    0f,
                    if (u < clip.at) 0.82f else 1f,
                )
                if (was < clip.at && u >= clip.at) {
                    audio.fx("screech", 0.9f)
                    if (!prop) audio.fx("reverse", 0.9f)
                }
            }
            if (u >= t1) {
                u = t1
                kotlinx.coroutines.delay(900)
                last = withFrameNanos { it }
                u = t0
            }
        }
    }
    BackHandler(onBack = close)
    Column(
        Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        ReplayView(sim, scene, clip, u, Modifier.weight(1f).fillMaxWidth(), win, cine) { gl = it }
        Column(Modifier.fillMaxWidth().background(C.panel).padding(14.dp)) {
            val now = u
            val left = now - clip.at
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(clip.title, 19.sp, bold = true, mod = Modifier.weight(1f))
                if (win && !full || cine)
                    Btn("Снимок", Modifier.padding(end = 6.dp), h = 40.dp, size = 14.sp) {
                        gl?.grab { b ->
                            audio.fx("shutter", 0.8f)
                            saidShot = if (b == null) "" else Shots.save(ctx, b)
                        }
                    }
                if (three && !full)
                    Btn(if (win) "Карта" else "3D", h = 40.dp, size = 14.sp) { win = !win }
            }
            if (full)
                T("${now.toInt() / 60}:${"%02d".format(now.toInt() % 60)} от начала", 14.sp, C.dim)
            else if (cine)
                T(
                    if (saidShot.isNotEmpty()) saidShot
                    else if (left < 0) "До касания ${(-left).toInt() + 1} с" else "Касание",
                    14.sp,
                    if (saidShot.isNotEmpty()) C.good else C.dim,
                )
            else
                T(
                    if (saidShot.isNotEmpty()) saidShot
                    else if (left < 0) "За ${(-left).toInt() + 1} с до нарушения" else "Нарушение",
                    14.sp,
                    if (left < 0) C.dim else C.loss,
                    bold = true,
                )
            Box(
                Modifier.fillMaxWidth().height(40.dp).pointerInput(clip) {
                    awaitEachGesture {
                        var c = awaitFirstDown()
                        play = false
                        while (true) {
                            u = t0 + (c.position.x / size.width).coerceIn(0f, 1f) * (t1 - t0)
                            c.consume()
                            val e =
                                awaitPointerEvent().changes.firstOrNull { it.id == c.id } ?: break
                            if (!e.pressed) break
                            c = e
                        }
                    }
                },
                Alignment.CenterStart,
            ) {
                val f = if (t1 > t0) ((u - t0) / (t1 - t0)).toFloat().coerceIn(0f, 1f) else 0f
                Box(
                    Modifier.fillMaxWidth()
                        .height(6.dp)
                        .background(C.raised, RoundedCornerShape(12.dp))
                )
                Box(
                    Modifier.fillMaxWidth(f.coerceAtLeast(0.001f))
                        .height(6.dp)
                        .background(C.arr, RoundedCornerShape(12.dp))
                )
                Row(Modifier.fillMaxWidth()) {
                    if (f > 0.02f) Spacer(Modifier.weight(f))
                    Box(
                        Modifier.size(20.dp)
                            .background(C.main, androidx.compose.foundation.shape.CircleShape)
                    )
                    if (f < 0.98f) Spacer(Modifier.weight(1f - f))
                }
            }
            if (clip.lesson.isNotEmpty())
                T(clip.lesson, 16.sp, mod = Modifier.padding(bottom = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn("◀", Modifier.weight(0.6f)) {
                    play = false
                    u = (u - if (full) 5.0 else 0.6).coerceAtLeast(t0)
                }
                Btn(if (play) "Пауза" else "Пуск", Modifier.weight(1f)) { play = !play }
                Btn("▶", Modifier.weight(0.6f)) {
                    play = false
                    u = (u + if (full) 5.0 else 0.6).coerceAtMost(t1)
                }
                Btn("К разбору", Modifier.weight(1.2f), main = true, click = close)
            }
        }
    }
}

@Composable
private fun Line(n: String, v: Int, bad: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        T(n, 16.sp, mod = Modifier.weight(1f))
        T("$v", 17.sp, if (bad) C.loss else C.text, bold = true)
    }
}

@Composable
private fun SceneScreen(s: Scene, c: Career, audio: Audio, end: (Reply?) -> Unit) {
    val beats = remember(s) { s.beats(c) }
    var n by remember(s) { mutableIntStateOf(1) }
    var picked by remember(s) { mutableStateOf<Reply?>(null) }
    var after by remember(s) { mutableIntStateOf(1) }
    val scroll = rememberScrollState()
    LaunchedEffect(n, after, picked) {
        kotlinx.coroutines.delay(40)
        scroll.animateScrollTo(scroll.maxValue)
    }
    val p = picked
    LaunchedEffect(n, after, picked) {
        val b = if (p == null) beats.getOrNull(n - 1) else p.then.getOrNull(after - 1)
        if (b != null) audio.tell(b.text) else audio.quiet()
    }
    DisposableEffect(s) { onDispose { audio.quiet() } }
    val ctx = LocalContext.current
    val port = World.airports.firstOrNull { it.id == c.port } ?: World.airports[0]
    Column(
        Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Box(Modifier.fillMaxWidth().height(168.dp)) {
            Image(
                Covers.hero(ctx, port, c.season, Light.DUSK),
                null,
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier.fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to C.ground.copy(alpha = 0.6f),
                            0.35f to Color.Transparent,
                            1f to C.ground,
                        )
                    )
            )
            T(
                s.title,
                28.sp,
                bold = true,
                mod = Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp),
            )
        }
        Column(
            Modifier.weight(1f).verticalScroll(scroll).padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            beats.take(n).forEach { BeatView(it) }
            if (p != null) {
                BeatView(Beat("Вы", p.text))
                p.then.take(after).forEach { BeatView(it) }
                if (after >= p.then.size && p.effect.isNotEmpty())
                    T(p.effect, 15.sp, C.dep, mod = Modifier.padding(top = 10.dp))
            }
        }
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                n < beats.size -> Btn("Дальше", Modifier.fillMaxWidth(), h = 54.dp) { n++ }
                p == null && s.replies.isNotEmpty() ->
                    s.replies.forEach { r ->
                        Btn(r.text, Modifier.fillMaxWidth()) {
                            picked = r
                            after = 1
                        }
                    }
                p != null && after < p.then.size ->
                    Btn("Дальше", Modifier.fillMaxWidth(), h = 54.dp) { after++ }
                else ->
                    Btn(
                        if (s.id == "s1") "Сесть к пульту" else "Продолжить",
                        Modifier.fillMaxWidth(),
                        main = true,
                    ) {
                        end(p)
                    }
            }
        }
    }
}

@Composable
private fun BeatView(b: Beat) {
    if (b.who.isEmpty()) T(b.text, 16.sp, C.dim, mod = Modifier.padding(vertical = 8.dp))
    else {
        val me = b.who == "Вы"
        Column(
            Modifier.fillMaxWidth().padding(vertical = 5.dp),
            horizontalAlignment = if (me) Alignment.End else Alignment.Start,
        ) {
            Row(
                Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!me) {
                    Icon(Ic.person, 17.dp, C.main)
                    Spacer(Modifier.width(5.dp))
                }
                T(b.who, 14.sp, if (me) C.dep else C.main, bold = true)
            }
            Box(
                Modifier.padding(start = if (me) 40.dp else 0.dp, end = if (me) 0.dp else 40.dp)
                    .background(
                        if (me) C.dep else C.panel,
                        RoundedCornerShape(
                            20.dp,
                            20.dp,
                            if (me) 6.dp else 20.dp,
                            if (me) 20.dp else 6.dp,
                        ),
                    )
                    .padding(horizontal = 15.dp, vertical = 11.dp)
            ) {
                T(b.text, 17.sp, if (me) C.ink else C.text)
            }
        }
    }
}
