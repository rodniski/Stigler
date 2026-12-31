package app.stigler.core.workout

import app.stigler.core.demo.DemoLibrary

/**
 * Monta a ficha inicial a partir dos dias de treino por semana do perfil.
 *
 * Escolhas, todas conservadoras, para quem está começando ou tem pouco tempo de treino:
 * - 0 dias: ficha sem treinos;
 * - 1 dia: um treino de corpo inteiro;
 * - 2 e 3 dias: treinos A/B e A/B/C de corpo inteiro;
 * - 4 dias: superior e inferior, duas vezes;
 * - 5 dias: empurrar, puxar e pernas, mais um superior e um inferior;
 * - 6 e 7 dias: empurrar, puxar e pernas, duas vezes. Com 7, o domingo fica de descanso.
 *
 * Cada treino tem de 5 a 7 exercícios, com 2 ou 3 séries. Os exercícios grandes vão de 8 a 12
 * repetições com 2 a 3 sobrando; os pequenos, de 10 a 15 com 1 a 2 sobrando. A carga sobe pela
 * dupla progressão ([DoubleProgression]).
 *
 * Só entram exercícios da biblioteca de demonstrações ([DemoLibrary]), com o mesmo id e o mesmo
 * nome de lá: toda linha da ficha, e toda alternativa, tem demonstração. A alternativa só existe
 * quando há na biblioteca um exercício do mesmo tipo (por repetição ou por tempo, por lado ou não),
 * porque a troca na tela muda o nome e a demonstração, não a contagem.
 *
 * É uma sugestão geral de ponto de partida, não uma prescrição individual.
 */
object RoutineGenerator {

    /** Dias da semana de cada treino (1 = segunda), espalhados para dar descanso entre eles. */
    private val weekdays: Map<Int, List<Int>> = mapOf(
        1 to listOf(1),
        2 to listOf(1, 4),
        3 to listOf(1, 3, 5),
        4 to listOf(1, 2, 4, 5),
        5 to listOf(1, 2, 3, 5, 6),
        6 to listOf(1, 2, 3, 4, 5, 6),
    )

    /** Séries, repetições, sobra e descanso de um tipo de exercício. */
    private enum class Dose(
        val sets: Int,
        val repMin: Int,
        val repMax: Int,
        val rirMin: Int?,
        val rirMax: Int?,
        val restSeconds: Int,
    ) {
        /** Exercício grande, de mais de uma articulação. */
        COMPOUND(3, 8, 12, 2, 3, 120),

        /** Perna de um lado por vez: duas séries por lado já dão o volume. */
        SINGLE_LEG(2, 8, 12, 2, 3, 90),

        /** Exercício pequeno, de uma articulação. */
        ISOLATION(2, 10, 15, 1, 2, 60),

        /** Sustentação por tempo, em segundos. Não se conta sobra. */
        HOLD(3, 20, 40, null, null, 60),

        /** Abdominal de controle, por repetição. Não se conta sobra. */
        CORE(2, 8, 12, null, null, 60),
    }

    /** Um exercício da biblioteca com o que a ficha precisa saber dele. */
    private class Entry(val movement: Movement, val dose: Dose)

    // O padrão de movimento é dito aqui, e não deduzido do nome: "Panturrilha no leg press" não é
    // agachamento, e "Subida no banco" é.
    private val catalog: Map<String, Entry> = mapOf(
        "agachamento_goblet" to Entry(Movement.SQUAT, Dose.COMPOUND),
        "leg_press" to Entry(Movement.SQUAT, Dose.COMPOUND),
        "afundo_para_tras_halteres" to Entry(Movement.SQUAT, Dose.SINGLE_LEG),
        "step_up" to Entry(Movement.SQUAT, Dose.SINGLE_LEG),
        "terra_romeno_halteres" to Entry(Movement.HINGE, Dose.COMPOUND),
        "elevacao_quadril_halter" to Entry(Movement.HINGE, Dose.COMPOUND),
        "mesa_flexora" to Entry(Movement.OTHER, Dose.ISOLATION),
        "panturrilha_em_pe_halter" to Entry(Movement.OTHER, Dose.ISOLATION),
        "panturrilha_leg_press" to Entry(Movement.OTHER, Dose.ISOLATION),
        "supino_halteres_reto" to Entry(Movement.PUSH_HORIZONTAL, Dose.COMPOUND),
        "supino_inclinado_halteres" to Entry(Movement.PUSH_HORIZONTAL, Dose.COMPOUND),
        "flexao_maos_no_banco" to Entry(Movement.PUSH_HORIZONTAL, Dose.COMPOUND),
        "flexao_pes_elevados" to Entry(Movement.PUSH_HORIZONTAL, Dose.COMPOUND),
        "desenvolvimento_halteres_sentado" to Entry(Movement.PUSH_VERTICAL, Dose.COMPOUND),
        "desenvolvimento_maquina" to Entry(Movement.PUSH_VERTICAL, Dose.COMPOUND),
        "elevacao_lateral_halteres" to Entry(Movement.LATERAL_RAISE, Dose.ISOLATION),
        "elevacao_lateral_polia" to Entry(Movement.LATERAL_RAISE, Dose.ISOLATION),
        "triceps_polia" to Entry(Movement.TRICEPS, Dose.ISOLATION),
        "triceps_frances_halter" to Entry(Movement.TRICEPS, Dose.ISOLATION),
        "remada_curvada_halteres" to Entry(Movement.PULL_HORIZONTAL, Dose.COMPOUND),
        "remada_maquina" to Entry(Movement.PULL_HORIZONTAL, Dose.COMPOUND),
        "remada_baixa_polia" to Entry(Movement.PULL_HORIZONTAL, Dose.COMPOUND),
        "remada_unilateral_halter" to Entry(Movement.PULL_HORIZONTAL, Dose.COMPOUND),
        "puxada_polia_alta" to Entry(Movement.PULL_VERTICAL, Dose.COMPOUND),
        "barra_fixa_elastico" to Entry(Movement.PULL_VERTICAL, Dose.COMPOUND),
        "rosca_direta_halteres" to Entry(Movement.CURL, Dose.ISOLATION),
        "rosca_martelo" to Entry(Movement.CURL, Dose.ISOLATION),
        "prancha" to Entry(Movement.CORE_HOLD, Dose.HOLD),
        "prancha_joelhos" to Entry(Movement.CORE_HOLD, Dose.HOLD),
        "dead_bug" to Entry(Movement.OTHER, Dose.CORE),
        "abdominal_reto" to Entry(Movement.OTHER, Dose.ISOLATION),
    )

    /** Uma linha de treino: id do exercício e, quando há, id da alternativa. */
    private class Line(val id: String, val alternativeId: String? = null)

    private infix fun String.or(alternativeId: String) = Line(this, alternativeId)

    private fun only(id: String) = Line(id)

    private val goblet = "agachamento_goblet" or "leg_press"
    private val legPress = "leg_press" or "agachamento_goblet"
    private val lunge = "afundo_para_tras_halteres" or "step_up"
    private val stepUp = "step_up" or "afundo_para_tras_halteres"
    private val romanian = "terra_romeno_halteres" or "elevacao_quadril_halter"
    private val hipLift = "elevacao_quadril_halter" or "terra_romeno_halteres"
    private val benchPress = "supino_halteres_reto" or "flexao_maos_no_banco"
    private val shoulderPress = "desenvolvimento_halteres_sentado" or "desenvolvimento_maquina"
    private val shoulderMachine = "desenvolvimento_maquina" or "desenvolvimento_halteres_sentado"
    private val supportedRow = "remada_curvada_halteres" or "remada_maquina"
    private val machineRow = "remada_maquina" or "remada_curvada_halteres"
    private val cableRow = "remada_baixa_polia" or "remada_maquina"
    private val pulldown = "puxada_polia_alta" or "barra_fixa_elastico"
    private val bandPullUp = "barra_fixa_elastico" or "puxada_polia_alta"
    private val curl = "rosca_direta_halteres" or "rosca_martelo"
    private val hammerCurl = "rosca_martelo" or "rosca_direta_halteres"
    private val pushdown = "triceps_polia" or "triceps_frances_halter"
    private val frenchPress = "triceps_frances_halter" or "triceps_polia"
    private val plank = "prancha" or "prancha_joelhos"

    // Sem alternativa: não há na biblioteca outro exercício do mesmo tipo que caiba no treino.
    private val legCurl = only("mesa_flexora")
    private val lateralRaise = only("elevacao_lateral_halteres")
    private val standingCalf = only("panturrilha_em_pe_halter")
    private val deadBug = only("dead_bug")

    private val fullOnce = listOf(goblet, benchPress, supportedRow, romanian, shoulderPress, pulldown, plank)

    private val fullA = listOf(goblet, benchPress, supportedRow, legCurl, lateralRaise, plank)
    private val fullB = listOf(romanian, shoulderPress, pulldown, lunge, curl, deadBug)
    private val fullBWithTriceps = listOf(romanian, shoulderPress, pulldown, lunge, curl, pushdown, deadBug)
    private val fullC = listOf(
        legPress,
        "supino_inclinado_halteres" or "supino_halteres_reto",
        cableRow,
        hipLift,
        pushdown,
        standingCalf,
    )

    private val upperA = listOf(benchPress, supportedRow, shoulderPress, pulldown, curl, pushdown)
    private val lowerA = listOf(goblet, romanian, lunge, legCurl, standingCalf, plank)
    private val upperB = listOf(
        "supino_inclinado_halteres" or "supino_halteres_reto",
        cableRow,
        lateralRaise,
        bandPullUp,
        hammerCurl,
        frenchPress,
    )
    private val lowerB = listOf(legPress, hipLift, stepUp, legCurl, only("panturrilha_leg_press"), deadBug)

    private val pushA = listOf(
        benchPress,
        shoulderPress,
        only("supino_inclinado_halteres"),
        lateralRaise,
        pushdown,
        only("abdominal_reto"),
    )
    private val pullA = listOf(pulldown, supportedRow, only("remada_baixa_polia"), curl, plank)
    private val pushB = listOf(
        "supino_inclinado_halteres" or "supino_halteres_reto",
        shoulderMachine,
        "flexao_maos_no_banco" or "flexao_pes_elevados",
        only("elevacao_lateral_polia"),
        frenchPress,
    )
    private val pullB = listOf(machineRow, bandPullUp, only("remada_unilateral_halter"), hammerCurl, deadBug)

    /**
     * Fichas geradas por versões antigas têm nomes traduzidos ao pé da letra, que ninguém usa na
     * academia: os treinos "Empurrar" e "Puxar" e alguns exercícios. Devolve a ficha com os nomes
     * de agora, ou `null` se não há o que trocar. Só mexe em ficha gerada pelo app; ids, séries e
     * o resto não mudam.
     */
    fun renamed(routine: Routine): Routine? {
        if (routine.example) return null
        fun workout(name: String) = name.replace(Regex("^Empurrar"), "Peito e ombro").replace(Regex("^Puxar"), "Costas e bíceps")
        val legacySplit = routine.name.startsWith(LEGACY_SPLIT)
        val fixed = routine.copy(
            name = if (legacySplit) routine.name.replace(LEGACY_SPLIT, "Peito, costas e pernas") else routine.name,
            workouts = routine.workouts.map { w ->
                w.copy(
                    name = if (legacySplit) workout(w.name) else w.name,
                    exercises = w.exercises.map { e ->
                        e.copy(
                            name = LEGACY_EXERCISES[e.name] ?: e.name,
                            alternative = e.alternative?.let { LEGACY_EXERCISES[it] ?: it },
                        )
                    },
                )
            },
        )
        return fixed.takeIf { it != routine }
    }

    private const val LEGACY_SPLIT = "Empurrar, puxar e pernas"

    /** Nome antigo do exercício -> nome de agora, o mesmo da biblioteca de demonstrações. */
    private val LEGACY_EXERCISES = mapOf(
        "Supino com halteres no banco reto" to "Supino reto com halteres",
        "Flexão de braço com as mãos no banco" to "Flexão com as mãos no banco",
        "Puxada na polia alta" to "Puxada alta",
        "Remada com o peito apoiado no banco inclinado" to "Remada com peito apoiado",
        "Elevação de quadril com halter" to "Elevação pélvica com halter",
        "Flexão de braço com os pés elevados" to "Flexão com os pés elevados",
    )

    /**
     * @param trainingDays dias de treino por semana. Abaixo de 0 vale 0; acima de 6 vale 6, porque
     * a ficha sempre deixa um dia de descanso.
     */
    fun generate(trainingDays: Int): Routine {
        val (name, workouts) = when (trainingDays.coerceIn(0, 6)) {
            0 -> "Sem treino na semana" to emptyList()
            1 -> "Corpo inteiro, 1 dia" to listOf("Corpo inteiro" to fullOnce)
            2 -> "Corpo inteiro, 2 dias" to listOf("Treino A" to fullA, "Treino B" to fullBWithTriceps)
            3 -> "Corpo inteiro, 3 dias" to listOf("Treino A" to fullA, "Treino B" to fullB, "Treino C" to fullC)
            4 -> "Superior e inferior, 4 dias" to listOf(
                "Superior A" to upperA,
                "Inferior A" to lowerA,
                "Superior B" to upperB,
                "Inferior B" to lowerB,
            )
            5 -> "Peito, costas e pernas, 5 dias" to listOf(
                "Peito e ombro" to pushA,
                "Costas e bíceps" to pullA,
                "Pernas" to lowerA,
                "Superior" to upperB,
                "Inferior" to lowerB,
            )
            else -> "Peito, costas e pernas, 6 dias" to listOf(
                "Peito e ombro A" to pushA,
                "Costas e bíceps A" to pullA,
                "Pernas A" to lowerA,
                "Peito e ombro B" to pushB,
                "Costas e bíceps B" to pullB,
                "Pernas B" to lowerB,
            )
        }
        val days = weekdays[workouts.size].orEmpty()
        return Routine(
            name = name,
            workouts = workouts.mapIndexed { index, (workoutName, lines) ->
                WorkoutPlan(
                    id = ('A' + index).toString(),
                    name = workoutName,
                    weekday = days[index],
                    exercises = lines.map(::exercise),
                )
            },
            example = false,
        )
    }

    private fun exercise(line: Line): ExercisePlan {
        val demo = DemoLibrary.all[line.id] ?: error("Exercício \"${line.id}\" não está na biblioteca de demonstrações.")
        val entry = catalog[line.id] ?: error("Exercício \"${line.id}\" não está no catálogo da ficha.")
        val alternative = line.alternativeId?.let {
            DemoLibrary.all[it] ?: error("Alternativa \"$it\" não está na biblioteca de demonstrações.")
        }
        val dose = entry.dose
        return ExercisePlan(
            id = demo.id,
            name = demo.name,
            sets = dose.sets,
            repMin = dose.repMin,
            repMax = dose.repMax,
            timed = demo.isometric,
            perSide = demo.perSide,
            rirMin = dose.rirMin,
            rirMax = dose.rirMax,
            restSeconds = dose.restSeconds,
            alternative = alternative?.name,
            movement = entry.movement,
        )
    }
}
