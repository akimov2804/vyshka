package ru.akimov.podhod.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlinx.coroutines.delay
import ru.akimov.podhod.Net
import ru.akimov.podhod.Now
import ru.akimov.podhod.engine.*

private val names =
    mapOf(
        "CLEAR" to "Ясно",
        "RAIN" to "Дождь",
        "FOG" to "Туман",
        "SNOW" to "Снег",
        "STORM" to "Гроза",
    )

@Composable
private fun Head(s: String, sub: String, icon: String = Ic.star) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Badge(icon, C.dep)
        T(s, 18.sp, bold = true, mod = Modifier.padding(start = 12.dp))
    }
    T(sub, 15.sp, C.dim, mod = Modifier.padding(top = 10.dp, bottom = 12.dp))
}

/** Ряды кнопок, из которых выбирают одну. */
@Composable
private fun <X> Pick(all: List<Pair<String, X>>, now: X, per: Int, set: (X) -> Unit) {
    all.chunked(per).forEach { row ->
        Row(
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for ((n, v) in row) Btn(
                n,
                Modifier.weight(1f),
                h = 42.dp,
                size = 14.sp,
                color = if (v == now) C.pick else null,
            ) {
                set(v)
            }
            repeat(per - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
fun ModesTab(
    c: Career,
    ver: Int,
    saved: () -> Unit,
    free: (Plan, Long) -> Unit,
    level: (Level) -> Unit,
    start: (Run) -> Unit,
    post: (Post5) -> Unit,
    build: () -> Unit,
) {
    ver.let {}
    var edit by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf(c.plans.firstOrNull()?.let { Plan.parse(it) } ?: Plan()) }
    var v by remember { mutableIntStateOf(0) }
    v.let {}
    T("Режимы", 28.sp, bold = true)
    T(
        "Карьеру почти не меняют: деньги и дни дают только обычные смены.",
        15.sp,
        C.dim,
        mod = Modifier.padding(bottom = 4.dp),
    )
    // Режимы открываются по одному, чтобы список не пугал.
    val lock =
        listOf(
            Triple(1, "Полный день и один диспетчер", 120),
            Triple(2, "Рабочие места", 200),
            Triple(3, "Разбор настоящих случаев", 160),
            Triple(4, "Тренажёр", 240),
            Triple(5, "Своя смена", 560),
        )
    val seen = c.posts.isNotEmpty() || c.endless > 0 || c.plans.isNotEmpty()
    fun open(i: Int) = seen || c.exp >= lock.first { it.first == i }.third
    val today = remember { ru.akimov.podhod.Widget.today() }
    val day = remember(today) { Daily(today) }
    val best = c.daily["$today"]
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(R18).background(C.panel)) {
        androidx.compose.foundation.Image(
            Covers.thumb(
                androidx.compose.ui.platform.LocalContext.current,
                day.airport,
                if (day.wx == Wx.SNOW) 3 else 0,
                day.light,
            ),
            null,
            Modifier.fillMaxWidth().height(124.dp),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        )
        Column(Modifier.padding(16.dp)) {
            Head(
                "Смена дня",
                "${day.airport.name}, ${day.light.ru.lowercase()}, ${day.wx.ru}. Четыре минуты, условия на сегодня одни и те же. Будет: ${day.twists.joinToString(" и ") { it.title.lowercase() }}.",
                icon = Ic.day,
            )
            if (best != null)
                T(
                    "Лучший итог сегодня: $best. Дней подряд: ${c.streak}",
                    15.sp,
                    C.main,
                    mod = Modifier.padding(bottom = 8.dp),
                )
            Btn(
                if (best == null) "Сыграть" else "Улучшить",
                Modifier.fillMaxWidth(),
                main = best == null,
            ) {
                start(Run(day.sim(), day.light, Kind.DAILY, day = today))
            }
        }
    }
    LevelsPart(c, level)
    if (open(3)) CasesPart(c, start)
    if (open(4))
        Fold(
            "Тренажёр",
            if (c.drill > 0) "Лучшее время: ${c.drill / 60}:${"%02d".format(c.drill % 60)}"
            else "Инструктор наращивает поток",
            icon = Ic.inf,
        ) {
            var ap by remember { mutableStateOf("oms") }
            var wx by remember { mutableStateOf(Wx.CLEAR) }
            val on = remember { androidx.compose.runtime.mutableStateListOf<String>() }
            T(
                "Как на учёбе: инструктор прибавляет борты и даёт вводные. После третьей ошибки упражнение останавливают. Ошибки — второй круг, занятая полоса, спутный след и пропущенный неверный ответ.",
                15.sp,
                C.dim,
                mod = Modifier.padding(bottom = 8.dp),
            )
            Pick(
                listOf(
                    "Омск" to "oms",
                    "Казань" to "kzn",
                    "Петербург" to "led",
                    "Шереметьево" to "svo",
                ),
                ap,
                2,
            ) {
                ap = it
            }
            T("Погода", 14.sp, C.dim, mod = Modifier.padding(vertical = 4.dp))
            Pick(
                listOf(
                    "Ясно" to Wx.CLEAR,
                    "Дождь" to Wx.RAIN,
                    "Туман" to Wx.FOG,
                    "Снег" to Wx.SNOW,
                ),
                wx,
                4,
            ) {
                wx = it
            }
            T(
                "Вводные, за каждую опыта больше",
                14.sp,
                C.dim,
                mod = Modifier.padding(vertical = 4.dp),
            )
            val extra =
                listOf(
                    "Рулёжка закрыта" to "REPAIR",
                    "Отказ рации" to "DEAF",
                    "Срочный борт" to "PAN",
                    "Борт без связи" to "LAMP",
                    "Небо закроют" to "SKY",
                    "Сильный ветер" to "blow",
                )
            extra.chunked(2).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((n, k) in row) Btn(
                        n,
                        Modifier.weight(1f),
                        h = 42.dp,
                        size = 14.sp,
                        color = if (k in on) C.pick else null,
                    ) {
                        if (!on.remove(k)) on += k
                    }
                }
            }
            Btn("Начать", Modifier.fillMaxWidth().padding(top = 4.dp), main = true) {
                World.omsk = if (ap == "oms") c.omsk else 0
                val tw = Rule.values().filter { it.name in on }.toSet()
                start(
                    Run(
                        Sim(
                            World.airport(ap),
                            2,
                            3600.0,
                            System.nanoTime(),
                            Mods(look = 34.0, extra = true),
                            rules =
                                Rule.active(1, 700) +
                                    Rule.PRIO +
                                    tw +
                                    (if ("blow" in on) setOf(Rule.ATIS, Rule.WINDLIM)
                                    else emptySet()) - Rule.BRIEF,
                            weather = wx,
                            setup =
                                Setup(endless = true, own = c.own, twists = tw, blow = "blow" in on),
                        ),
                        Light.DAY,
                        Kind.ENDLESS,
                    )
                )
            }
        }
    if (open(1))
        Fold(
            "Полный день аэропорта",
            DayPlan.parse(c.dayRun).let {
                if (it.step == 0) "Четыре смены подряд, от утра до ночи"
                else "Пройдено ${it.step} из 4, можно продолжить"
            },
            icon = Ic.sun,
        ) {
            val d = DayPlan.parse(c.dayRun)
            val p = DayPlan.parts[d.step]
            T(
                "Четыре части подряд: утренний пик, полдень, вечерний пик и ночь. Итог каждой части сохраняется, продолжить можно в любой день.",
                15.sp,
                C.dim,
                mod = Modifier.padding(bottom = 10.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                DayPlan.parts.forEachIndexed { i, q ->
                    Column(
                        Modifier.weight(1f)
                            .background(
                                if (i == d.step) C.main else C.raised,
                                RoundedCornerShape(12.dp),
                            )
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        T(
                            q.first.substringBefore(' '),
                            13.sp,
                            if (i == d.step) C.ink else C.dim,
                            lines = 1,
                        )
                        T(
                            d.scores.getOrNull(i)?.toString() ?: "—",
                            16.sp,
                            if (i == d.step) C.ink else C.text,
                            bold = true,
                        )
                    }
                }
            }
            Btn(
                if (d.step == 0) "Начать с утра" else "Продолжить: ${p.first.lowercase()}",
                Modifier.fillMaxWidth(),
                main = true,
            ) {
                World.omsk = c.omsk
                start(
                    Run(
                        Sim(
                            World.airport("oms"),
                            p.third,
                            210.0,
                            System.nanoTime(),
                            c.mods(),
                            rules = Rule.active(1, max(c.exp, 450)) - Rule.BRIEF,
                            weather =
                                (if (c.season == 3) listOf(Wx.CLEAR, Wx.SNOW)
                                    else listOf(Wx.CLEAR, Wx.CLEAR, Wx.RAIN))
                                    .random(),
                            setup = Setup(own = c.own, english = c.english, adapt = c.adapt),
                            night = p.second != Light.DAY,
                        ),
                        p.second,
                        Kind.DAYLONG,
                        season = c.season,
                    )
                )
            }
        }
    if (open(1))
        Fold(
            "Один диспетчер",
            c.posts["solo"]?.let { "Лучший итог: $it" } ?: "Вы и Подход, и Вышка",
            icon = Ic.tower,
        ) {
            T(
                "Вы и Подход, и Вышка. Соберите борты в цепочку, передайте себе же на восьми километрах, посадите и доведите до стоянки. Вылетевших снова выводите сами.",
                15.sp,
                C.dim,
                mod = Modifier.padding(bottom = 10.dp),
            )
            var lv by remember { mutableIntStateOf(1) }
            Pick(listOf("Редкий поток" to 1, "Средний" to 2, "Плотный" to 3), lv, 3) { lv = it }
            Btn("Начать", Modifier.fillMaxWidth(), main = true) {
                World.omsk = c.omsk
                val so =
                    Solo(
                        lv,
                        330.0,
                        System.nanoTime(),
                        Wx.CLEAR,
                        Setup(fed = true, own = c.own, english = c.english),
                        Rule.active(1, 800) -
                            setOf(Rule.BRIEF, Rule.FREQ, Rule.WIND, Rule.HOLD, Rule.READBACK),
                        false,
                    )
                start(Run(so.sim, Light.DAY, Kind.SOLO, solo = so, season = c.season))
            }
        }
    if (open(2)) Places(c, post, start)

    Fold(
        "Короткие задачи",
        "Решено ${Tasks.all.count { (c.stars[it.id] ?: 0) > 0 }} из ${Tasks.all.size}, около минуты каждая",
        icon = Ic.puzzle,
    ) {
        for (t in Tasks.all) {
            val n = c.stars[t.id] ?: 0
            Row(
                Modifier.fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(C.raised)
                    .clickable { start(Run(t.sim(), t.light, Kind.TASK, task = t)) }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    T(t.name, 16.sp, bold = true)
                    T(World.airport(t.airport).name, 13.sp, C.dim)
                }
                Stars(n)
            }
        }
    }
    if (open(5))
        Panel(Modifier.padding(top = 10.dp)) {
            Head("Своя смена", "Любой аэродром, погода и неожиданности.", icon = Ic.tools)
            Btn(
                if (World.own == null) "Построить свой аэродром"
                else "Перестроить: ${World.own!!.name}",
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                click = build,
            )
            Editor(plan, edit) { v++ }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Btn(if (edit) "Свернуть" else "Подробнее", Modifier.weight(1f)) { edit = !edit }
                Btn("Начать", Modifier.weight(1.4f), main = true) { free(plan, System.nanoTime()) }
            }
            val clip = androidx.compose.ui.platform.LocalClipboardManager.current
            var got by remember { mutableStateOf("") }
            Btn("Вставить код смены", Modifier.fillMaxWidth().padding(top = 6.dp)) {
                val p = Plan.open(clip.getText()?.text)
                if (p == null) got = "В буфере обмена нет кода смены."
                else {
                    got = ""
                    free(p.first, p.second)
                }
            }
            if (got.isNotEmpty()) T(got, 14.sp, C.warn, mod = Modifier.padding(top = 4.dp))
            if (edit) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Btn("Сохранить", Modifier.weight(1f)) {
                        c.plans.removeAll {
                            it.substringBefore(';') == plan.code().substringBefore(';')
                        }
                        c.plans.add(0, plan.code())
                        while (c.plans.size > 8) c.plans.removeAt(c.plans.size - 1)
                        saved()
                    }
                    Btn("Новая", Modifier.weight(1f)) {
                        plan = Plan(name = "Смена ${c.plans.size + 1}")
                    }
                }
            }
            if (c.plans.isNotEmpty())
                T("Сохранённые", 15.sp, C.dim, mod = Modifier.padding(top = 12.dp, bottom = 4.dp))
            for (s in c.plans.toList()) {
                val p = Plan.parse(s) ?: continue
                Row(
                    Modifier.fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(C.raised),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).clickable { plan = p }.padding(12.dp)) {
                        T(p.name, 16.sp, bold = true, lines = 1)
                        T(
                            "${World.airport(p.airport).name}, ${p.minutes} мин, ${p.light.ru.lowercase()}",
                            13.sp,
                            C.dim,
                            lines = 1,
                        )
                    }
                    Box(
                        Modifier.size(52.dp).clickable(onClickLabel = "Удалить") {
                            c.plans.remove(s)
                            saved()
                        },
                        Alignment.Center,
                    ) {
                        Icon(Ic.x, 20.dp, C.dim)
                    }
                }
            }
        }
    lock
        .firstOrNull { !open(it.first) }
        ?.let {
            Item(
                Ic.lock,
                "Дальше: ${it.second.lowercase()}",
                "При опыте ${it.third}, сейчас ${c.exp}",
                Modifier.padding(top = 10.dp),
                C.dim,
                end = {},
            )
        }
}

@Composable
private fun Stars(n: Int) {
    Row {
        for (i in 1..3) Icon(
            if (i <= n) Ic.star else Ic.star0,
            20.dp,
            if (i <= n) C.main else C.line,
        )
    }
}

@Composable
private fun Editor(p: Plan, full: Boolean, ch: () -> Unit) {
    var now by remember { mutableStateOf<Now?>(null) }
    var ask by remember { mutableStateOf("") }
    Pick((World.airports + listOfNotNull(World.own)).map { it.name to it.id }, p.airport, 2) {
        p.airport = it
        p.density = p.density.coerceAtMost(World.airport(it).maxDensity)
        ask = ""
        ch()
    }
    T("Поток: ${flow(p.density)}", 14.sp, C.dim, mod = Modifier.padding(vertical = 4.dp))
    Pick(
        (1..World.airport(p.airport).maxDensity).map { "$it" to it },
        p.density,
        World.airport(p.airport).maxDensity,
    ) {
        p.density = it
        ch()
    }
    Pick(Light.values().map { it.ru to it }, p.light, 4) {
        p.light = it
        ch()
    }
    Pick(listOf("Любая" to null) + Wx.values().map { names.getValue(it.name) to it }, p.wx, 3) {
        p.wx = it
        ch()
    }
    if (p.airport == "own") {
        Spacer(Modifier.height(8.dp))
    } else {
        // Ответ приходит в сетевом потоке, поэтому забираем его отсюда.
        val got = remember {
            java.util.concurrent.atomic.AtomicReference<Pair<String, Now?>?>(null)
        }
        val sky = remember { java.util.concurrent.atomic.AtomicReference<List<String>?>(null) }
        Btn(
            if (ask == "wait") "Узнаю…" else "Как сейчас в ${World.airport(p.airport).name}",
            Modifier.fillMaxWidth(),
            on = ask != "wait",
        ) {
            ask = "wait"
            val id = p.airport
            got.set(null)
            sky.set(null)
            Net.now(id) { got.set(id to it) }
            Net.flights(id) { sky.set(it) }
        }
        LaunchedEffect(ask) {
            if (ask == "wait") {
                while (got.get() == null || sky.get() == null) delay(120)
                p.calls = sky.get()!!
                p.density = Net.flow(p.airport, World.airport(p.airport).maxDensity)
                val (id, n) = got.get()!!
                now = n
                if (n == null) ask = "err"
                else {
                    ask = "ok"
                    if (id == p.airport) {
                        p.wx = n.wx
                        p.wind = n.wind.coerceIn(0, 20)
                        p.light = n.light
                    }
                }
                ch()
            }
        }
        val n = now
        if (ask == "err")
            T(
                "Не получилось: нет сети или сервер погоды не ответил.",
                14.sp,
                C.warn,
                mod = Modifier.padding(top = 4.dp),
            )
        if (ask == "ok" && n != null)
            T(
                "Там сейчас ${n.wx.ru}, ${n.temp}°, ветер ${n.wind} м/с, ${if (n.light == Light.NIGHT) "ночь" else "день"}. Поток по часам: ${flow(p.density)}. " +
                    if (p.calls.isEmpty()) "Позывных рядом не слышно, борты будут вымышленные."
                    else "Настоящих позывных в небе рядом: ${p.calls.size}.",
                14.sp,
                C.main,
                mod = Modifier.padding(top = 4.dp),
            )
        Spacer(Modifier.height(8.dp))
    }
    if (!full) return
    Field("Название", p.name, 22) {
        p.name = it
        ch()
    }
    T("Длина: ${p.minutes} мин", 14.sp, C.dim, mod = Modifier.padding(vertical = 4.dp))
    Pick(listOf(2, 3, 5, 8, 12).map { "$it" to it }, p.minutes, 5) {
        p.minutes = it
        ch()
    }
    Check("Разговоры с выбором ответа", p.events) {
        p.events = !p.events
        ch()
    }
    T(
        "Что обязательно случится",
        16.sp,
        bold = true,
        mod = Modifier.padding(top = 10.dp, bottom = 4.dp),
    )
    for (r in Rule.values().filter { it.twist }) Check(r.title, r in p.twists) {
        if (!p.twists.remove(r)) p.twists += r
        ch()
    }
    T("Правила", 16.sp, bold = true, mod = Modifier.padding(top = 10.dp, bottom = 4.dp))
    for (r in Rule.values().filter { !it.twist }) Check(r.title, r in p.rules) {
        if (!p.rules.remove(r)) p.rules += r
        ch()
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun Check(s: String, on: Boolean, flip: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(onClick = flip),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T(s, 16.sp, if (on) C.text else C.dim, mod = Modifier.weight(1f))
        T(if (on) "Да" else "Нет", 15.sp, if (on) C.main else C.dim, bold = true)
    }
}

@Composable
fun Field(name: String, v: String, max: Int, set: (String) -> Unit) {
    var t by remember(name) { mutableStateOf(v) }
    LaunchedEffect(v) { if (v != t) t = v }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        T(name, 13.sp, C.dim)
        BasicTextField(
            t,
            { x ->
                val y = x.filter { it !in ";,|=\n" }.take(max)
                t = y
                set(y)
            },
            Modifier.fillMaxWidth()
                .padding(top = 3.dp)
                .background(C.raised, RoundedCornerShape(12.dp))
                .padding(12.dp),
            textStyle = TextStyle(C.text, 17.sp, fontFamily = Sans),
            singleLine = true,
            cursorBrush = SolidColor(C.main),
        )
    }
}

/** Своя авиакомпания: имя, код и два цвета. */
@Composable
fun OwnAirline(c: Career, saved: () -> Unit) {
    val ctx = LocalContext.current
    Panel(Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("Своя авиакомпания", 18.sp, bold = true)
                T("Её борты появятся на всех аэродромах.", 15.sp, C.dim)
            }
            Box(
                Modifier.clip(R14)
                    .clickable(onClickLabel = "Своя авиакомпания") {
                        ru.akimov.podhod.Buzz.click()
                        c.ownOn = !c.ownOn
                        saved()
                    }
                    .padding(10.dp)
            ) {
                Switch(c.ownOn)
            }
        }
        if (c.ownOn) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(112.dp).background(Color(0xFF9FA6A2), RoundedCornerShape(18.dp)),
                    Alignment.Center,
                ) {
                    for ((n, k) in
                        listOf(
                            "" to null,
                            "1" to INKS[c.ownA % INKS.size],
                            "2" to INKS[c.ownB % INKS.size],
                        )) androidx.compose.foundation.Image(
                        Art.get(ctx, "narrow_own$n"),
                        null,
                        Modifier.size(104.dp),
                        colorFilter =
                            k?.let { androidx.compose.ui.graphics.ColorFilter.tint(Color(it)) },
                    )
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Field("Название в эфире", c.ownName, 16) {
                        c.ownName = it.ifBlank { "Моя" }
                        saved()
                    }
                    Field("Код", c.ownCode, 3) {
                        c.ownCode = it.uppercase().ifBlank { "МОЯ" }
                        saved()
                    }
                }
            }
            for ((i, t) in listOf("Хвост и двигатели", "Полоса и киль").withIndex()) {
                T(t, 13.sp, C.dim, mod = Modifier.padding(top = 8.dp, bottom = 4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    INKS.forEachIndexed { k, q ->
                        val on = (if (i == 0) c.ownA else c.ownB) == k
                        Box(
                            Modifier.size(36.dp)
                                .clip(CircleShape)
                                .background(if (on) C.text else C.raised)
                                .clickable {
                                    if (i == 0) c.ownA = k else c.ownB = k
                                    saved()
                                },
                            Alignment.Center,
                        ) {
                            Box(Modifier.size(28.dp).clip(CircleShape).background(Color(q)))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TaskDone(
    t: Task,
    sim: Sim,
    text: String,
    watch: (Clip) -> Unit,
    again: () -> Unit,
    close: () -> Unit,
) {
    BackHandler(onBack = close)
    val ok = t.check(sim) == 1
    Page("К списку", close) {
        T(t.name, 16.sp, C.dim)
        T(if (ok) "Решено" else "Не вышло", 30.sp, if (ok) C.good else C.loss, bold = true)
        T(text, 18.sp, mod = Modifier.padding(vertical = 10.dp))
        if (ok) Stars(t.stars(sim))
        val les = Cases.lesson(t.id)
        if (ok && les.isNotEmpty()) T(les, 18.sp, C.main, mod = Modifier.padding(top = 12.dp))
        sim.rep.clips.lastOrNull()?.let { k ->
            Btn("Посмотреть, что произошло", Modifier.fillMaxWidth().padding(top = 14.dp)) {
                watch(k)
            }
        }
        Btn("Ещё раз", Modifier.fillMaxWidth().padding(top = 10.dp), click = again)
    }
}

@Composable
fun ExamScreen(
    name: String,
    list: () -> List<Question>,
    won: String,
    end: (Boolean) -> Unit,
    back: () -> Unit,
) {
    val a = name
    val q = remember(a) { list().map { it to it.answers.shuffled() } }
    var i by remember(a) { mutableIntStateOf(0) }
    var good by remember(a) { mutableIntStateOf(0) }
    var pick by remember(a) { mutableStateOf<String?>(null) }
    BackHandler(onBack = back)
    if (i >= q.size) {
        val ok = good >= 4
        Page(if (ok) "Отлично" else "Назад", { end(ok) }) {
            T(
                if (ok) "Допуск получен" else "Допуска пока нет",
                28.sp,
                if (ok) C.good else C.warn,
                bold = true,
            )
            T(
                "Верных ответов: $good из 5, нужно четыре.",
                17.sp,
                mod = Modifier.padding(vertical = 10.dp),
            )
            T(if (ok) won else "Экзамен можно пересдать сразу. Вопросы будут другие.", 17.sp, C.dim)
        }
        return
    }
    val (x, ans) = q[i]
    val p = pick
    Column(
        Modifier.fillMaxSize()
            .background(C.ground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
    ) {
        T("Экзамен: $name, вопрос ${i + 1} из 5", 15.sp, C.dim)
        T(x.text, 22.sp, bold = true, mod = Modifier.padding(top = 10.dp, bottom = 16.dp))
        for (s in ans) {
            val right = s == x.answers[0]
            Btn(
                s,
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                h = 56.dp,
                color = if (p == null) null else if (right) C.good else if (s == p) C.loss else null,
            ) {
                if (pick == null) {
                    pick = s
                    if (right) good++
                }
            }
        }
        if (p != null) T(x.why, 17.sp, C.main, mod = Modifier.padding(vertical = 10.dp))
        Spacer(Modifier.weight(1f))
        if (p != null)
            Btn("Дальше", Modifier.fillMaxWidth(), main = true) {
                pick = null
                i++
            }
    }
}

@Composable
fun InquiryScreen(q: Inquiry, c: Career, end: () -> Unit) {
    var step by remember(q) { mutableIntStateOf(0) }
    var honest by remember(q) { mutableStateOf(false) }
    var out by remember(q) { mutableStateOf("") }
    BackHandler {}
    Column(
        Modifier.fillMaxSize()
            .background(C.ground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
    ) {
        T("Разбор случая", 28.sp, bold = true)
        T(
            "Дубова кладёт на стол диктофон. Рядом запись с вашей смены.",
            16.sp,
            C.dim,
            mod = Modifier.padding(vertical = 10.dp),
        )
        if (step < 2) {
            T(
                if (step == 0) "Что произошло?" else "Как сделать, чтобы не повторилось?",
                21.sp,
                bold = true,
                mod = Modifier.padding(bottom = 12.dp),
            )
            for ((s, ok) in if (step == 0) q.what else q.fix) Btn(
                s,
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                h = 56.dp,
                size = 15.sp,
            ) {
                if (step == 0) {
                    honest = ok
                    if (ok) step = 1
                    else {
                        out = q.end(c, false, false)
                        step = 2
                    }
                } else {
                    out = q.end(c, true, ok)
                    step = 2
                }
            }
        } else {
            T(out, 18.sp)
            Spacer(Modifier.weight(1f))
            Btn("Понятно", Modifier.fillMaxWidth(), main = true, click = end)
        }
    }
}

/** Медкомиссия: пять раз нажать, как только лампа станет зелёной. */
@Composable
fun MedScreen(c: Career, end: () -> Unit) {
    var n by remember { mutableIntStateOf(0) }
    var green by remember { mutableStateOf(false) }
    var at by remember { mutableLongStateOf(0L) }
    var sum by remember { mutableLongStateOf(0L) }
    var early by remember { mutableIntStateOf(0) }
    var go by remember { mutableStateOf(false) }
    BackHandler {}
    LaunchedEffect(n, go, early) {
        if (go && n < 5) {
            green = false
            delay(900L + (Math.random() * 2200).toLong())
            green = true
            at = System.currentTimeMillis()
        }
    }
    val avg = if (n > 0) sum / n else 0L
    val tired = c.fatigue >= 80
    val ok = n >= 5 && avg < 650 && early < 3 && !tired
    Column(
        Modifier.fillMaxSize()
            .background(C.ground)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        T("Медкомиссия", 28.sp, bold = true, mod = Modifier.fillMaxWidth())
        T(
            if (!go)
                "Лампа загорится зелёным. Нажмите на неё сразу, пять раз. Раньше времени нажимать нельзя."
            else if (n < 5) "Осталось: ${5 - n}" + if (early > 0) ", поспешили: $early" else ""
            else "Средняя реакция: $avg мс",
            17.sp,
            C.dim,
            mod = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        )
        Spacer(Modifier.weight(1f))
        if (n < 5)
            Box(
                Modifier.size(210.dp)
                    .clip(CircleShape)
                    .background(if (green) C.good else C.raised)
                    .clickable(enabled = go) {
                        if (green) {
                            sum += System.currentTimeMillis() - at
                            green = false
                            n++
                        } else early++
                    },
                Alignment.Center,
            ) {
                if (!go) T("Лампа", 20.sp, C.dim)
            }
        else
            T(
                if (tired)
                    "Усталость ${c.fatigue} %. Врач отправляет вас отсыпаться: день отдыха, потом снова сюда."
                else if (ok) "Допущены к работе. Следующая комиссия через двенадцать дней."
                else "Сегодня реакция не та. Попробуйте ещё раз.",
                20.sp,
                if (ok) C.good else C.warn,
                bold = true,
            )
        Spacer(Modifier.weight(1f))
        if (!go) Btn("Начать", Modifier.fillMaxWidth(), main = true) { go = true }
        else if (n >= 5)
            Btn(
                if (ok) "Спасибо" else if (tired) "Идти спать" else "Ещё раз",
                Modifier.fillMaxWidth(),
                main = true,
            ) {
                if (ok) {
                    c.medDay = c.day
                    end()
                } else if (tired) {
                    c.dayOff()
                    end()
                } else {
                    n = 0
                    sum = 0
                    early = 0
                }
            }
    }
}

/** Рабочие места кроме обычной вышки. */
@Composable
private fun Places(c: Career, post: (Post5) -> Unit, start: (Run) -> Unit) {
    var ap by remember { mutableStateOf("oms") }
    @Composable
    fun Item(n: String, about: String, best: Int?, go: () -> Unit) =
        Row(
            Modifier.fillMaxWidth()
                .padding(bottom = 6.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(C.raised)
                .clickable(onClick = go)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                T(n, 17.sp, bold = true)
                T(about, 14.sp, C.dim)
            }
            if (best != null && best > 0)
                T("$best", 18.sp, C.main, bold = true, mod = Modifier.padding(start = 10.dp))
        }
    Fold("Рабочие места", "Подход, Деливери, Руление, Старший смены", icon = Ic.person) {
        fun s(len: Double, rules: Set<Rule>, setup: Setup, d: Int = 3) =
            Sim(
                World.airport(ap),
                minOf(d, World.airport(ap).maxDensity),
                len,
                System.nanoTime(),
                Mods(look = 34.0, extra = true),
                rules = rules,
                weather = Wx.CLEAR,
                setup = setup,
            )
        Item(
            "Руление",
            "Перрон, стоянки и дорожки ваши. Полосу ведёт компьютер.",
            c.posts["taxi"],
        ) {
            start(
                Run(
                    s(
                        300.0,
                        Rule.active(1, 1500) - Rule.FREQ,
                        Setup(tower = true, own = c.own, english = c.english),
                    ),
                    Light.DAY,
                    Kind.TAXI,
                )
            )
        }
        Item(
            "Вдвоём",
            "Один телефон, положите его между собой. Сверху перрон и руление, снизу полоса.",
            null,
        ) {
            start(
                Run(
                    s(300.0, Rule.active(1, 1000) - Rule.FREQ - Rule.BRIEF, Setup(own = c.own), 4),
                    Light.DAY,
                    Kind.DUO,
                )
            )
        }
        Item(
            "Спокойная смена",
            "Без оценок, штрафов и конца. Что не успели вы, сделают за вас.",
            null,
        ) {
            start(
                Run(
                    s(
                        1e7,
                        Rule.active(1, 700) - Rule.FREQ - Rule.BRIEF - Rule.SLOTS - Rule.MOOD,
                        Setup(calm = true, endless = false, own = c.own, twists = emptySet()),
                        2,
                    ),
                    listOf(Light.DAY, Light.DUSK, Light.DAWN).random(),
                    Kind.CALM,
                )
            )
        }
        Btn(
            "Аэродром для них: ${World.airport(ap).name}",
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
            h = 42.dp,
            size = 14.sp,
        ) {
            val l = World.airports + listOfNotNull(World.own)
            ap = l[(l.indexOfFirst { it.id == ap } + 1) % l.size].id
        }
        for (p in POSTS) Item(p.name, p.about, c.posts[p.id]) { post(p) }
    }
}

@Composable
private fun CasesPart(c: Career, start: (Run) -> Unit) =
    Fold(
        "Разборы",
        "Реальные случаи и история Лены. Пройдено ${Cases.all.count { (c.stars[it.id] ?: 0) > 0 }} из ${Cases.all.size}",
        icon = Ic.case_,
    ) {
        for (t in Cases.all.sortedBy { if (it.id[0] == 'r') 0 else 1 }) {
            if (t.id == "r1")
                T(
                    "По реальным случаям",
                    15.sp,
                    C.main,
                    bold = true,
                    mod = Modifier.padding(vertical = 6.dp),
                )
            if (t.id == "c1")
                T("Учебные", 15.sp, C.main, bold = true, mod = Modifier.padding(vertical = 6.dp))
            val on = Cases.open(c, t)
            if (!on && t.id[0] == 'l') {
                if (t.id == "l1")
                    T(
                        "История Лены откроется в карьере после шестой смены.",
                        14.sp,
                        C.dim,
                        mod = Modifier.padding(vertical = 6.dp),
                    )
                continue
            }
            Row(
                Modifier.fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(C.raised)
                    .clickable(enabled = on) { start(Run(t.sim(), t.light, Kind.TASK, task = t)) }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    T(t.name, 16.sp, if (on) C.text else C.dim, bold = true)
                    T(
                        if (on) World.airport(t.airport).name else "Откроется после предыдущих",
                        13.sp,
                        C.dim,
                    )
                }
                Stars(c.stars[t.id] ?: 0)
            }
        }
    }

/** Уровни: по пять на аэропорт, оценка от S до D. */
@Composable
private fun LevelsPart(c: Career, go: (Level) -> Unit) {
    val ports = Levels.ports
    var at by remember {
        mutableStateOf(
            ports.firstOrNull { p -> Levels.of(p).any { (c.stars[it.id] ?: 0) < 2 } }?.id ?: "oms"
        )
    }
    val all = ports.flatMap { Levels.of(it) }
    val done = all.count { (c.stars[it.id] ?: 0) >= 2 }
    val top = all.count { c.stars[it.id] == 5 }
    Fold(
        "Уровни",
        "По пять на аэропорт, оценки от S до D. Пройдено $done из ${all.size}" +
            if (top > 0) ", на S: $top" else "",
        icon = Ic.medal,
    ) {
        for (row in ports.chunked(3)) Row(
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (p in row) {
                val n = Levels.of(p).count { (c.stars[it.id] ?: 0) >= 2 }
                Btn(
                    p.name,
                    Modifier.weight(1f),
                    h = 40.dp,
                    size = 12.sp,
                    color = if (p.id == at) C.pick else if (n == 5) C.good else null,
                ) {
                    at = p.id
                }
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
        for (l in Levels.of(ports.first { it.id == at })) {
            val on = Levels.open(c, l)
            val g = c.stars[l.id] ?: 0
            Row(
                Modifier.fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(C.raised)
                    .clickable(enabled = on) {
                        ru.akimov.podhod.Buzz.click()
                        go(l)
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    T("${l.n}. ${l.name}", 16.sp, if (on) C.text else C.dim, bold = true)
                    T(
                        if (on)
                            l.about +
                                " ${(l.length / 60).toInt()} мин ${if (l.length % 60 > 0) "${(l.length % 60).toInt()} с" else ""}"
                                    .trimEnd()
                        else "Откроется с оценкой C на предыдущем",
                        13.sp,
                        C.dim,
                    )
                }
                if (!on) Icon(Ic.lock, 22.dp, C.dim)
                else
                    Box(
                        Modifier.padding(start = 10.dp)
                            .size(38.dp)
                            .background(
                                when (g) {
                                    5 -> C.main
                                    4 -> C.good
                                    3 -> C.dep
                                    2 -> C.arr
                                    1 -> C.loss
                                    else -> C.ground
                                },
                                RoundedCornerShape(10.dp),
                            ),
                        Alignment.Center,
                    ) {
                        T(
                            if (g == 0) "–" else "${Levels.LETTERS[g]}",
                            19.sp,
                            if (g == 0) C.dim else C.ink,
                            bold = true,
                        )
                    }
            }
        }
    }
}
