package ru.akimov.podhod.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.akimov.podhod.R

/** Жёлтый, как аэродромный указатель, — всё, что можно нажать. Прилёт бежевый, вылет голубой. */
object C {
    val ground = Color(0xFF0E161D)
    val scope = Color(0xFF131D25)
    val panel = Color(0xFF18232C)
    val raised = Color(0xFF253542)
    val line = Color(0xFF3A4D5B)
    val text = Color(0xFFEEF3F6)
    val dim = Color(0xFF9DAEBA)
    val main = Color(0xFFFFCE45)
    /** Выбранный вариант: белый, чтобы не спорил с жёлтой кнопкой действия. */
    val pick = Color(0xFFE4EBF0)
    val arr = Color(0xFFF2E2B4)
    val dep = Color(0xFFADD8F5)
    val ink = Color(0xFF17212A)
    val warn = Color(0xFFFFA24A)
    /** Дальтоникам: оранжевый вместо красного, голубой вместо зелёного. */
    var blind by androidx.compose.runtime.mutableStateOf(false)
    var scale by androidx.compose.runtime.mutableFloatStateOf(1f)
    val loss
        get() = if (blind) Color(0xFFFF8A3D) else Color(0xFFFF6B5E)

    val good
        get() = if (blind) Color(0xFF7CC4FF) else Color(0xFF7FD6A2)

    val storm = Color(0xFFB08BD0)
}

/** Узкий шрифт остаётся подписям на карте. */
val Cond = FontFamily(Font(R.font.rc_regular), Font(R.font.rc_bold, FontWeight.Bold))
val Sans = FontFamily(Font(R.font.golos_regular), Font(R.font.golos_semi, FontWeight.Bold))

val R12 = RoundedCornerShape(12.dp)
val R14 = RoundedCornerShape(14.dp)
val R18 = RoundedCornerShape(18.dp)

@Composable
fun T(
    s: String,
    size: TextUnit = 16.sp,
    color: Color = C.text,
    bold: Boolean = false,
    mod: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
    mono: Boolean = false,
) {
    // Golos шире прежнего узкого шрифта, поэтому кегль чуть меньше.
    val z = size * C.scale * 0.94f
    Text(
        s,
        mod,
        color = color,
        fontSize = z,
        fontFamily = Sans,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        lineHeight = z * 1.32f,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        textAlign = align,
    )
}

private val shapes = HashMap<String, Path>()

@Composable
fun Icon(d: String, size: Dp = 22.dp, color: Color = C.text, mod: Modifier = Modifier) {
    val p = shapes.getOrPut(d) { PathParser().parsePathString(d).toPath() }
    Canvas(mod.size(size)) {
        val k = this.size.width / 24f
        scale(k, k, Offset.Zero) { drawPath(p, color) }
    }
}

@Composable
fun Btn(
    s: String,
    mod: Modifier = Modifier,
    on: Boolean = true,
    main: Boolean = false,
    color: Color? = null,
    h: Dp = 48.dp,
    size: TextUnit = 16.sp,
    icon: String? = null,
    click: () -> Unit,
) {
    val bg = if (!on) C.panel else color ?: if (main) C.main else C.raised
    val fg = if (!on) C.dim.copy(alpha = 0.6f) else if (main || color != null) C.ink else C.text
    Row(
        mod.heightIn(min = h)
            .clip(R14)
            .background(bg)
            .clickable(enabled = on, role = Role.Button) {
                ru.akimov.podhod.Buzz.click()
                click()
            }
            .padding(horizontal = if (size < 15.sp) 8.dp else 12.dp, vertical = 6.dp),
        Arrangement.Center,
        Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, if (h > 50.dp) 24.dp else 20.dp, fg)
            Spacer(Modifier.width(8.dp))
        }
        T(s, size, fg, bold = true, align = TextAlign.Center, lines = 3)
    }
}

/** Квадратная кнопка со значком. */
@Composable
fun IconBtn(
    d: String,
    name: String,
    mod: Modifier = Modifier,
    color: Color? = null,
    size: Dp = 46.dp,
    click: () -> Unit,
) {
    Box(
        mod.size(size)
            .clip(R14)
            .background(color ?: C.raised)
            .clickable(role = Role.Button, onClickLabel = name) {
                ru.akimov.podhod.Buzz.click()
                click()
            }
            .semantics { contentDescription = name },
        Alignment.Center,
    ) {
        Icon(d, 24.dp, if (color != null) C.ink else C.text)
    }
}

/** Кнопка поверх карты: значок и подпись под ним. */
@Composable
fun MapBtn(d: String, name: String, color: Color? = null, click: () -> Unit) {
    Column(
        Modifier.width(60.dp)
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(color ?: Color(0xE60E161D))
            .clickable(role = Role.Button) {
                ru.akimov.podhod.Buzz.click()
                click()
            }
            .padding(vertical = 6.dp),
        Arrangement.Center,
        Alignment.CenterHorizontally,
    ) {
        val fg = if (color != null) C.ink else C.text
        Icon(d, 23.dp, fg)
        T(name, 12.sp, fg, lines = 1)
    }
}

@Composable
fun Bar(v: Float, color: Color, mod: Modifier = Modifier) {
    Box(mod.height(6.dp).clip(CircleShape).background(C.raised)) {
        Box(
            Modifier.fillMaxHeight()
                .fillMaxWidth(v.coerceIn(0f, 1f))
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
fun Stat(name: String, value: String, mod: Modifier = Modifier, color: Color = C.text) {
    Column(mod) {
        T(value, 21.sp, color, bold = true, lines = 1)
        T(name, 13.sp, C.dim, lines = 1)
    }
}

@Composable
fun Panel(mod: Modifier = Modifier, body: @Composable ColumnScope.() -> Unit) {
    Column(mod.fillMaxWidth().background(C.panel, R18).padding(16.dp), content = body)
}

/** Значок в тёмном квадрате слева от строки. */
@Composable
fun Badge(d: String, color: Color = C.main) {
    Box(Modifier.size(42.dp).background(C.raised, R12), Alignment.Center) { Icon(d, 23.dp, color) }
}

/** Строка-карточка: значок, заголовок, пояснение, стрелка. */
@Composable
fun Item(
    d: String,
    title: String,
    sub: String,
    mod: Modifier = Modifier,
    tint: Color = C.main,
    end: @Composable () -> Unit = { Icon(Ic.right, 22.dp, C.dim) },
    click: (() -> Unit)? = null,
) {
    Row(
        mod.fillMaxWidth()
            .clip(R18)
            .background(C.panel)
            .then(
                if (click != null)
                    Modifier.clickable {
                        ru.akimov.podhod.Buzz.click()
                        click()
                    }
                else Modifier
            )
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Badge(d, tint)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            T(title, 17.sp, bold = true)
            if (sub.isNotEmpty()) T(sub, 14.sp, C.dim)
        }
        end()
    }
}

/** Выбор одного из нескольких: общая дорожка, выбранное подсвечено. */
@Composable
fun Seg(all: List<String>, now: Int, mod: Modifier = Modifier, set: (Int) -> Unit) {
    Row(
        mod.fillMaxWidth().background(C.ground, R14).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        all.forEachIndexed { i, s ->
            Box(
                Modifier.weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (i == now) C.pick else Color.Transparent)
                    .clickable(role = Role.RadioButton) {
                        ru.akimov.podhod.Buzz.click()
                        set(i)
                    }
                    .padding(horizontal = 4.dp),
                Alignment.Center,
            ) {
                T(
                    s,
                    14.sp,
                    if (i == now) C.ink else C.text,
                    bold = i == now,
                    align = TextAlign.Center,
                    lines = 2,
                )
            }
        }
    }
}

@Composable
fun Switch(on: Boolean) {
    Box(
        Modifier.size(48.dp, 28.dp)
            .background(if (on) C.main else C.raised, CircleShape)
            .padding(3.dp),
        if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(22.dp).background(if (on) C.ink else C.dim, CircleShape))
    }
}

@Composable
fun Title(s: String, end: String = "", top: Dp = 20.dp) {
    Row(
        Modifier.fillMaxWidth().padding(top = top, bottom = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        T(s, 19.sp, bold = true, mod = Modifier.weight(1f))
        if (end.isNotEmpty()) T(end, 14.sp, C.dim)
    }
}

fun Modifier.outline(c: Color) = this.border(2.dp, c, R18)
