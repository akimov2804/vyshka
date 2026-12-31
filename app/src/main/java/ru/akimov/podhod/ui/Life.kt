package ru.akimov.podhod.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.akimov.podhod.engine.*

/** Раздел, который раскрывается касанием: длинные списки не занимают весь экран. */
@Composable
fun Fold(
    title: String,
    sub: String,
    open: Boolean = false,
    hot: Boolean = false,
    icon: String? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    var on by remember(title) { mutableStateOf(open) }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(R18).background(C.panel)) {
        Row(
            Modifier.fillMaxWidth()
                .clickable {
                    ru.akimov.podhod.Buzz.click()
                    on = !on
                }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Badge(icon, if (hot) C.main else C.dep)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                T(title, 17.sp, bold = true)
                if (sub.isNotEmpty()) T(sub, 14.sp, if (hot) C.main else C.dim)
            }
            Icon(if (on) Ic.up else Ic.down, 22.dp, C.dim, Modifier.padding(start = 8.dp))
        }
        if (on) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), content = body)
    }
}

@Composable
fun SkillsPart(c: Career, saved: () -> Unit) =
    Fold(
        "Навыки",
        if (c.points > 0) "Свободных очков: ${c.points}"
        else "Следующее очко через ${250 - c.exp % 250} опыта",
        hot = c.points > 0 && Skills.all.any { c.skill(it.id) < 3 },
        icon = Ic.bulb,
    ) {
        for (s in Skills.all) {
            val l = c.skill(s.id)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    T(s.name + "  " + "●".repeat(l) + "○".repeat(3 - l), 16.sp, bold = true)
                    T(s.about, 14.sp, C.dim)
                }
                if (l < 3)
                    Btn("Учить", Modifier.width(88.dp), on = c.points > 0, h = 44.dp, main = true) {
                        if (c.learn(s.id)) saved()
                    }
                else T("Выучено", 15.sp, C.good, bold = true)
            }
        }
    }

@Composable
fun QualsPart(c: Career, exam: (Qual) -> Unit) =
    Fold(
        "Допуски",
        Quals.all
            .count { c.qual(it.id) > 0 }
            .let {
                if (it == 0) "Прибавляют опыт, действуют ${Quals.DAYS} дней" else "Действуют: $it"
            },
        icon = Ic.badge,
    ) {
        for (q in Quals.all) {
            val d = c.qual(q.id)
            val can = c.exp >= q.exp
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    T(q.name, 16.sp, if (can) C.text else C.dim, bold = true)
                    T(
                        q.about +
                            if (!can) ". Нужен опыт ${q.exp}"
                            else if (d > 0) ". Ещё $d дн."
                            else if (q.id in c.quals) ". Срок вышел" else "",
                        14.sp,
                        if (d in 1..4) C.warn else C.dim,
                    )
                }
                Btn(
                    if (d > 0) "Подтвердить" else "Сдать",
                    Modifier.width(118.dp),
                    on = can && d < Quals.DAYS - 5,
                    h = 44.dp,
                    size = 14.sp,
                    main = d == 0,
                ) {
                    exam(q)
                }
            }
        }
    }

@Composable
fun DealsPart(c: Career, saved: () -> Unit) =
    Fold(
        "Договоры",
        if (c.deals.isEmpty()) "Авиакомпании платят за чистые смены"
        else "Подписано ${c.deals.size} из 2",
        icon = Ic.hand,
    ) {
        T(
            "Рейсов этой компании станет больше. За каждую смену от 72 баллов она платит, после трёх плохих уходит. Можно держать два договора.",
            14.sp,
            C.dim,
            mod = Modifier.padding(bottom = 6.dp),
        )
        for (a in Deals.offers()) {
            val on = a.code in c.deals
            val bad = c.deals[a.code] ?: 0
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    T(a.call, 16.sp, bold = true)
                    T(
                        "${mln(Deals.pay(a))} за смену" +
                            if (bad > 0) ", предупреждений $bad из 3" else "",
                        14.sp,
                        if (bad > 0) C.warn else C.dim,
                    )
                }
                Btn(
                    if (on) "Расторгнуть" else "Подписать",
                    Modifier.width(118.dp),
                    on = on || c.deals.size < 2 && c.shifts >= 3,
                    h = 44.dp,
                    size = 14.sp,
                    color = if (on) C.pick else null,
                ) {
                    if (on) c.deals.remove(a.code) else c.deals[a.code] = 0
                    saved()
                }
            }
        }
        if (c.shifts < 3) T("Предложат после трёх смен.", 14.sp, C.warn)
    }

@Composable
fun MailPart(c: Career, saved: () -> Unit) {
    if (c.mail.isEmpty()) return
    Fold(
        "Письма и заметки",
        if (c.mailNew > 0) "Новых: ${c.mailNew}" else "Всего ${c.mail.size}",
        hot = c.mailNew > 0,
        icon = Ic.mail,
    ) {
        LaunchedEffect(Unit) {
            if (c.mailNew > 0) {
                c.mailNew = 0
                saved()
            }
        }
        for (m in c.mail) Column(
            Modifier.fillMaxWidth()
                .padding(bottom = 8.dp)
                .background(C.arr, RoundedCornerShape(12.dp))
                .padding(12.dp)
        ) {
            T(m.substringBefore('|'), 14.sp, Color(0xFF5E4C12), bold = true)
            T(m.substringAfter('|'), 16.sp, C.ink)
        }
    }
}

@Composable
fun CaptainsPart(c: Career) =
    Fold(
        "Командиры",
        c.rel.values
            .count { it >= 3 }
            .let { if (it == 0) "Кого вы уже слышали в эфире" else "Доверяют вам: $it" },
        icon = Ic.person,
    ) {
        val met = Captains.all.filter { it.id in c.rel }
        if (met.isEmpty())
            T("Пока ни с кем не знакомы. Их голоса появятся с опытом 150.", 15.sp, C.dim)
        for (p in met) {
            val r = c.rel[p.id] ?: 0
            Row(
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    T(p.name, 16.sp, bold = true)
                    T(p.habit, 14.sp, C.dim)
                }
                T(
                    if (r >= 3) "доверяет"
                    else if (r > 0) "знакомы" else if (r < 0) "недоволен" else "присматривается",
                    14.sp,
                    if (r >= 3) C.good else if (r < 0) C.loss else C.dim,
                    bold = true,
                )
            }
        }
    }

@Composable
fun AwardsPart(c: Career) =
    Fold("Награды", "${c.awards.size} из ${Awards.all.size}", icon = Ic.medal) {
        for (a in Awards.all.sortedBy { it.id !in c.awards }) {
            val on = a.id in c.awards
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (on) Ic.star else Ic.star0, 24.dp, if (on) C.main else C.line)
                Spacer(Modifier.width(12.dp))
                Column {
                    T(a.name, 16.sp, if (on) C.text else C.dim, bold = true)
                    T(a.about, 14.sp, C.dim)
                }
            }
        }
    }

/** Графики и средние по всем сменам. */
@Composable
fun StatsPart(c: Career) =
    Fold("Подробная статистика", "Оценки, время ответа, аэродромы", icon = Ic.chart) {
        val h = c.history.mapNotNull { it.split(";").getOrNull(1)?.toIntOrNull() }.reversed()
        if (h.isEmpty()) {
            T("Появится после первой смены.", 15.sp, C.dim)
            return@Fold
        }
        T(
            "Оценка по сменам, последние ${h.size}",
            14.sp,
            C.dim,
            mod = Modifier.padding(bottom = 6.dp),
        )
        Row(
            Modifier.fillMaxWidth().height(96.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            for (v in h) Column(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (h.size <= 12) T("$v", 11.sp, C.dim, lines = 1)
                Box(
                    Modifier.fillMaxWidth()
                        .fillMaxHeight((v / 118f).coerceIn(0.02f, 1f))
                        .background(C.dep, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                )
            }
        }
        val r =
            c.react
                .mapNotNull { (k, v) ->
                    Ask.values()
                        .firstOrNull { it.name == k }
                        ?.let { a -> Triple(a.ru, v.first / v.second.coerceAtLeast(1), v.second) }
                }
                .filter { it.third > 0 && it.first.isNotEmpty() }
                .sortedByDescending { it.second }
        if (r.isNotEmpty()) {
            T(
                "Сколько просьба ждёт вашего ответа, в среднем",
                14.sp,
                C.dim,
                mod = Modifier.padding(top = 14.dp, bottom = 4.dp),
            )
            val mx = r.maxOf { it.second }.coerceAtLeast(1.0)
            for ((n, v, k) in r) Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T(n, 14.sp, mod = Modifier.width(96.dp), lines = 1)
                Box(Modifier.weight(1f)) {
                    Box(
                        Modifier.fillMaxWidth((v / mx).toFloat().coerceIn(0.02f, 1f))
                            .height(12.dp)
                            .background(C.main, RoundedCornerShape(2.dp))
                    )
                }
                T(
                    "${"%.1f".format(v).replace('.', ',')} с, $k раз",
                    13.sp,
                    C.dim,
                    mod = Modifier.width(104.dp).padding(start = 8.dp),
                    lines = 1,
                )
            }
        }
        T("Смены по аэродромам", 14.sp, C.dim, mod = Modifier.padding(top = 14.dp, bottom = 4.dp))
        for ((k, v) in c.at.entries.sortedByDescending { it.value }) Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp)
        ) {
            T(
                if (k == "own") World.own?.name ?: "Свой"
                else World.airports.firstOrNull { it.id == k }?.name ?: k,
                15.sp,
                mod = Modifier.weight(1f),
            )
            T("$v", 15.sp, bold = true)
        }
        val n = c.totalLanded + c.totalDeparted
        if (n > 0)
            T(
                "Нарушений на сто бортов: ${"%.1f".format(c.losses * 100.0 / n).replace('.', ',')}",
                15.sp,
                mod = Modifier.padding(top = 10.dp),
            )
    }

/** Конструктор своего аэродрома: схема перерисовывается сразу. */
@Composable
fun BuilderScreen(c: Career, close: () -> Unit) {
    val d = remember { Draft.parse(c.draft) ?: Draft() }
    var v by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    val pic =
        remember(v) {
            val old = World.own
            World.own = World.draft(d)
            Art.forgetOwn()
            val p = Art.get(ctx, "own")
            World.own = old
            Art.forgetOwn()
            p
        }
    BackHandler(onBack = close)
    @Composable
    fun RowScope.Step(n: String, now: String, less: Boolean, more: Boolean, f: (Int) -> Unit) {
        Column(Modifier.weight(1f)) {
            T("$n: $now", 15.sp, bold = true, lines = 1)
            Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Btn("−", Modifier.weight(1f), on = less, h = 40.dp) {
                    f(-1)
                    v++
                }
                Btn("+", Modifier.weight(1f), on = more, h = 40.dp) {
                    f(1)
                    v++
                }
            }
        }
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(C.ground).windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val wide = maxWidth > maxHeight
        val tools: @Composable () -> Unit = {
            Column(
                Modifier.padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Field("Название", d.name, 12) { d.name = it }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Step("Полоса", "${d.run * 6} м", d.run > 400, d.run < 520) { d.run += it * 40 }
                    Step("Выходы", "${d.exits}", d.exits > 3, d.exits < 5) { d.exits += it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Step("Стоянки", "${d.stands}", d.stands > 4 && d.stands > d.big, d.stands < 8) {
                        d.stands += it
                    }
                    Step("Из них большие", "${d.big}", d.big > 0, d.big < 3) { d.big += it }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Step("Проезды", "${d.links}", d.links > 2, d.links < 4) { d.links += it }
                    Btn(
                        if (d.right) "Полоса справа" else "Полоса слева",
                        Modifier.weight(1f),
                        h = 40.dp,
                        size = 14.sp,
                    ) {
                        d.right = !d.right
                        v++
                    }
                }
                T(
                    "Чем чаще выходы, тем раньше освобождается полоса. Мало проездов — больше заторов.",
                    13.sp,
                    C.dim,
                )
            }
        }
        Column(Modifier.fillMaxSize()) {
            if (wide)
                Row(Modifier.weight(1f)) {
                    Image(
                        pic,
                        null,
                        Modifier.weight(1f).fillMaxHeight().padding(8.dp),
                        contentScale = ContentScale.Fit,
                    )
                    Column(
                        Modifier.width(360.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 8.dp)
                    ) {
                        tools()
                    }
                }
            else {
                Image(
                    pic,
                    null,
                    Modifier.weight(1f).fillMaxWidth().padding(8.dp),
                    contentScale = ContentScale.Fit,
                )
                tools()
            }
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Btn("Отмена", Modifier.weight(1f), h = 54.dp, click = close)
                Btn("Построить", Modifier.weight(1.6f), h = 54.dp, main = true) {
                    c.draft = d.code()
                    World.own = World.draft(d)
                    Art.forgetOwn()
                    close()
                }
            }
        }
    }
}
