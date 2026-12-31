package ru.akimov.podhod.engine

import kotlin.math.ceil

/** Подсказка: что сейчас важнее всего и почему. text — совет, id — о каком борте речь. */
class Tip(val text: String, val id: Int?, val hot: Boolean = false)

object Coach {
    /** Почему команда сейчас не пройдёт; null — можно отдавать. */
    fun block(s: Sim, a: Plane): String? {
        s.y.deny(a, a.ask)?.let {
            return it
        }
        return when (a.ask) {
            Ask.TAKEOFF -> {
                val on = s.planes.firstOrNull { it !== a && s.onRunway(it, s.field.dep) }
                val next =
                    s.planes
                        .filter { it.st == St.FINAL && it.rwy.group == s.rwDep.group }
                        .minByOrNull { it.eta }
                if (s.time < s.closedUntil) "Полоса закрыта, ${a.code} подождёт."
                else if (on != null) "Полоса занята: на ней ${on.code}. Потом выпускайте ${a.code}."
                else if (s.busy(s.field.dep, a)) "На полосе машина. ${a.code} подождёт."
                else
                    s.v.noTakeoff(a)
                        ?: s.y.noTakeoff(a)
                        ?: s.x.noTakeoff(a)
                        ?: if (next != null && next.eta < 11)
                            "${next.code} вот-вот сядет. Пропустите его, потом выпускайте ${a.code}."
                        else if (a.slotFrom > 0 && s.time < a.slotFrom)
                            "У ${a.code} назначено время вылета. Выпускать рано, подождите ещё немного."
                        else null
            }
            Ask.LAND ->
                s.lead(a)?.let {
                    "Перед ${a.code} садится ${it.code}. Разрешение второму дают, когда первый прошёл торец полосы."
                }
                    ?: s.u.shut(a)?.let {
                        "${it.replaceFirstChar { c -> c.uppercase() }}. Посадку ${a.code} сейчас не разрешить."
                    }
            Ask.CROSS ->
                if (s.busy(a.rw, a)) "Полоса занята, ${a.code} пока не пересечёт."
                else
                    s.planes
                        .firstOrNull {
                            it.st == St.FINAL && it.rwy.group == a.rwy.group && it.eta < 11
                        }
                        ?.let { "${it.code} вот-вот сядет, ${a.code} пересечёт после него." }
            Ask.STAND ->
                if (s.options(a).isEmpty())
                    s.holder(a)?.let { h ->
                        if (h.ask == Ask.PUSH)
                            "Нет места: на стоянке ${h.stand!!.id} ${h.code} ждёт выталкивание. Отправьте его."
                        else "Нет места. Раньше всех освободится ${h.stand!!.id}, там ${h.code}."
                    } ?: "Свободных стоянок нет, ждём."
                else null
            Ask.PUSH,
            Ask.HANGAR ->
                if (!s.tailFree(a)) "За хвостом ${a.code} кто-то едет. Подождите." else null
            else -> null
        }
    }

    /** Кто стоит на съезде и не даёт севшему уйти с полосы. */
    fun plug(s: Sim, on: Plane): Plane? =
        if (on.st != St.ROLLOUT || on.exit == null) null
        else
            s.planes.firstOrNull {
                it !== on &&
                    it.st == St.TAXI_IN &&
                    (it.p - on.exit!!.hold).len() < 32 &&
                    (it.ask == Ask.STAND || it.waiting || it.broke || it.jam > 4)
            }

    fun tip(s: Sim): Tip? {
        if (
            s.dialog != null ||
                s.over ||
                !s.u.runway && s.planes.none { it.ask != Ask.NONE && s.u.mine(it) }
        )
            return null
        // Полоса стоит из-за борта на съезде: пока его не убрать, остальное бесполезно.
        s.planes
            .firstNotNullOfOrNull { on -> plug(s, on)?.let { on to it } }
            ?.let { (on, p) ->
                if (p.ask == Ask.STAND && block(s, p) == null)
                    return Tip(
                        "${p.code} закрыл съезд, за ним на полосе ждёт ${on.code}. Скорее дайте ${p.code} стоянку.",
                        p.id,
                        true,
                    )
                if (p.waiting)
                    return Tip(
                        "${p.code} стоит по вашей команде и закрыл съезд. Нажмите «Ехать», иначе ${on.code} не уйдёт с полосы.",
                        p.id,
                        true,
                    )
                val h = if (p.ask == Ask.STAND) s.holder(p) else null
                if (h != null && h.ask == Ask.PUSH && block(s, h) == null)
                    return Tip(
                        "${p.code} закрыл съезд: ему нет места. Вытолкните ${h.code}, стоянка ${h.stand!!.id} освободится.",
                        h.id,
                        true,
                    )
                s.planes
                    .filter { it.st == St.FINAL && it.rwy.group == on.rwy.group }
                    .minByOrNull { it.eta }
                    ?.let { n ->
                        if (n.eta < 14)
                            return Tip(
                                "${on.code} застрял на полосе: съезд занят. Отправьте ${n.code} на второй круг.",
                                n.id,
                                true,
                            )
                    }
            }
        s.u.fail?.let { f ->
            if (s.u.slow)
                return Tip(
                    if (s.u.run(f.a) < s.u.v1(f.a))
                        "Скорость ещё мала: остановиться ${f.a.code} успеет."
                    else
                        "Скорость решения пройдена: ${f.a.code} уже не остановить, пусть взлетает.",
                    f.a.id,
                    true,
                )
        }
        if (s.windTurned && !s.windDone && s.u.runway)
            return Tip(
                "Ветер стал попутным для полосы ${s.rwLand.id}. Смените её на ${s.newRunway}: те, кто уже близко, уйдут на второй круг.",
                null,
                true,
            )
        s.planes
            .filter { it.ask == Ask.AIRWAY && s.u.mine(it) }
            .minByOrNull { it.eta }
            ?.let { a ->
                val b = s.k.best(a)
                if (s.planes.none { it.st == St.FINAL && !it.cleared && !it.app && it.eta < 9 })
                    return Tip(
                        "${a.code} вошёл в зону. ${if (s.k.gap(a, b) < 0) "Места в очереди нет: дайте длинный заход, потом вираж." else if (b == 0) "Впереди свободно, хватит короткого захода." else "Короткий приведёт его вплотную к соседу. Дайте ${Zone.LEGS[b]}."}",
                        a.id,
                        a.eta < s.k.long(a.door, 0, a.rwy) + 3,
                    )
            }
        s.k.outs
            .firstOrNull { it.asks }
            ?.let { o ->
                if (s.time - o.askAt > 3 && s.planes.none { it.ask != Ask.NONE && s.u.mine(it) })
                    return Tip(
                        s.k.cross(o)?.let {
                            "${o.code} просит набор, но на пути ${it.code}. Подождите, пока разойдутся."
                        }
                            ?: if (o.st == 0) "${o.code} взлетел. Дайте ему набор высоты."
                            else "${o.code} у границы зоны. Передайте его Контролю.",
                        null,
                    )
            }
        val near =
            s.planes
                .filter {
                    it.st == St.FINAL &&
                        !it.cleared &&
                        !it.mute &&
                        it.ask == Ask.LAND &&
                        s.u.mine(it)
                }
                .minByOrNull { it.eta }
        // Скоро сядет в чужом следе: пока далеко, интервал ещё можно поправить.
        s.planes
            .filter {
                it.st == St.FINAL && it.eta > 7 && s.tight(it) > 2 && it.rate >= 0.79 && !it.mute
            }
            .minByOrNull { it.eta }
            ?.let { a ->
                val n = ceil(s.tight(a)).toInt()
                if (s.x.canSpeed(a))
                    return Tip(
                        "${a.code} сядет в спутный след, не хватает $n с. Уменьшите ему скорость.",
                        a.id,
                    )
                else if (s.x.canHold(a))
                    return Tip(
                        "${a.code} сядет в спутный след, не хватает $n с. Отправьте его кружить.",
                        a.id,
                    )
            }
        s.planes
            .filter {
                it.st == St.FINAL && it.eta < 16 && it.trouble == null && s.v.gusty(it, it.rwy)
            }
            .minByOrNull { it.eta }
            ?.let {
                if (s.x.canHold(it))
                    return Tip(
                        "Для ${it.code} боковой ветер слишком сильный. Пусть покружит: ветер ослабнет.",
                        it.id,
                        it.eta < 9,
                    )
            }
        val slip = s.planes.filter { it.st == St.FINAL && s.x.slick(it) }.minByOrNull { it.eta }
        if (slip != null && slip.eta < 16)
            return Tip(
                if (s.cars.any { it.plow || it.kind == "Чистка" })
                    "Полоса скользкая. Пустите чистку, а ${slip.code} отправьте кружить."
                else
                    "Сцепление ниже 0,3, садиться нельзя. Вызовите чистку, а ${slip.code} отправьте кружить.",
                slip.id,
                true,
            )
        if (near != null && near.eta < 16 && s.lead(near) == null) {
            val on = s.planes.firstOrNull { it !== near && s.onRunway(it, near.rw) }
            val shut =
                s.time + near.eta < s.closedUntil ||
                    s.y.works?.group == near.rwy.group &&
                        s.time + near.eta > s.y.worksFrom &&
                        s.time + near.eta < s.y.worksTo
            val no = s.u.shut(near)
            return if (shut)
                Tip(
                    "Полоса закрыта. ${near.code} сесть не сможет: отправьте его на второй круг или на запасной.",
                    near.id,
                    near.eta < 7,
                )
            else if (on == null && s.busy(near.rw, near))
                Tip(
                    "На полосе машина. ${near.code} подождёт с посадкой, пока она уедет.",
                    near.id,
                    near.eta < 7,
                )
            else if (no != null)
                Tip(
                    "${no.replaceFirstChar { it.uppercase() }}. Скажите ${near.code} «Продолжайте заход», а не успеет освободиться — второй круг.",
                    near.id,
                    near.eta < 7,
                )
            else if (
                on != null &&
                    (on.st == St.ROLLOUT && plug(s, on) == null || on.st == St.TAKEOFF) &&
                    near.eta > 6
            )
                Tip(
                    "${on.code} сейчас освободит полосу. Посадку ${near.code} уже можно разрешить.",
                    near.id,
                )
            else if (on != null)
                Tip(
                    "${near.code} на подходе, но на полосе ${on.code}. Подождите, пока освободит.",
                    near.id,
                    near.eta < 7,
                )
            else
                Tip(
                    "Полоса свободна. Разрешите посадку ${near.code}, иначе он уйдёт на второй круг.",
                    near.id,
                    near.eta < 7,
                )
        }
        s.cars
            .firstOrNull { !it.on && s.u.runway }
            ?.let { c ->
                val quiet =
                    s.planes.none {
                        it.st == St.FINAL && it.rwy.group == c.rw.group && it.eta < 26
                    } && s.planes.none { s.onGroup(it, c.rw.group) }
                if (quiet && s.time - c.askAt > 4)
                    return Tip(
                        "У полосы ждёт машина: ${c.kind.lowercase()}. Сейчас никого нет, можно пустить.",
                        null,
                        s.time - c.askAt > 28,
                    )
            }
        val wait =
            s.planes
                .filter { it.ask != Ask.NONE && it.st != St.FINAL && s.u.mine(it) }
                .sortedBy { it.askAt }
        val ready = wait.firstOrNull { block(s, it) == null }
        if (ready != null) {
            val c = ready.code
            return Tip(
                when (ready.ask) {
                    Ask.STAND -> "$c сел и ждёт стоянку. Коснитесь его и выберите зелёное место."
                    Ask.PUSH ->
                        "$c готов к вылету. Разрешите выталкивание: тягач выведет его на рулёжку."
                    Ask.TAKEOFF -> "Полоса свободна, рядом никого. Разрешите взлёт $c."
                    Ask.CROSS -> "$c ждёт у полосы. Она свободна, пусть пересекает."
                    Ask.ICE -> "На $c лёд. Отправьте машину облива, без неё взлетать нельзя."
                    Ask.START -> "$c просит запуск двигателей. Сзади никого, разрешайте."
                    Ask.CLEAR ->
                        "$c просит разрешение на вылет. Назовите ему полосу и код ответчика."
                    Ask.PASS ->
                        if (ready.st == St.TAXI_OUT)
                            "$c у предварительного старта. Передайте его тому, кто ведёт полосу."
                        else "$c сошёл с полосы. Передайте его Рулению."
                    Ask.TAXI -> "$c просит руление. Назовите ему путь до полосы."
                    Ask.BYE -> "$c улетел. Передайте его Подходу."
                    Ask.STUCK -> "$c не может разъехаться со встречным. Нажмите «Растащить»."
                    Ask.TUG -> "$c встал и сам не поедет. Отправьте тягач."
                    Ask.MOVE -> "$c просят убрать со стоянки. Выберите ему другое место."
                    Ask.HANGAR -> "$c идёт в ангар. Разрешите буксировку в ангар."
                    else -> return null
                },
                ready.id,
                s.time - ready.askAt > 24,
            )
        }
        wait.firstOrNull()?.let {
            return Tip(block(s, it)!!, it.id)
        }
        if (near != null)
            s.lead(near).let { l ->
                return Tip(
                    if (l == null)
                        "${near.code} скоро будет у полосы. Посадку можно разрешить, если она освободится до него."
                    else
                        "${near.code} идёт следом за ${l.code}. Посадку ему разрешите, когда ${l.code} пройдёт торец.",
                    near.id,
                )
            }
        if (s.time < s.closedUntil)
            return Tip(
                "Полоса закрыта: ${s.closedWhy.lowercase()}. Садящихся отправляйте кружить, вылет подождёт.",
                null,
            )
        return null
    }
}
