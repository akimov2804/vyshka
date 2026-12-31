package ru.akimov.podhod.engine

/** Первая смена с Воронцовым. next — шаг закрывается кнопкой, иначе проверкой done. */
class Lesson(
    val text: String,
    val pause: Boolean = false,
    val next: Boolean = false,
    val done: (Tutorial, Int?) -> Boolean = { _, _ -> false },
    val begin: (Tutorial) -> Unit = {},
)

class Tutorial(val sim: Sim) {
    var i = 0
        private set

    var ac: Plane? = null
    val finished
        get() = i >= steps.size

    val step
        get() = steps[i.coerceAtMost(steps.size - 1)]

    private val steps =
        listOf(
            Lesson(
                "Это Омск с нашей вышки. Справа полоса, слева терминал и стоянки, внизу Иртыш. Самолёт садится, рулит к терминалу, разгружается и улетает снова.",
                pause = true,
                next = true,
            ),
            Lesson(
                "Внизу экрана появился борт на прямой. Плашка показывает, чего он ждёт и сколько секунд осталось. Нажми «Посадка».",
                done = { t, _ -> t.ac!!.cleared },
                begin = { it.ac = it.sim.spawn { ty -> ty.size == Size.M } },
            ),
            Lesson(
                "Он сядет и сам освободит полосу. Пока смотри.",
                done = { t, _ -> t.ac!!.ask == Ask.STAND || t.ac!!.stand != null },
            ),
            Lesson(
                "Теперь ему нужна стоянка. Коснись самолёта: свободные места загорятся зелёным. Выбери любое.",
                done = { t, _ -> t.ac!!.stand != null },
            ),
            Lesson(
                "Поехал. На стоянке его разгрузят и заправят, кольцо покажет, сколько осталось.",
                done = { t, _ -> t.ac!!.ask == Ask.CLEAR || t.ac!!.routed },
                begin = { it.ac!!.let { a -> a.serviceT = 8.0 } },
            ),
            Lesson(
                "Экипаж просит разрешение на вылет. Нажми «Разрешение»: ты назовёшь ему город, полосу и код ответчика.",
                done = { t, _ -> t.ac!!.routed },
            ),
            Lesson(
                "Готов к вылету. Нажми «Вытолкнуть»: тягач выведет его на рулёжку, двигатели он запустит по дороге.",
                done = { t, _ -> t.ac!!.st != St.STAND },
            ),
            Lesson(
                "Дальше сам он не поедет. Когда попросит, нажми «Предварительный» и дай ему путь к полосе.",
                done = { t, _ -> t.ac!!.taxied },
            ),
            Lesson(
                "Он докатится до полосы и остановится у линии «стоп». Это предварительный старт. Перед взлётом всегда смотри, кто на прямой.",
                done = { t, _ -> t.ac!!.ask == Ask.TAKEOFF },
            ),
            Lesson(
                "Полоса свободна, на прямой никого. Коснись самолёта и нажми «Исполнительный»: он займёт полосу и будет ждать. Если спешишь, есть «Взлёт с ходу».",
                done = { t, _ ->
                    t.ac!!.st == St.LINEUP || t.ac!!.st == St.TAKEOFF || t.sim.rep.departed > 0
                },
            ),
            Lesson("Стоит на полосе. Нажми «Взлёт».", done = { t, _ -> t.sim.rep.departed > 0 }),
            Lesson(
                "Главное правило: на полосе всегда один. Выпустишь взлетающего перед садящимся, и тот уйдёт на второй круг. Два опасных случая, и смену снимут.",
                pause = true,
                next = true,
            ),
            Lesson(
                "В углу карты ветер. Садятся и взлетают ему навстречу. Развернётся — смени полосу, иначе попутный ветер её закроет.",
                pause = true,
                next = true,
            ),
            Lesson(
                "Плашка краснеет, если борт ждёт слишком долго. Коснись самолёта не по делу, и внизу появятся другие команды: остановить, увести на второй круг. Всё, вышка твоя.",
                pause = true,
                next = true,
            ),
        )

    fun update(selected: Int?): Boolean {
        if (finished) return true
        ac?.let {
            if (it.st == St.TAXI_IN || it.st == St.STAND) {
                if (it.st == St.STAND && it.doneAt - sim.time > 8) it.doneAt = sim.time + 8
            }
        }
        if (step.done(this, selected)) advance()
        return finished
    }

    fun advance() {
        i++
        if (!finished) step.begin(this)
    }
}
