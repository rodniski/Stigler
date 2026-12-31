package app.stigler.core.workout

import app.stigler.core.demo.DemoLibrary
import app.stigler.core.io.ImportResult
import app.stigler.core.io.RoutineJson
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class RoutineGeneratorTest {

    private val allDays = 0..7

    @Test
    fun zeroDiasDaFichaVazia() {
        val routine = RoutineGenerator.generate(0)
        assertTrue(routine.workouts.isEmpty())
        assertFalse(routine.example)
        assertEquals(routine, RoutineGenerator.generate(-3))
    }

    @Test
    fun umTreinoPorDiaAteSeis() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 6), allDays.map { RoutineGenerator.generate(it).workouts.size })
        // Sete dias (ou mais) deixam o domingo de descanso.
        assertEquals(RoutineGenerator.generate(6), RoutineGenerator.generate(7))
        assertEquals(RoutineGenerator.generate(6), RoutineGenerator.generate(20))
    }

    @Test
    fun diasDaSemanaEspalhados() {
        val expected = mapOf(
            1 to listOf(1),
            2 to listOf(1, 4),
            3 to listOf(1, 3, 5),
            4 to listOf(1, 2, 4, 5),
            5 to listOf(1, 2, 3, 5, 6),
            6 to listOf(1, 2, 3, 4, 5, 6),
        )
        for ((days, weekdays) in expected) {
            assertEquals(weekdays, RoutineGenerator.generate(days).workouts.map { it.weekday }, "$days dias")
        }
    }

    @Test
    fun fichaAntigaGanhaOsNomesDeAgora() {
        val now = RoutineGenerator.generate(6)
        val old = now.copy(
            name = "Empurrar, puxar e pernas, 6 dias",
            workouts = now.workouts.map {
                it.copy(name = it.name.replace("Peito e ombro", "Empurrar").replace("Costas e bíceps", "Puxar"))
            },
        )
        assertEquals(now, RoutineGenerator.renamed(old))
        assertEquals(null, RoutineGenerator.renamed(now))
        // Ficha que a pessoa importou com esses nomes fica como está.
        assertEquals(null, RoutineGenerator.renamed(old.copy(name = "Minha ficha")))
    }

    @Test
    fun exercicioComNomeAntigoGanhaONomeDaBiblioteca() {
        val now = RoutineGenerator.generate(4)
        val old = now.copy(
            workouts = now.workouts.map { w ->
                w.copy(
                    exercises = w.exercises.map {
                        it.copy(
                            name = it.name.replace("Supino reto com halteres", "Supino com halteres no banco reto")
                                .replace("Puxada alta", "Puxada na polia alta"),
                            alternative = it.alternative?.replace("Supino reto com halteres", "Supino com halteres no banco reto"),
                        )
                    },
                )
            },
        )
        assertTrue(old != now, "a ficha de 4 dias deveria ter supino reto ou puxada alta")
        assertEquals(now, RoutineGenerator.renamed(old))
        // Os nomes de agora são os da biblioteca de demonstrações.
        val library = DemoLibrary.all.values.map { it.name }.toSet()
        assertTrue(now.workouts.flatMap { it.exercises }.all { it.name in library })
    }

    @Test
    fun divisaoPorNumeroDeDias() {
        fun names(days: Int) = RoutineGenerator.generate(days).workouts.map { it.name }
        assertEquals(listOf("Corpo inteiro"), names(1))
        assertEquals(listOf("Treino A", "Treino B"), names(2))
        assertEquals(listOf("Treino A", "Treino B", "Treino C"), names(3))
        assertEquals(listOf("Superior A", "Inferior A", "Superior B", "Inferior B"), names(4))
        assertEquals(listOf("Peito e ombro", "Costas e bíceps", "Pernas", "Superior", "Inferior"), names(5))
        assertEquals(
            listOf("Peito e ombro A", "Costas e bíceps A", "Pernas A", "Peito e ombro B", "Costas e bíceps B", "Pernas B"),
            names(6),
        )
        for (days in allDays) {
            val routine = RoutineGenerator.generate(days)
            assertFalse(routine.example)
            assertTrue(routine.name.isNotBlank())
            val ids = routine.workouts.map { it.id }
            assertEquals(ids.distinct(), ids)
        }
    }

    @Test
    fun todoExercicioEAlternativaTemDemonstracao() {
        for (days in allDays) for (workout in RoutineGenerator.generate(days).workouts) for (exercise in workout.exercises) {
            val where = "$days dias, ${workout.name}, ${exercise.id}"
            val demo = assertNotNull(DemoLibrary.all[exercise.id], where)
            assertEquals(demo.name, exercise.name, where)
            assertEquals(demo, DemoLibrary.find(exercise.id, exercise.name), where)
            assertEquals(demo.isometric, exercise.timed, where)
            assertEquals(demo.perSide, exercise.perSide, where)

            val alternative = exercise.alternative ?: continue
            val alternativeDemo = assertNotNull(DemoLibrary.find(alternative), "$where: $alternative")
            assertEquals(alternative, alternativeDemo.name, where)
            // É assim que a tela do treino procura a demonstração da alternativa.
            assertEquals(alternativeDemo, DemoLibrary.findAll(alternative).firstOrNull(), where)
            // A troca muda nome e demonstração, não a contagem: o tipo tem de ser o mesmo.
            assertEquals(exercise.timed, alternativeDemo.isometric, where)
            assertEquals(exercise.perSide, alternativeDemo.perSide, where)
            assertEquals(demo.group, alternativeDemo.group, where)
        }
    }

    @Test
    fun semExercicioRepetidoNoMesmoTreino() {
        for (days in allDays) for (workout in RoutineGenerator.generate(days).workouts) {
            val ids = workout.exercises.map { it.id }
            assertEquals(ids.distinct(), ids, "$days dias, ${workout.name}")
            // Nem contando as alternativas: trocar duas linhas não pode dar o mesmo exercício.
            val alternatives = workout.exercises.mapNotNull { it.alternative }.map { DemoLibrary.find(it)!!.id }
            val everything = ids + alternatives
            assertEquals(everything.distinct(), everything, "$days dias, ${workout.name}")
        }
    }

    @Test
    fun gruposPrincipaisAparecemNaSemana() {
        for (days in 1..7) {
            val routine = RoutineGenerator.generate(days)
            val groups = routine.workouts.flatMap { it.exercises }.map { DemoLibrary.all.getValue(it.id).group }.toSet()
            assertTrue(groups.containsAll(setOf("perna", "empurra", "puxa")), "$days dias: $groups")

            val movements = routine.workouts.flatMap { it.exercises }.map { it.movement }.toSet()
            val expected = setOf(
                Movement.SQUAT, Movement.HINGE, Movement.PUSH_HORIZONTAL, Movement.PUSH_VERTICAL,
                Movement.PULL_HORIZONTAL, Movement.PULL_VERTICAL,
            )
            assertTrue(movements.containsAll(expected), "$days dias: $movements")
        }
        // Corpo inteiro: os três grupos em cada treino.
        for (days in 1..3) for (workout in RoutineGenerator.generate(days).workouts) {
            val groups = workout.exercises.map { DemoLibrary.all.getValue(it.id).group }.toSet()
            assertTrue(groups.containsAll(setOf("perna", "empurra", "puxa")), "$days dias, ${workout.name}: $groups")
        }
    }

    @Test
    fun doseConservadora() {
        for (days in allDays) for (workout in RoutineGenerator.generate(days).workouts) {
            assertTrue(workout.exercises.size in 5..7, "$days dias, ${workout.name}: ${workout.exercises.size}")
            for (exercise in workout.exercises) {
                val where = "$days dias, ${workout.name}, ${exercise.id}"
                assertTrue(exercise.sets in 2..3, where)
                assertTrue(exercise.repMin < exercise.repMax, where)
                assertTrue(exercise.restSeconds in 60..120, where)
                val rirMin = exercise.rirMin
                val rirMax = exercise.rirMax
                if (exercise.timed) {
                    assertTrue(exercise.repMin >= 15 && exercise.repMax <= 60, where)
                    assertNull(rirMin, where)
                    assertNull(rirMax, where)
                } else {
                    assertTrue(exercise.repMin >= 8 && exercise.repMax <= 15, where)
                    // Nada até a falha: sempre sobra pelo menos uma repetição.
                    assertEquals(rirMin == null, rirMax == null, where)
                    if (rirMin != null && rirMax != null) assertTrue(rirMin >= 1 && rirMax in rirMin..3, where)
                }
            }
        }
    }

    @Test
    fun movimentoDitoPeloGerador() {
        val byId = allDays.flatMap { RoutineGenerator.generate(it).workouts }.flatMap { it.exercises }.associateBy { it.id }
        // Pelo nome, estes dois sairiam errados.
        assertEquals(Movement.OTHER, byId.getValue("panturrilha_leg_press").movement)
        assertEquals(Movement.SQUAT, byId.getValue("step_up").movement)
        assertEquals(Movement.HINGE, byId.getValue("elevacao_quadril_halter").movement)
        assertEquals(Movement.CORE_HOLD, byId.getValue("prancha").movement)
    }

    @Test
    fun fichaPassaPeloFormatoDoApp() {
        for (days in 1..7) {
            val routine = RoutineGenerator.generate(days)
            val result = assertIs<ImportResult.Ok<Routine>>(RoutineJson.decode(RoutineJson.encode(routine)))
            assertTrue(result.warnings.isEmpty(), result.warnings.toString())
            assertEquals(routine, result.value)
        }
    }
}
