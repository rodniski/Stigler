package app.stigler.core.workout

import java.time.LocalDate

/** Qual treino vale para um dia. [doneThisWeek]: ids dos treinos já concluídos na semana. */
object TodayWorkout {

    /** O treino concluído no dia ou o marcado para o dia da semana; `null` = nada marcado. */
    fun scheduled(routine: Routine, date: LocalDate, doneToday: Set<String>, doneThisWeek: Set<String>): WorkoutPlan? =
        routine.workouts.firstOrNull { it.id in doneToday }
            ?: routine.workouts.firstOrNull { it.weekday == date.dayOfWeek.value && it.id !in doneThisWeek }

    /** O que o app oferece para treinar: o do dia ou, sem ele, o primeiro que falta na semana. */
    fun suggested(routine: Routine, date: LocalDate, doneToday: Set<String>, doneThisWeek: Set<String>): WorkoutPlan? =
        scheduled(routine, date, doneToday, doneThisWeek)
            ?: routine.workouts.firstOrNull { it.id !in doneThisWeek }
}
