package app.stigler.core.demo

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/**
 * Um instante do ciclo. [secondsInPhase] é o tempo já passado dentro da fase [phaseIndex];
 * [count] é a contagem em voz alta dessa fase (1, 2, 3...); [pose] já está interpolada.
 */
data class DemoFrame(
    val phaseIndex: Int,
    val label: String,
    val effort: Boolean,
    val secondsInPhase: Float,
    val count: Int,
    val pose: DemoPose,
)

/** Linha do tempo: de segundos dentro do ciclo para fase e pose. */
object DemoTimeline {

    private val countedLabels = setOf("desce", "volta", "estende")

    /** O ciclo se repete: [seconds] pode ser negativo ou passar do total. */
    fun at(ex: DemoExercise, seconds: Float): DemoFrame {
        val total = ex.totalSeconds
        var t = ((seconds % total) + total) % total
        var i = 0
        while (i < ex.phases.size - 1 && t >= ex.phases[i].seconds) {
            t -= ex.phases[i].seconds
            i++
        }
        val phase = ex.phases[i]
        val k = (t / phase.seconds).coerceIn(0f, 1f)
        val eased = if (phase.effort) easeOut(k) else smooth(k)
        return DemoFrame(
            phaseIndex = i,
            label = phase.label,
            effort = phase.effort,
            secondsInPhase = t,
            count = min(ceil(phase.seconds).toInt(), floor(t).toInt() + 1),
            pose = ex.poses[phase.from].mixWith(ex.poses[phase.to], eased),
        )
    }

    /** Pose parada número [index] (0 é a inicial). Índice fora da lista vale a mais próxima. */
    fun pose(ex: DemoExercise, index: Int): DemoPose = ex.poses[index.coerceIn(0, ex.poses.size - 1)]

    /** Rótulo para a tela, igual ao do protótipo: "desce 2", "sobe!", "segura 12 s"... */
    fun caption(ex: DemoExercise, frame: DemoFrame): String = when {
        ex.isometric -> "segura ${min(30, floor(frame.secondsInPhase).toInt() + 1)} s"
        frame.label in countedLabels -> "${frame.label} ${frame.count}"
        frame.effort -> "${frame.label}!"
        else -> frame.label
    }
}
