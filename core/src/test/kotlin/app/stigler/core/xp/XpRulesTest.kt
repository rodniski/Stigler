package app.stigler.core.xp

import java.time.LocalDate
import kotlin.test.assertEquals
import org.junit.Test

class XpRulesTest {

    // 2000-01-05 é uma quarta-feira; a segunda da semana é 2000-01-03.
    private val wednesday = LocalDate.of(2000, 1, 5)
    private val monday = LocalDate.of(2000, 1, 3)

    private fun facts(date: LocalDate = wednesday, all: Boolean = true) = DayFacts(date, all, all, all, all)

    @Test
    fun concedeUmaVezSo() {
        val first = XpRules.due(facts(), emptySet())
        assertEquals(XpReason.entries.toList(), first.map { it.reason })
        assertEquals(200, first.sumOf { it.reason.points })
        assertEquals(emptyList(), XpRules.due(facts(), first.toSet()))
    }

    @Test
    fun semanaFechadaUsaASegundaENaoRepeteEmOutroDia() {
        val first = XpRules.due(facts(), emptySet())
        assertEquals(monday, first.single { it.reason == XpReason.WEEK_CLOSED }.date)
        val friday = XpRules.due(facts(wednesday.plusDays(2)), first.toSet())
        assertEquals(3, friday.size)
    }

    // REGRA DO PROJETO: XP só por treino, proteína, registro e semana. Nunca por perder peso ou
    // comer menos. DayFacts não tem esses campos; se alguém acrescentar, este teste deve ser a
    // primeira coisa a ser discutida.
    @Test
    fun naoExisteXpPorPerderPesoOuComerMenos() {
        val fields = DayFacts::class.java.declaredFields.map { it.name }.filterNot { it.startsWith("$") }.toSet()
        assertEquals(setOf("date", "workoutDone", "proteinHit", "allMealsLogged", "weekClosed"), fields)
        assertEquals(
            listOf("WORKOUT_DONE", "PROTEIN_HIT", "DAY_LOGGED", "WEEK_CLOSED"),
            XpReason.entries.map { it.name },
        )
        // Dia de descanso, sem nada a registrar: neutro, sem XP e sem perda.
        assertEquals(emptyList(), XpRules.due(facts(all = false), emptySet()))
    }

    @Test
    fun nivel() {
        assertEquals(LevelState(1, 0, 500, 0), XpRules.level(0))
        assertEquals(LevelState(1, 499, 500, 499), XpRules.level(499))
        assertEquals(LevelState(2, 0, 500, 500), XpRules.level(500))
        assertEquals(LevelState(3, 20, 500, 1020), XpRules.level(1020))
    }

    @Test
    fun sequenciaDeSemanas() {
        val weeks = setOf(monday.minusWeeks(2), monday.minusWeeks(1))
        assertEquals(2, XpRules.weeklyStreak(weeks, wednesday))
        assertEquals(3, XpRules.weeklyStreak(weeks + monday, wednesday))
        assertEquals(0, XpRules.weeklyStreak(weeks, wednesday.plusWeeks(1)))
        assertEquals(0, XpRules.weeklyStreak(emptySet(), wednesday))
    }

    @Test
    fun segundaFeira() {
        assertEquals(monday, XpRules.mondayOf(monday))
        assertEquals(monday, XpRules.mondayOf(monday.plusDays(6)))
    }
}
