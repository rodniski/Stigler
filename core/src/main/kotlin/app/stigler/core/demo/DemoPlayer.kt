package app.stigler.core.demo

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * Batida de ritmo do modo "Junto comigo". No protótipo cada uma vira uma vibração:
 * [STRONG_DOWN] 90 ms; [DOUBLE_UP] dois pulsos de 45 ms com 70 ms de pausa; [TICK] 14 ms;
 * [HOLD] 60 ms no começo da isometria e 30 ms a cada 5 s.
 */
enum class DemoBeat { STRONG_DOWN, DOUBLE_UP, TICK, HOLD }

/**
 * Estado da animação, puro: porte do `Tocador` do protótipo (relógio, repetição, mola do cabelo,
 * piscar, tremor na isometria e pulso da luz).
 *
 * Com [reduced] (animações do sistema desligadas) começa parado, o cabelo não balança, não há
 * tremor e a luz fica fixa. [random] sorteia de 0 a 1 o intervalo entre piscadas.
 */
class DemoPlayer(
    exercise: DemoExercise,
    private val reduced: Boolean = false,
    private val random: () -> Float = { Math.random().toFloat() },
) {
    /** Trocar o exercício volta tudo ao começo. */
    var exercise: DemoExercise = exercise
        set(value) {
            if (field !== value) {
                field = value
                reset()
            }
        }

    /** Tempo dentro do ciclo, de 0 até [DemoExercise.totalSeconds]. */
    var seconds: Float = 0f
        set(value) {
            val total = exercise.totalSeconds
            field = ((value % total) + total) % total
        }

    var playing: Boolean = !reduced

    /** Repetição atual, de 1 a 12, e de volta a 1. */
    var rep: Int = 1
        private set

    /** A cara do Stig no último [step]. */
    var look: DemoLook = DemoLook()
        private set

    /** O último quadro calculado por [step]. */
    var frame: DemoFrame = DemoTimeline.at(exercise, 0f)
        private set

    /** Parte do ciclo já percorrida, de 0 a 1. */
    val fraction: Float get() = seconds / exercise.totalSeconds

    /**
     * O cabelo já assentou. Com o movimento parado, dá para deixar de redesenhar a partir daqui.
     */
    val atRest: Boolean
        get() = reduced || (abs(hairX) < .05f && abs(hairY) < .05f && abs(hairSpeedX) < .5f && abs(hairSpeedY) < .5f)

    private var clock = 0f
    private var hairX = 0f
    private var hairSpeedX = 0f
    private var hairY = 0f
    private var hairSpeedY = 0f
    private var lastHead: Vec? = null
    private var blink = 0f
    private var nextBlink = 2f
    private var beatPhase = -1
    private var beatSecond = -1
    private val beats = ArrayList<DemoBeat>(4)

    /** Volta ao começo do ciclo, com o cabelo assentado. Não mexe em [playing]. */
    fun reset() {
        seconds = 0f
        rep = 1
        lastHead = null
        hairX = 0f
        hairSpeedX = 0f
        hairY = 0f
        hairSpeedY = 0f
        beatPhase = -1
        beatSecond = -1
        beats.clear()
        frame = DemoTimeline.at(exercise, 0f)
    }

    /**
     * Avança [dt] segundos (se estiver tocando) e atualiza as molas. Use passos curtos, de até
     * 0,05 s, como o protótipo. Com `dt = 0` só recalcula o quadro do instante atual.
     */
    fun step(dt: Float): DemoFrame {
        val e = exercise
        val total = e.totalSeconds
        val moving = dt > 0f
        if (moving) {
            clock += dt
            if (playing) {
                val next = seconds + dt
                if (next >= total) rep = rep % 12 + 1
                seconds = next
            }
        }
        var f = DemoTimeline.at(e, seconds)
        if (e.isometric && playing && !reduced) {
            val tremor = sin(clock * 21) * .5f * min(1f, seconds / 12)
            f = f.copy(pose = f.pose.copy(hip = Vec(f.pose.hip.x, f.pose.hip.y + tremor)))
        }

        // Cabelo: duas molas puxadas pela velocidade da cabeça.
        val head = DemoRenderer.headCenter(e, f.pose)
        val last = lastHead
        if (last != null && !reduced && moving) {
            val vx = ((head.x - last.x) / dt).coerceIn(-900f, 900f)
            val vy = ((head.y - last.y) / dt).coerceIn(-900f, 900f)
            hairSpeedX += (-150 * hairX - 9 * hairSpeedX - vx * 5.5f) * dt
            hairX = (hairX + hairSpeedX * dt).coerceIn(-32f, 32f)
            hairSpeedY += (-170 * hairY - 10 * hairSpeedY + vy * 4) * dt
            hairY = (hairY + hairSpeedY * dt).coerceIn(-22f, 30f)
        }
        lastHead = head

        if (moving) {
            nextBlink -= dt
            if (nextBlink < 0) {
                blink = .13f
                nextBlink = 2.2f + random() * 3
            }
            blink -= dt
        }

        look = DemoLook(
            effort = playing && (f.effort || (e.isometric && seconds > total * .6f)),
            blink = blink > 0,
            hairLag = hairX,
            hairStretch = hairY,
            glow = when {
                reduced -> 1f
                f.effort -> .8f + .2f * sin(clock * 9)
                else -> .55f + .25f * sin(clock * 2.2f)
            },
            time = clock,
        )
        if (moving) beat(e, f)
        frame = f
        return f
    }

    /** Mostra o ponto [fraction] (0 a 1) do ciclo e pausa. */
    fun scrubTo(fraction: Float) {
        playing = false
        seconds = fraction.coerceIn(0f, 1f) * exercise.totalSeconds * .999f
    }

    /**
     * Eventos de ritmo para o modo "Junto comigo", calculados no [step] enquanto está tocando:
     * [DemoBeat.STRONG_DOWN] (início de fase que não é esforço nem segura/respira),
     * [DemoBeat.DOUBLE_UP] (início de fase de esforço), [DemoBeat.TICK] (cada segundo cheio dentro
     * de fase que não é esforço/segura/respira), [DemoBeat.HOLD] (isometria: início e a cada 5 s).
     * Devolve o que se acumulou desde a última chamada e esvazia a fila.
     */
    fun drainBeats(): List<DemoBeat> {
        if (beats.isEmpty()) return emptyList()
        val out = beats.toList()
        beats.clear()
        return out
    }

    /**
     * Esquece em que fase estava: o próximo [step] tocando conta como início de fase. É o que o
     * protótipo faz ao ligar o "Junto comigo" no meio do movimento.
     */
    fun resetBeats() {
        beatPhase = -1
        beats.clear()
    }

    /** Mesma lógica do laço `quadro` do protótipo. */
    private fun beat(e: DemoExercise, f: DemoFrame) {
        if (!playing) {
            beatPhase = -1
            return
        }
        val second = floor(f.secondsInPhase).toInt()
        val quiet = f.label == "segura" || f.label == "respira"
        val event: DemoBeat? = if (f.phaseIndex != beatPhase) {
            beatPhase = f.phaseIndex
            beatSecond = 0
            when {
                f.effort -> DemoBeat.DOUBLE_UP
                !quiet -> DemoBeat.STRONG_DOWN
                e.isometric -> DemoBeat.HOLD
                else -> null
            }
        } else if (second != beatSecond) {
            beatSecond = second
            when {
                !f.effort && !quiet -> DemoBeat.TICK
                e.isometric && second % 5 == 0 -> DemoBeat.HOLD
                else -> null
            }
        } else {
            null
        }
        if (event != null) {
            // Ninguém esvaziando a fila não pode fazer ela crescer sem fim.
            if (beats.size >= 16) beats.removeAt(0)
            beats += event
        }
    }
}
