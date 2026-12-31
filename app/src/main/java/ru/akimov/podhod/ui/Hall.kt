package ru.akimov.podhod.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min
import ru.akimov.podhod.engine.*
import ru.akimov.podhod.view.Hall
import ru.akimov.podhod.view.Scene

/** Команды, которые можно поставить первыми на карточке борта. */
val FAVS =
    listOf(
        "Второй круг",
        "Пусть кружит",
        "Медленнее",
        "Быстрее",
        "Стоп",
        "Пропустить",
        "Граница",
        "Просить окно",
        "Исполнительный",
        "После севшего",
        "Вперёд соседа",
        "На запасной",
        "Освободить быстрее",
        "Продолжайте заход",
    )

/** Зал терминала вместо карты. Смена при этом идёт. */
@Composable
fun HallView(sim: Sim, scene: Scene, tick: Int, mod: Modifier, close: () -> Unit) {
    val tm = rememberTextMeasurer(0)
    val ctx = LocalContext.current
    val pen = remember { ScreenPen(tm, ctx) }
    Box(mod.clipToBounds().background(Color(0xFFC9CFD2))) {
        Canvas(Modifier.fillMaxSize()) {
            tick.let {}
            // Зал во всю ширину; лишняя высота уходит в пол, лишняя ширина — в поля.
            val k =
                if (size.width / size.height > Hall.W / Hall.H)
                    max(size.height / Hall.H, size.width / Hall.W * 0.62f)
                else size.width / Hall.W
            pen.d = this
            pen.k = k
            pen.ox = (size.width - Hall.W * k) / 2
            pen.oy = 0f
            if (size.height > Hall.H * k)
                drawRect(
                    Color(0xFFCDD1CF),
                    Offset(0f, Hall.H * k - 1),
                    Size(size.width, size.height - Hall.H * k + 1),
                )
            Hall.draw(pen, sim, scene)
        }
        Btn(
            "К полю",
            Modifier.align(Alignment.BottomEnd).padding(10.dp),
            main = true,
            icon = Ic.home,
            click = close,
        )
    }
}

/** Журнал смены: ползунок времени, карта в этот миг и всё, что тогда говорили. */
@Composable
fun TapeScreen(
    sim: Sim,
    light: Light,
    season: Int,
    paint: Pair<Long, Long>,
    from: ((Double) -> Unit)? = null,
    close: () -> Unit,
) {
    val scene =
        remember(sim) {
            Scene(sim, light).also {
                it.season = season
                it.paint = paint
            }
        }
    val clip = remember(sim) { Clip("Журнал", "", -1.0, emptySet()).also { it.frames += sim.film } }
    val t0 = clip.frames.firstOrNull()?.t ?: 0.0
    val t1 = max(t0 + 1, clip.frames.lastOrNull()?.t ?: 1.0)
    var u by remember { mutableDoubleStateOf(if (sim.over) t0 else t1) }
    var play by remember { mutableStateOf(false) }
    var only by remember { mutableIntStateOf(0) }
    LaunchedEffect(play) {
        var last = withFrameNanos { it }
        while (play) {
            val now = withFrameNanos { it }
            u += ((now - last) / 1e9).coerceIn(0.0, 0.1) * 3
            last = now
            if (u >= t1) {
                u = t1
                play = false
            }
        }
    }
    val lines =
        remember(only) {
            sim.tape.filter {
                only == 0 ||
                    only == 1 && it.who != Who.INFO && it.who != Who.ALERT ||
                    only == 2 && it.who == Who.ALERT
            }
        }
    val marks = remember {
        sim.rep.clips.map { it.at to C.loss } +
            sim.z.whys.map { it.t to C.warn } +
            sim.tape.filter { it.who == Who.ALERT }.map { it.t to C.loss }
    }
    val list = rememberLazyListState()
    val here = lines.indexOfLast { it.t <= u + 0.3 }
    LaunchedEffect(here, only) { if (here >= 0) list.animateScrollToItem(max(0, here - 2)) }
    fun clock(t: Double) = "${t.toInt() / 60}:${"%02d".format(t.toInt() % 60)}"
    BoxWithConstraints(Modifier.fillMaxSize().background(C.ground)) {
        val wide = maxWidth > maxHeight
        val map: @Composable (Modifier) -> Unit = { m ->
            if (clip.frames.size < 3)
                Box(m, Alignment.Center) {
                    T("Запись появится через несколько секунд.", 15.sp, C.dim)
                }
            else ReplayView(sim, scene, clip, u, m)
        }
        val desk: @Composable (Modifier) -> Unit = { m ->
            Column(m.background(C.panel).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(clock(u), 22.sp, bold = true, mod = Modifier.weight(1f))
                    IconBtn(Ic.left, "На десять секунд назад", size = 42.dp) {
                        play = false
                        u = max(t0, u - 10)
                    }
                    Spacer(Modifier.width(6.dp))
                    IconBtn(
                        if (play) Ic.pause else Ic.play,
                        if (play) "Пауза" else "Пуск",
                        color = C.main,
                        size = 42.dp,
                    ) {
                        if (u >= t1 - 0.1) u = t0
                        play = !play
                    }
                    Spacer(Modifier.width(6.dp))
                    IconBtn(Ic.right, "На десять секунд вперёд", size = 42.dp) {
                        play = false
                        u = min(t1, u + 10)
                    }
                    Spacer(Modifier.width(6.dp))
                    IconBtn(Ic.x, "Закрыть журнал", size = 42.dp, click = close)
                }
                Canvas(
                    Modifier.fillMaxWidth().height(40.dp).pointerInput(sim) {
                        awaitEachGesture {
                            var c = awaitFirstDown()
                            play = false
                            while (true) {
                                u = t0 + (c.position.x / size.width).coerceIn(0f, 1f) * (t1 - t0)
                                c.consume()
                                val e =
                                    awaitPointerEvent().changes.firstOrNull { it.id == c.id }
                                        ?: break
                                if (!e.pressed) break
                                c = e
                            }
                        }
                    }
                ) {
                    val y = size.height / 2
                    val h = 6.dp.toPx()
                    fun x(t: Double) =
                        ((t - t0) / (t1 - t0)).toFloat().coerceIn(0f, 1f) * size.width
                    drawRoundRect(
                        C.raised,
                        Offset(0f, y - h / 2),
                        Size(size.width, h),
                        androidx.compose.ui.geometry.CornerRadius(h),
                    )
                    drawRoundRect(
                        C.arr,
                        Offset(0f, y - h / 2),
                        Size(x(u), h),
                        androidx.compose.ui.geometry.CornerRadius(h),
                    )
                    for ((t, c) in marks) drawRect(
                        c,
                        Offset(x(t) - 1.5.dp.toPx(), y - 11.dp.toPx()),
                        Size(3.dp.toPx(), 22.dp.toPx()),
                    )
                    drawCircle(C.main, 9.dp.toPx(), Offset(x(u), y))
                }
                if (from != null)
                    Btn(
                        "Играть отсюда, с ${clock(u)}",
                        Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        main = true,
                        h = 44.dp,
                        size = 15.sp,
                        icon = Ic.play,
                    ) {
                        play = false
                        from(u)
                    }
                Seg(listOf("Всё", "Эфир", "Тревоги"), only) { only = it }
                LazyColumn(Modifier.weight(1f).padding(top = 6.dp), list) {
                    items(lines) { l ->
                        val on = lines.getOrNull(here) === l
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(R12)
                                .background(if (on) C.raised else Color.Transparent)
                                .clickable {
                                    play = false
                                    u = l.t.coerceIn(t0, t1)
                                }
                                .padding(horizontal = 6.dp, vertical = 5.dp)
                        ) {
                            T(clock(l.t), 13.sp, C.dim, mod = Modifier.width(42.dp))
                            T(l.text, 14.sp, if (l.t > u + 0.3) C.dim else tint(l.who))
                        }
                    }
                }
            }
        }
        if (wide)
            Row(Modifier.fillMaxSize()) {
                map(Modifier.weight(1f).fillMaxHeight())
                desk(Modifier.width(360.dp).fillMaxHeight())
            }
        else
            Column(Modifier.fillMaxSize()) {
                map(Modifier.weight(1f).fillMaxWidth())
                desk(Modifier.weight(0.95f).fillMaxWidth())
            }
    }
}
