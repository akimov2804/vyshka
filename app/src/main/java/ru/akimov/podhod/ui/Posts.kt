package ru.akimov.podhod.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import ru.akimov.podhod.Audio
import ru.akimov.podhod.Buzz
import ru.akimov.podhod.engine.*

/** Другие рабочие места: у каждого свой экран и свой счёт. */
class Post5(val id: String, val name: String, val about: String, val rules: List<String>)

val POSTS =
    listOf(
        Post5(
            "app",
            "Подход",
            "Собрать прилетающих со всех сторон в одну цепочку и вывести вылетевших.",
            listOf(
                "Коснитесь самолёта, потом места на карте: он полетит туда. Прилетающих ведите к белому пунктиру перед полосой.",
                "Высоту дают кнопками. Чтобы попасть на прямую, нужно снизиться до 900 метров.",
                "Кнопка «Заход» отправляет борт на прямую, когда он рядом с пунктиром. На прямой нажмите «Вышке», иначе он уйдёт на второй круг.",
                "Между бортами держите десять километров в стороны или триста метров по высоте. На прямой хватает пяти. Тонкий круг у выбранного борта — те самые десять. Жёлтая линия между двумя — скоро сойдутся.",
                "Вылетевшим нажмите «На выход». Выходить надо выше 2500 метров.",
            ),
        ),
        Post5(
            "del",
            "Деливери",
            "Выдать разрешения на вылет и проверить, что экипаж записал всё верно.",
            listOf(
                "Экипаж называет город. По схеме найдите точку выхода и высоту для неё.",
                "Рабочая полоса написана сверху, посреди смены она может смениться.",
                "Код ответчика берите из полоски, рядом будут похожие.",
                "Экипаж повторит разрешение. Сверьте каждое слово: иногда он ошибается.",
            ),
        ),
        Post5(
            "chief",
            "Старший смены",
            "Восемь часов, шесть человек, четыре пульта. Кого куда посадить и кому дать отдохнуть.",
            listOf(
                "На каждом пульте должен быть хотя бы один человек. Точки показывают нагрузку на этот час.",
                "Люди устают за пультом и отдыхают без него. Уставшие работают хуже, а потом засыпают.",
                "Двое в ссоре мешают друг другу, если сидят рядом.",
                "Иногда придётся решать, и вас запомнят по этим решениям.",
            ),
        ),
        Post5(
            "phrase",
            "Тренажёр фразеологии",
            "Собрать команду из слов в том порядке, в каком её говорят в эфир.",
            listOf(
                "Прочитайте, что происходит, и нажимайте слова по порядку. Два лишних слова в эфире не говорят."
            ),
        ),
    )

@Composable
fun PostScreen(p: Post5, c: Career, audio: Audio, close: () -> Unit) {
    var go by remember { mutableStateOf(false) }
    var level by remember { mutableIntStateOf(2) }
    var end by remember { mutableStateOf<Pair<Int, List<String>>?>(null) }
    var gained by remember { mutableIntStateOf(0) }
    var n by remember { mutableIntStateOf(0) }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    fun done(score: Int, l: List<String>) {
        gained = c.post(p.id, score)
        end = score to l
    }
    val e = end
    if (e != null) {
        BackHandler(onBack = close)
        Page("Готово", close) {
            T(p.name, 16.sp, C.dim)
            T(
                if (e.first >= 90) "Отличная работа"
                else if (e.first >= 70) "Хорошая работа"
                else if (e.first >= 45) "Справились" else "Тяжёлый день",
                30.sp,
                if (e.first >= 70) C.good else if (e.first >= 45) C.warn else C.loss,
                bold = true,
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Stat("Итог", "${e.first}", Modifier.weight(1f))
                Stat("Лучший", "${c.posts[p.id] ?: 0}", Modifier.weight(1f))
                Stat("Опыт", "+$gained", Modifier.weight(1f))
            }
            for (s in e.second) T(s, 16.sp, mod = Modifier.padding(vertical = 4.dp))
            Btn("Ещё раз", Modifier.fillMaxWidth().padding(top = 14.dp)) {
                end = null
                n++
            }
        }
        return
    }
    if (!go) {
        BackHandler(onBack = close)
        Page("Начать", { go = true }) {
            T(p.name, 30.sp, bold = true)
            T(p.about, 17.sp, C.dim, mod = Modifier.padding(top = 4.dp, bottom = 10.dp))
            for (r in p.rules) Panel(Modifier.padding(bottom = 8.dp)) { T(r, 16.sp) }
            if (p.id == "app") {
                T("Поток", 15.sp, C.dim, mod = Modifier.padding(top = 4.dp, bottom = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Редкий", "Средний", "Плотный", "Час пик").forEachIndexed { i, s ->
                        Btn(
                            s,
                            Modifier.weight(1f),
                            h = 44.dp,
                            size = 14.sp,
                            color = if (level == i + 1) C.pick else null,
                        ) {
                            level = i + 1
                        }
                    }
                }
            }
            T(
                "Дают немного опыта, день карьеры не тратится.",
                14.sp,
                C.dim,
                mod = Modifier.padding(top = 10.dp),
            )
        }
        return
    }
    key(n) {
        when (p.id) {
            "app" -> ApproachPlay(level, audio, close) { s, l -> done(s, l) }
            "del" -> DeliveryPlay(close) { s, l -> done(s, l) }
            "chief" -> ChiefPlay(close) { s, l -> done(s, l) }
            else -> PhrasePlay(close) { s, l -> done(s, l) }
        }
    }
}

@Composable
private fun Head5(
    title: String,
    sub: String,
    warn: Boolean,
    paused: Boolean?,
    pause: () -> Unit,
    quit: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .height((54 * C.scale).dp)
            .background(C.panel)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Btn("✕", Modifier.width(44.dp), h = 44.dp, click = quit)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            T(title, 18.sp, bold = true, lines = 1)
            T(sub, 13.sp, if (warn) C.warn else C.dim, lines = 1)
        }
        if (paused != null)
            Btn(
                if (paused) "▶" else "II",
                Modifier.width(52.dp),
                h = 44.dp,
                main = paused,
                click = pause,
            )
    }
}

/** Вопрос перед выходом: одно касание не должно стирать смену. */
@Composable
private fun Leave(stay: () -> Unit, out: () -> Unit) {
    Shade {
        Panel(Modifier.padding(20.dp)) {
            T("Уйти с рабочего места?", 22.sp, bold = true)
            T("Результат не сохранится.", 16.sp, C.dim, mod = Modifier.padding(vertical = 10.dp))
            Btn("Остаться", Modifier.fillMaxWidth(), main = true, click = stay)
            Spacer(Modifier.height(8.dp))
            Btn("Уйти", Modifier.fillMaxWidth(), click = out)
        }
    }
}

internal val marks =
    mapOf(
        "АФЛ" to "svr",
        "СБИ" to "vlg",
        "СВР" to "zar",
        "СДМ" to "mrd",
        "ПБД" to "ynt",
        "ЮТА" to "tga",
        "ЛЛМ" to "yml",
        "АЗО" to "azm",
        "АУЛ" to "aul",
        "ВАС" to "kur",
        "ТХИ" to "ant",
        "ЦСН" to "lng",
    )

@Composable
private fun ApproachPlay(
    level: Int,
    audio: Audio,
    close: () -> Unit,
    end: (Int, List<String>) -> Unit,
) {
    val g = remember { Approach(level, 240.0, System.nanoTime()) }
    var tick by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var quit by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        var acc = 0.0
        var al = 0
        var heard = -1.0
        while (true) {
            for ((q, t) in g.log.filter { it.first > heard }) {
                heard = q
                if (t.startsWith("Вы: ")) audio.line(Who.ATC, "", t.substring(4))
                else audio.line(Who.PILOT, t.substringBefore(":"), t.substringAfter(": "))
            }
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1e9).coerceIn(0.0, 0.1)
            last = now
            if (!paused && !quit) {
                acc += dt
                while (acc > 0.03) {
                    g.step(0.03)
                    acc -= 0.03
                }
            }
            if (g.alert != al) {
                al = g.alert
                audio.alert()
                Buzz.alarm()
            }
            tick++
            if (g.over) {
                end(
                    g.score,
                    listOf("Посажено: ${g.landed}", "Выведено из зоны: ${g.out}") +
                        (if (g.missed > 0) listOf("Ушли на второй круг: ${g.missed}")
                        else emptyList()) +
                        (if (g.close > 0) listOf("Сближений меньше нормы: ${g.close}")
                        else listOf("Ни одного сближения.")) +
                        g.notes.take(8),
                )
                break
            }
        }
    }
    BackHandler { quit = !quit }
    val top: @Composable () -> Unit = {
        tick.let {}
        val left = max(0.0, g.length - g.time).toInt()
        Head5(
            "Подход  ${left / 60}:${"%02d".format(left % 60)}",
            if (g.pairs.any { it.first.alarm > 0 }) "Сближение! Разведите борты"
            else if (left == 0) "Новых нет, доведите оставшихся"
            else "Посажено ${g.landed}, выведено ${g.out}, полоса ${g.runway}",
            g.pairs.any { it.first.alarm > 0 },
            paused,
            { paused = !paused },
        ) {
            quit = true
        }
    }
    Box(Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing)) {
        ApproachBody(g, tick, Modifier.fillMaxSize(), top)
        if (quit) Leave({ quit = false }, close)
    }
}

/** Карта зоны и команды. Время двигает тот, кто этот экран показывает. */
@Composable
fun ApproachBody(g: Approach, tick: Int, mod: Modifier, head: (@Composable () -> Unit)? = null) {
    var sel by remember { mutableStateOf<Int?>(null) }
    if (g.get(sel) == null && sel != null) sel = null
    BackHandler(enabled = sel != null) { sel = null }
    val tm = rememberTextMeasurer(0)
    val ctx = LocalContext.current
    val pen = remember { ScreenPen(tm, ctx) }
    val bg = remember { Art.get(ctx, "region") }
    val a = g.get(sel)
    tick.let {}
    BoxWithConstraints(mod.background(C.ground)) {
        val wide = maxWidth > maxHeight
        val map: @Composable (Modifier) -> Unit = { mod ->
            Canvas(
                mod.clipToBounds().background(Color(0xFF3F6B3E)).pointerInput(Unit) {
                    detectTapGestures { o ->
                        val k = min(size.width / g.w, size.height / g.h)
                        val x = (o.x - (size.width - g.w * k) / 2) / k
                        val y = (o.y - (size.height - g.h * k) / 2) / k
                        val near =
                            g.list.filter { !it.gone }.minByOrNull { hypot(it.x - x, it.y - y) }
                        val cur = g.get(sel)
                        if (near != null && near !== cur && hypot(near.x - x, near.y - y) < 2.4) {
                            sel = near.id
                            Buzz.tap()
                        } else if (cur != null) {
                            g.fly(cur, x.coerceIn(0.5, g.w - 0.5), y.coerceIn(0.5, g.h - 0.5))
                            Buzz.tap()
                        } else sel = null
                    }
                }
            ) {
                tick.let {}
                val k = min(size.width / g.w, size.height / g.h).toFloat()
                val ox = (size.width - g.w.toFloat() * k) / 2
                val oy = (size.height - g.h.toFloat() * k) / 2
                pen.d = this
                pen.k = k
                pen.ox = ox
                pen.oy = oy
                drawImage(
                    bg,
                    IntOffset.Zero,
                    IntSize(bg.width, bg.height),
                    IntOffset(ox.roundToInt(), oy.roundToInt()),
                    IntSize((g.w * k).roundToInt(), (g.h * k).roundToInt()),
                    filterQuality = FilterQuality.Medium,
                )
                val m = (14.dp.toPx() / 12.5f / k)
                // Прямая перед полосой: пунктир с отметками через пять километров.
                val rw = V(g.rx, g.ry) - g.dir * 1.5
                val sd = V(-g.dir.y, g.dir.x)
                var q = 0.0
                while (q < 25) {
                    val p1 = rw - g.dir * q
                    val p2 = rw - g.dir * (q + 0.9)
                    pen.line(
                        p1.x.toFloat(),
                        p1.y.toFloat(),
                        p2.x.toFloat(),
                        p2.y.toFloat(),
                        0.16f,
                        0xE6FFFFFF,
                    )
                    q += 1.6
                }
                for (z in listOf(5, 10, 15, 20)) {
                    val p1 = rw - g.dir * z.toDouble()
                    val t = p1 + sd * 1.5
                    pen.line(
                        (p1 - sd * 0.6).x.toFloat(),
                        (p1 - sd * 0.6).y.toFloat(),
                        (p1 + sd * 0.6).x.toFloat(),
                        (p1 + sd * 0.6).y.toFloat(),
                        0.16f,
                        0xE6FFFFFF,
                    )
                    pen.text("$z", t.x.toFloat(), t.y.toFloat(), 9f * m, 0xFFFFFFFF)
                }
                for (e in g.gates) {
                    val on = a?.dep === e
                    pen.circle(
                        e.x.toFloat(),
                        e.y.toFloat(),
                        if (on) 1.3f else 0.7f,
                        if (on) 0xCCA9CFE6 else 0x9914202B,
                    )
                    pen.circle(
                        e.x.toFloat(),
                        e.y.toFloat(),
                        if (on) 1.3f else 0.7f,
                        0xFFFFFFFF,
                        0.14f,
                    )
                    val tw = pen.textW(e.name, 10f * m) + 5 * m
                    val tx = e.x.toFloat().coerceIn(tw / 2 + 0.2f, g.w.toFloat() - tw / 2 - 0.2f)
                    pen.box(tx - tw / 2, e.y.toFloat() + 1.1f, tw, 13 * m, 3 * m, 0xB014202B)
                    pen.text(e.name, tx, e.y.toFloat() + 1.1f + 6.5f * m, 10f * m, 0xFFFFFFFF)
                }
                if (g.storm != null) {
                    val r = g.sr.toFloat()
                    for (i in 0 until 7) {
                        val w = i * 0.9f
                        val z = if (i == 0) 0f else r * 0.5f
                        pen.img(
                            "fog",
                            g.sx.toFloat() + kotlin.math.cos(w) * z,
                            g.sy.toFloat() + kotlin.math.sin(w) * z,
                            r * 1.5f,
                            i * 40f,
                            0.7f,
                            1f,
                            true,
                        )
                    }
                    pen.circle(g.sx.toFloat(), g.sy.toFloat(), r, 0xCCB08BD0, 0.15f)
                    pen.text("гроза", g.sx.toFloat(), g.sy.toFloat(), 11f * m, 0xFFFFFFFF)
                }
                for ((x, y) in g.pairs) pen.line(
                    x.x.toFloat(),
                    x.y.toFloat(),
                    y.x.toFloat(),
                    y.y.toFloat(),
                    0.22f,
                    if (x.alarm > 0) ru.akimov.podhod.view.Scene.RED
                    else ru.akimov.podhod.view.Scene.AMBER,
                )
                if (a != null) {
                    a.goal?.let {
                        pen.line(
                            a.x.toFloat(),
                            a.y.toFloat(),
                            it.x.toFloat(),
                            it.y.toFloat(),
                            0.18f,
                            0xFFFFFFFF,
                        )
                        pen.circle(it.x.toFloat(), it.y.toFloat(), 0.5f, 0xFFFFFFFF)
                    }
                    if (!a.onPath) pen.circle(a.x.toFloat(), a.y.toFloat(), 10f, 0x66FFFFFF, 0.1f)
                    pen.circle(a.x.toFloat(), a.y.toFloat(), 1.9f, 0x44FFFFFF)
                    pen.circle(a.x.toFloat(), a.y.toFloat(), 1.9f, 0xFFFFFFFF, 0.14f)
                }
                val sorted = g.list.sortedBy { it.alt }
                val s0 = max(2.3f, 38.dp.toPx() / k)
                for (f in sorted) {
                    val d = (f.alt / 3200).toFloat()
                    val n = "${f.type.sprite}_${marks[f.air.code] ?: "svr"}"
                    val s = s0 * (0.72f + f.type.size.ordinal * 0.16f)
                    pen.img(
                        n,
                        f.x.toFloat() + d,
                        f.y.toFloat() + d * 0.8f,
                        s * 0.9f,
                        f.hdg.toFloat(),
                        0.4f,
                        1f,
                        true,
                    )
                }
                val put = ArrayList<FloatArray>()
                for (f in sorted) {
                    val n = "${f.type.sprite}_${marks[f.air.code] ?: "svr"}"
                    val s = s0 * (0.72f + f.type.size.ordinal * 0.16f)
                    pen.img(n, f.x.toFloat(), f.y.toFloat(), s, f.hdg.toFloat())
                    if (f.alarm > 0)
                        pen.circle(
                            f.x.toFloat(),
                            f.y.toFloat(),
                            1.8f,
                            ru.akimov.podhod.view.Scene.RED,
                            0.25f,
                        )
                }
                for (f in sorted.sortedBy { it.id != sel }) {
                    val h1 = f.code
                    val up =
                        if (f.toAlt > f.alt + 40) "↑" else if (f.toAlt < f.alt - 40) "↓" else ""
                    val h2 =
                        if (f.told) "у Вышки"
                        else if (f.onPath) "на прямой ${(f.alt / 10).roundToInt() * 10}"
                        else "${(f.alt / 100).roundToInt() * 100}$up"
                    val w = max(pen.textW(h1, 11f * m), pen.textW(h2, 10f * m)) + 8 * m
                    val h = 26 * m
                    val r = s0 * 0.5f
                    val c =
                        listOf(r + w / 2 to 0f, -r - w / 2 to 0f, 0f to r + h / 2, 0f to -r - h / 2)
                            .map { (dx, dy) ->
                                (f.x.toFloat() + dx).coerceIn(w / 2, g.w.toFloat() - w / 2) to
                                    (f.y.toFloat() + dy).coerceIn(h / 2, g.h.toFloat() - h / 2)
                            }
                            .minByOrNull { (cx, cy) ->
                                put.sumOf { b ->
                                    (max(0f, (w + b[2]) / 2 - abs(cx - b[0])) *
                                            max(0f, (h + b[3]) / 2 - abs(cy - b[1])))
                                        .toDouble()
                                }
                            }!!
                    put += floatArrayOf(c.first, c.second, w, h)
                    val need = f.dep != null && !f.turned || g.canTower(f)
                    val col =
                        if (f.alarm > 0) ru.akimov.podhod.view.Scene.RED
                        else if (need) ru.akimov.podhod.view.Scene.AMBER
                        else if (f.dep != null) 0xFFA9CFE6 else 0xFFEAD9A8
                    val ink = if (f.alarm > 0) 0xFFFFFFFF else 0xFF14202B
                    pen.box(c.first - w / 2, c.second - h / 2, w, h, 4 * m, col)
                    if (f.id == sel)
                        pen.box(c.first - w / 2, c.second - h / 2, w, h, 4 * m, 0xFFFFFFFF, 0.2f)
                    pen.text(h1, c.first, c.second - h * 0.21f, 11f * m, ink)
                    pen.text(h2, c.first, c.second + h * 0.24f, 10f * m, ink)
                }
            }
        }
        val low: @Composable () -> Unit = {
            tick.let {}
            Column {
                Column(
                    Modifier.fillMaxWidth().height((46 * C.scale).dp).padding(horizontal = 10.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    g.log.takeLast(2).forEach { (t, s) ->
                        T(
                            s,
                            14.sp,
                            if (g.time - t < 10)
                                (if (s.startsWith("Вы")) C.text
                                else if (s.startsWith("Сближ")) C.loss else C.arr)
                            else C.dim,
                            lines = 1,
                        )
                    }
                }
                Column(
                    Modifier.fillMaxWidth()
                        .height((112 * C.scale).dp)
                        .background(C.panel)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (a == null) {
                        val w =
                            g.list.filter {
                                it.dep != null && !it.turned ||
                                    it.dep == null && !it.turned ||
                                    g.canTower(it)
                            }
                        Row(
                            Modifier.fillMaxSize().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (w.isEmpty()) T("Коснитесь самолёта на карте", 16.sp, C.dim)
                            else
                                for (f in w) Column(
                                    Modifier.width(146.dp)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (g.canTower(f)) C.main
                                            else if (f.dep != null) C.dep else C.arr
                                        )
                                        .clickable { if (g.canTower(f)) g.tower(f) else sel = f.id }
                                        .padding(horizontal = 10.dp),
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            if (g.canTower(f)) Ic.radio
                                            else if (f.dep != null) Ic.take else Ic.land,
                                            20.dp,
                                            C.ink,
                                        )
                                        T(
                                            if (g.canTower(f)) "Вышке"
                                            else if (f.dep != null) "Вылетел" else "Прилетает",
                                            15.sp,
                                            C.ink,
                                            bold = true,
                                            lines = 1,
                                            mod = Modifier.padding(start = 6.dp),
                                        )
                                    }
                                    T(f.code, 14.sp, C.ink, lines = 1)
                                    T(
                                        if (f.dep != null) "выход ${f.dep.name}"
                                        else "${f.alt.toInt()} м",
                                        14.sp,
                                        C.ink,
                                        bold = true,
                                        lines = 1,
                                    )
                                }
                        }
                    } else {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            for (v in listOf(900, 1500, 2100, 2700, 3300, 3900)) Btn(
                                "$v",
                                Modifier.weight(1f),
                                on = !a.onPath,
                                h = 46.dp,
                                size = 14.sp,
                                color = if (!a.onPath && abs(a.toAlt - v) < 1) C.dep else null,
                            ) {
                                g.alt(a, v)
                                Buzz.tap()
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (a.dep != null)
                                Btn(
                                    "На выход ${a.dep.name}",
                                    Modifier.weight(2f),
                                    h = 46.dp,
                                    size = 14.sp,
                                    main = true,
                                ) {
                                    g.leave(a)
                                    Buzz.tap()
                                    sel = null
                                }
                            else if (g.canTower(a))
                                Btn(
                                    "Передать Вышке",
                                    Modifier.weight(2f),
                                    h = 46.dp,
                                    size = 14.sp,
                                    main = true,
                                ) {
                                    g.tower(a)
                                    Buzz.tap()
                                    sel = null
                                }
                            else
                                Btn(
                                    if (a.onPath) "На прямой"
                                    else if (a.ils) "Заходит" else "Заход",
                                    Modifier.weight(2f),
                                    on = !a.onPath && !a.ils,
                                    h = 46.dp,
                                    size = 14.sp,
                                    main = true,
                                ) {
                                    g.approach(a)
                                    Buzz.tap()
                                }
                            for ((n, v) in listOf("Медленно" to 300, "Быстро" to 440)) Btn(
                                n,
                                Modifier.weight(1.3f),
                                on = !a.onPath,
                                h = 46.dp,
                                size = 13.sp,
                                color = if (!a.onPath && abs(a.toSpd - v) < 1) C.dep else null,
                            ) {
                                g.speed(a, v)
                                Buzz.tap()
                            }
                        }
                    }
                }
            }
        }
        if (wide)
            Row(Modifier.fillMaxSize()) {
                map(Modifier.weight(1f).fillMaxHeight())
                Column(Modifier.width(360.dp).fillMaxHeight()) {
                    head?.invoke()
                    Spacer(Modifier.weight(1f))
                    low()
                }
            }
        else
            Column(Modifier.fillMaxSize()) {
                head?.invoke()
                map(Modifier.weight(1f).fillMaxWidth())
                low()
            }
    }
}

@Composable
private fun DeliveryPlay(close: () -> Unit, end: (Int, List<String>) -> Unit) {
    val g = remember { Delivery(180.0, System.nanoTime()) }
    var tick by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var quit by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1e9).coerceIn(0.0, 0.1)
            last = now
            if (!paused && !quit) g.step(dt)
            tick++
            if (g.over) {
                end(
                    g.score,
                    listOf(
                        "Разрешений выдано: ${g.good}",
                        "Ошибок в разрешениях: ${g.errors}",
                        "Ошибок экипажа не замечено: ${g.missed}",
                        "Потеряли слот: ${g.late}",
                    ),
                )
                break
            }
        }
    }
    BackHandler { quit = !quit }
    tick.let {}
    val a = g.now
    val left = max(0.0, g.length - g.time).toInt()
    Box(Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            Head5(
                "Деливери  ${left / 60}:${"%02d".format(left % 60)}",
                "Выдано ${g.good}, ошибок ${g.errors + g.missed}, опозданий ${g.late}",
                false,
                paused,
                { paused = !paused },
            ) {
                quit = true
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(C.main, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    T("Рабочая полоса", 16.sp, C.ink, mod = Modifier.weight(1f))
                    T(g.runway, 26.sp, C.ink, bold = true)
                }
                Panel(Modifier.padding(top = 8.dp)) {
                    for ((e, l) in g.map) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        T(e, 15.sp, C.arr, bold = true, mod = Modifier.width(74.dp))
                        T(l.joinToString(", "), 14.sp, mod = Modifier.weight(1f))
                        T("${g.levelOf(e)} м", 15.sp, C.dep, bold = true)
                    }
                }
                if (g.last.isNotEmpty())
                    T(g.last, 15.sp, C.warn, mod = Modifier.padding(top = 8.dp))
                if (a == null) {
                    T(
                        "Просят разрешение",
                        15.sp,
                        C.dim,
                        mod = Modifier.padding(top = 12.dp, bottom = 6.dp),
                    )
                    if (g.list.isEmpty()) T("Пока никто не вызывает.", 16.sp, C.dim)
                    for (f in g.list.toList()) {
                        val t = ceil(f.born + f.slot - g.time).toInt()
                        Row(
                            Modifier.fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(C.dep)
                                .clickable {
                                    g.open(f)
                                    Buzz.tap()
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                T("${f.call}, ${f.type}", 17.sp, C.ink, bold = true)
                                T("Стоянка ${f.stand}, до города ${f.city}", 15.sp, C.ink)
                            }
                            T("$t с", 18.sp, if (t < 12) Color(0xFFA32018) else C.ink, bold = true)
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(top = 10.dp)
                            .background(C.dep, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        T("${a.call}, ${a.type}, стоянка ${a.stand}", 17.sp, C.ink, bold = true)
                        T("Город: ${a.city}    Код: ${a.squawk}", 18.sp, C.ink, bold = true)
                    }
                    T(
                        g.said + if (g.stage < 4) "…" else "",
                        16.sp,
                        mod = Modifier.padding(vertical = 10.dp),
                    )
                    if (g.stage < 4) {
                        val s = g.slots[g.stage]
                        T(s.name, 15.sp, C.dim, mod = Modifier.padding(bottom = 6.dp))
                        s.opts.forEachIndexed { i, o ->
                            Btn(
                                o,
                                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                h = 54.dp,
                                size = 19.sp,
                            ) {
                                if (i == s.right) Buzz.tap() else Buzz.no()
                                g.pick(i)
                            }
                        }
                    } else {
                        T(a.call, 14.sp, C.arr, bold = true)
                        T("«${g.reply}»", 19.sp)
                        Row(
                            Modifier.fillMaxWidth().padding(top = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Btn("Неверно", Modifier.weight(1f), h = 56.dp, size = 18.sp) {
                                if (g.wrong) Buzz.tap() else Buzz.no()
                                g.answer(false)
                            }
                            Btn(
                                "Верно",
                                Modifier.weight(1f),
                                h = 56.dp,
                                size = 18.sp,
                                main = true,
                            ) {
                                if (g.wrong) Buzz.no() else Buzz.tap()
                                g.answer(true)
                            }
                        }
                    }
                }
            }
        }
        if (quit) Leave({ quit = false }, close)
    }
}

@Composable
private fun PhrasePlay(close: () -> Unit, end: (Int, List<String>) -> Unit) {
    val all = remember { Phrases.all.shuffled().take(8) }
    var i by remember { mutableIntStateOf(0) }
    var good by remember { mutableIntStateOf(0) }
    val p = all[i]
    val chips = remember(i) { (p.words + p.extra).withIndex().shuffled() }
    var pick by remember(i) { mutableStateOf(listOf<Int>()) }
    var checked by remember(i) { mutableStateOf(false) }
    val said = pick.map { k -> chips.first { it.index == k }.value }
    val ok = said == p.words
    BackHandler(onBack = close)
    Column(
        Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Head5("Фразеология", "${i + 1} из ${all.size}, верно $good", false, null, {}, close)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp)) {
            T(p.say, 21.sp, bold = true)
            Box(
                Modifier.fillMaxWidth()
                    .padding(vertical = 16.dp)
                    .heightIn(min = 84.dp)
                    .background(C.panel, RoundedCornerShape(18.dp))
                    .padding(14.dp)
            ) {
                T(
                    if (said.isEmpty()) "Нажимайте слова по порядку"
                    else said.joinToString(", ") + ".",
                    20.sp,
                    if (said.isEmpty()) C.dim
                    else if (!checked) C.main else if (ok) C.good else C.loss,
                )
            }
            chips.chunked(2).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    for (w in row) {
                        val on = w.index !in pick
                        Btn(
                            w.value,
                            Modifier.weight(1f),
                            on = on && !checked,
                            h = 54.dp,
                            size = 17.sp,
                        ) {
                            pick = pick + w.index
                            Buzz.tap()
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (checked) {
                if (!ok)
                    T(
                        "Верно так: ${p.words.joinToString(", ")}.",
                        17.sp,
                        C.good,
                        mod = Modifier.padding(top = 8.dp),
                    )
                T(p.why, 17.sp, mod = Modifier.padding(top = 8.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!checked) {
                Btn("Стереть", Modifier.weight(1f), on = pick.isNotEmpty(), h = 54.dp) {
                    pick = pick.dropLast(1)
                }
                Btn(
                    "В эфир",
                    Modifier.weight(1.6f),
                    on = pick.isNotEmpty(),
                    main = true,
                    h = 54.dp,
                ) {
                    checked = true
                    if (ok) {
                        good++
                        Buzz.tap()
                    } else Buzz.no()
                }
            } else
                Btn(
                    if (i < all.size - 1) "Дальше" else "Закончить",
                    Modifier.fillMaxWidth(),
                    main = true,
                    h = 54.dp,
                ) {
                    if (i < all.size - 1) i++
                    else end(good * 100 / all.size, listOf("Верных команд: $good из ${all.size}"))
                }
        }
    }
}

@Composable
private fun ChiefPlay(close: () -> Unit, end: (Int, List<String>) -> Unit) {
    val g = remember { Chief(System.nanoTime()) }
    var v by remember { mutableIntStateOf(0) }
    var quit by remember { mutableStateOf(false) }
    v.let {}
    BackHandler { quit = !quit }
    Box(Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            Head5(
                "Старший смены  ${8 + g.hour}:00",
                "Порядок ${g.points}, люди доверяют на ${g.trust}",
                false,
                null,
                {},
            ) {
                quit = true
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
                if (g.diary.isNotEmpty())
                    T(
                        g.diary[0],
                        15.sp,
                        if ("ровно" in g.diary[0]) C.good else C.warn,
                        mod = Modifier.padding(bottom = 8.dp),
                    )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (p in Post.values()) {
                        val f = g.fit(p)
                        val need = g.need()
                        Column(
                            Modifier.weight(1f)
                                .background(C.panel, RoundedCornerShape(12.dp))
                                .padding(8.dp)
                        ) {
                            T(p.ru, 15.sp, bold = true, lines = 1)
                            T("нагрузка ${need.getValue(p)}", 12.sp, C.dim, lines = 1)
                            T("потом ${g.need(g.hour + 1).getValue(p)}", 12.sp, C.dim, lines = 1)
                            T(
                                listOf("пусто", "тяжело", "хватает", "с запасом")[f],
                                14.sp,
                                listOf(C.loss, C.warn, C.good, C.good)[f],
                                bold = true,
                                lines = 1,
                            )
                        }
                    }
                }
                if (g.feud.first.isNotEmpty())
                    T(
                        "В ссоре: ${g.feud.first} и ${g.feud.second}.",
                        15.sp,
                        C.warn,
                        mod = Modifier.padding(top = 8.dp),
                    )
                for (m in g.men) {
                    val out = m.name in g.gone
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(top = 8.dp)
                            .background(C.panel, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            T(
                                m.name,
                                17.sp,
                                if (out) C.dim else C.text,
                                bold = true,
                                mod = Modifier.width(92.dp),
                            )
                            T(
                                if (out) "ушёл домой" else m.about,
                                13.sp,
                                C.dim,
                                mod = Modifier.weight(1f),
                                lines = 2,
                            )
                        }
                        if (!out) {
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                T(
                                    "усталость ${m.tired}",
                                    12.sp,
                                    if (m.tired >= 70) C.loss
                                    else if (m.tired >= 45) C.warn else C.dim,
                                    mod = Modifier.width(92.dp),
                                )
                                Bar(
                                    m.tired / 100f,
                                    if (m.tired >= 70) C.loss
                                    else if (m.tired >= 45) C.warn else C.good,
                                    Modifier.weight(1f),
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                for (p in Post.values()) Btn(
                                    "${p.ru} ${g.skill(m, p)}",
                                    Modifier.weight(1f),
                                    h = 40.dp,
                                    size = 13.sp,
                                    color = if (m.post == p) C.pick else null,
                                ) {
                                    g.put(m, p)
                                    Buzz.tap()
                                    v++
                                }
                            }
                        }
                    }
                }
                T(
                    "Число на кнопке — умение. Второе касание отправляет отдыхать.",
                    14.sp,
                    C.dim,
                    mod = Modifier.padding(vertical = 10.dp),
                )
            }
            Btn(
                if (g.ready()) "Отработать час" else "На каждом пульте нужен человек",
                Modifier.fillMaxWidth().padding(12.dp),
                on = g.ready() && g.event == null,
                main = true,
                h = 54.dp,
            ) {
                g.play()
                v++
                if (g.over)
                    end(
                        g.score,
                        listOf("Порядок на поле: ${g.points}", "Доверие людей: ${g.trust}") +
                            g.diary.reversed(),
                    )
            }
        }
        g.event?.let { e ->
            Shade {
                Panel(Modifier.padding(16.dp)) {
                    T("Нужно решить", 14.sp, C.warn, bold = true)
                    T(e.text, 20.sp, bold = true, mod = Modifier.padding(vertical = 10.dp))
                    e.opts.forEachIndexed { i, o ->
                        Column(
                            Modifier.fillMaxWidth()
                                .padding(bottom = 7.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(C.raised)
                                .clickable {
                                    g.choose(i)
                                    Buzz.tap()
                                    v++
                                }
                                .padding(12.dp)
                        ) {
                            T(o.first, 17.sp, bold = true)
                            T(o.second, 14.sp, C.dim)
                        }
                    }
                }
            }
        }
        if (quit) Leave({ quit = false }, close)
    }
}
