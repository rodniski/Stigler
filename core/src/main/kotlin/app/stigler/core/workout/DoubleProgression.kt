package app.stigler.core.workout

/** Por que a sugestão é essa. */
enum class ProgressionReason {
    FIRST_TIME,
    KEEP_LOAD_ADD_REPS,
    ALL_SETS_AT_TOP_RAISE_LOAD,
    MISSED_BOTTOM_KEEP_OR_LOWER,
}

/** Carga e repetições sugeridas para o próximo treino. */
data class Suggestion(val loadKg: Double?, val targetReps: Int, val reason: ProgressionReason)

/**
 * Dupla progressão: mesma carga até TODAS as séries chegarem a [ExercisePlan.repMax]; aí a carga
 * sobe e o alvo volta a [ExercisePlan.repMin].
 */
object DoubleProgression {

    /**
     * A carga de referência é a maior usada na última sessão. A carga só sobe se todas as séries
     * previstas foram feitas com ela e chegaram ao topo. A carga nunca baixa sozinha. Com peso do
     * corpo não há o que subir: o alvo fica no topo.
     */
    fun next(plan: ExercisePlan, lastSession: List<SetLog>?, loadStepKg: Double = 2.0): Suggestion {
        if (lastSession.isNullOrEmpty()) {
            return Suggestion(null, plan.repMin, ProgressionReason.FIRST_TIME)
        }
        val load = lastSession.mapNotNull { it.loadKg }.maxOrNull()
        val lowest = lastSession.minOf { it.reps }
        if (lowest < plan.repMin) {
            return Suggestion(load, plan.repMin, ProgressionReason.MISSED_BOTTOM_KEEP_OR_LOWER)
        }
        val allAtTop = lastSession.size >= plan.sets &&
            lowest >= plan.repMax &&
            lastSession.all { it.loadKg == load }
        if (allAtTop && load != null) {
            return Suggestion(load + loadStepKg, plan.repMin, ProgressionReason.ALL_SETS_AT_TOP_RAISE_LOAD)
        }
        val target = (lowest + 1).coerceAtMost(plan.repMax).coerceAtLeast(plan.repMin)
        return Suggestion(load, target, ProgressionReason.KEEP_LOAD_ADD_REPS)
    }
}
