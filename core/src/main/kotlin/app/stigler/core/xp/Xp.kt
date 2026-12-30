package app.stigler.core.xp

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Os ÚNICOS motivos de XP. Nada aqui premia perder peso ou comer menos. */
enum class XpReason(val points: Int, val label: String) {
    WORKOUT_DONE(50, "Treino feito"),
    PROTEIN_HIT(30, "Proteína batida"),
    DAY_LOGGED(20, "Dia registrado"),
    WEEK_CLOSED(100, "Semana fechada"),
}

/** XP concedido. Para [XpReason.WEEK_CLOSED], [date] é a segunda-feira da semana. */
data class XpEvent(val date: LocalDate, val reason: XpReason)

data class LevelState(val level: Int, val xpInLevel: Int, val xpForLevel: Int, val totalXp: Int)

/**
 * O que aconteceu em um dia. De propósito NÃO tem peso corporal nem calorias a menos: não existe
 * caminho de XP por isso. Dia de descanso é neutro (só não ganha o XP de treino).
 */
data class DayFacts(
    val date: LocalDate,
    val workoutDone: Boolean,
    val proteinHit: Boolean,
    val allMealsLogged: Boolean,
    val weekClosed: Boolean,
)

object XpRules {
    const val XP_PER_LEVEL = 500

    /** Nível 1 começa em 0 XP. */
    fun level(totalXp: Int): LevelState {
        val total = totalXp.coerceAtLeast(0)
        return LevelState(total / XP_PER_LEVEL + 1, total % XP_PER_LEVEL, XP_PER_LEVEL, total)
    }

    /** Eventos NOVOS devidos. Idempotente: no máximo um por data e motivo. */
    fun due(day: DayFacts, alreadyGranted: Set<XpEvent>): List<XpEvent> = buildList {
        if (day.workoutDone) add(XpEvent(day.date, XpReason.WORKOUT_DONE))
        if (day.proteinHit) add(XpEvent(day.date, XpReason.PROTEIN_HIT))
        if (day.allMealsLogged) add(XpEvent(day.date, XpReason.DAY_LOGGED))
        if (day.weekClosed) add(XpEvent(mondayOf(day.date), XpReason.WEEK_CLOSED))
    }.filterNot { it in alreadyGranted }

    /**
     * Semanas seguidas fechadas terminando na semana atual ou na anterior: a semana em curso,
     * ainda aberta, não quebra a sequência. [closedWeeks] são segundas-feiras.
     */
    fun weeklyStreak(closedWeeks: Set<LocalDate>, today: LocalDate): Int {
        var week = mondayOf(today)
        if (week !in closedWeeks) week = week.minusWeeks(1)
        var count = 0
        while (week in closedWeeks) {
            count++
            week = week.minusWeeks(1)
        }
        return count
    }

    fun mondayOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}
