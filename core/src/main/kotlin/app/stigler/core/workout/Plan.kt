package app.stigler.core.workout

/**
 * Um exercício da ficha.
 *
 * @property timed `true` = [repMin]/[repMax] são segundos (ex.: prancha).
 * @property rirMin repetições em reserva (quantas ainda daria para fazer).
 */
data class ExercisePlan(
    val id: String,
    val name: String,
    val sets: Int,
    val repMin: Int,
    val repMax: Int,
    val timed: Boolean = false,
    val perSide: Boolean = false,
    val rirMin: Int? = null,
    val rirMax: Int? = null,
    val restSeconds: Int? = null,
    val alternative: String? = null,
    val movement: Movement = Movement.OTHER,
)

/** Um treino. [weekday]: 1 = segunda ... 7 = domingo; `null` = sem dia fixo. */
data class WorkoutPlan(
    val id: String,
    val name: String,
    val weekday: Int?,
    val exercises: List<ExercisePlan>,
)

/** A ficha inteira. [example] = dado fictício de exemplo. */
data class Routine(
    val name: String,
    val workouts: List<WorkoutPlan>,
    val loadStepKg: Double = 2.0,
    val example: Boolean = false,
)

/** Uma série feita. [loadKg] `null` = peso do corpo. Em exercício por tempo, [reps] são segundos. */
data class SetLog(val loadKg: Double?, val reps: Int, val rir: Int?)
