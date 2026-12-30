package app.stigler.core.workout

import app.stigler.core.workout.ProgressionReason.ALL_SETS_AT_TOP_RAISE_LOAD
import app.stigler.core.workout.ProgressionReason.FIRST_TIME
import app.stigler.core.workout.ProgressionReason.KEEP_LOAD_ADD_REPS
import app.stigler.core.workout.ProgressionReason.MISSED_BOTTOM_KEEP_OR_LOWER
import kotlin.test.assertEquals
import org.junit.Test

class WorkoutTest {

    private val plan = ExercisePlan("s", "Supino", sets = 3, repMin = 8, repMax = 12)

    private fun sets(load: Double?, vararg reps: Int) = reps.map { SetLog(load, it, 2) }

    private fun next(session: List<SetLog>?, step: Double = 2.0) = DoubleProgression.next(plan, session, step)

    @Test
    fun primeiraVez() {
        assertEquals(Suggestion(null, 8, FIRST_TIME), next(null))
        assertEquals(Suggestion(null, 8, FIRST_TIME), next(emptyList()))
    }

    @Test
    fun mantemACargaESomaRepeticao() {
        assertEquals(Suggestion(20.0, 10, KEEP_LOAD_ADD_REPS), next(sets(20.0, 12, 10, 9)))
    }

    @Test
    fun todasNoTopoSobeACarga() {
        assertEquals(Suggestion(21.0, 8, ALL_SETS_AT_TOP_RAISE_LOAD), next(sets(20.0, 12, 12, 13), step = 1.0))
    }

    @Test
    fun seriesFaltandoOuCargaMisturadaNaoSobem() {
        assertEquals(Suggestion(20.0, 12, KEEP_LOAD_ADD_REPS), next(sets(20.0, 12, 12)))
        assertEquals(Suggestion(20.0, 12, KEEP_LOAD_ADD_REPS), next(sets(18.0, 12) + sets(20.0, 12, 12)))
    }

    @Test
    fun abaixoDoMinimoMantemACarga() {
        assertEquals(Suggestion(20.0, 8, MISSED_BOTTOM_KEEP_OR_LOWER), next(sets(20.0, 12, 8, 7)))
    }

    @Test
    fun pesoDoCorpoContinuaSemCarga() {
        assertEquals(Suggestion(null, 10, KEEP_LOAD_ADD_REPS), next(sets(null, 9, 9, 10)))
        assertEquals(Suggestion(null, 12, KEEP_LOAD_ADD_REPS), next(sets(null, 12, 12, 12)))
    }

    @Test
    fun movimentoPeloNome() {
        val expected = mapOf(
            "Agachamento goblet" to Movement.SQUAT,
            "Levantamento terra" to Movement.HINGE,
            "Stiff com halteres" to Movement.HINGE,
            "Supino inclinado" to Movement.PUSH_HORIZONTAL,
            "Flexão de braço" to Movement.PUSH_HORIZONTAL,
            "Desenvolvimento militar" to Movement.PUSH_VERTICAL,
            "Remada curvada" to Movement.PULL_HORIZONTAL,
            "Puxada na frente" to Movement.PULL_VERTICAL,
            "Barra fixa" to Movement.PULL_VERTICAL,
            "Elevação lateral" to Movement.LATERAL_RAISE,
            "Rosca martelo" to Movement.CURL,
            "Tríceps francês" to Movement.TRICEPS,
            "PRANCHA lateral" to Movement.CORE_HOLD,
            "Farmer walk" to Movement.CARRY,
            "Flexão plantar" to Movement.OTHER,
            "Alongamento" to Movement.OTHER,
        )
        expected.forEach { (name, movement) -> assertEquals(movement, MovementGuess.fromName(name), name) }
    }
}
