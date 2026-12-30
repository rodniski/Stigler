package app.stigler.core.demo

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Medidas do boneco, as mesmas do motor de referência (`L`, `OW`, `CHAO`, `PROF`). */
internal object DemoDims {
    const val THIGH = 58f
    const val SHIN = 56f
    const val UPPER_ARM = 42f
    const val FOREARM = 40f
    const val TRUNK = 76f
    const val NECK = 40f
    const val HEAD_RADIUS = 37f
    const val OUTLINE = 2.3f
    const val FLOOR = 288f

    /** Deslocamento do lado de lá do corpo na vista de lado. */
    val DEPTH = Vec(5f, -3f)

    const val RAD = (kotlin.math.PI / 180.0).toFloat()
    const val TAU = (kotlin.math.PI * 2.0).toFloat()
}

internal fun smooth(x: Float) = x * x * (3 - 2 * x)

internal fun easeOut(x: Float): Float {
    val r = 1 - x
    return 1 - r * r * r
}

/**
 * Ossos do boneco numa pose, com cotovelos e joelhos já resolvidos. Os campos sem número são o
 * lado de cá (de lado) ou o lado direito do desenho (de frente); os com `2`, o outro lado.
 * [up] e [front] são o eixo do tronco e o lado da barriga (só fazem sentido de lado).
 * [headRotation] vem em graus.
 */
class DemoSkeleton internal constructor(
    val hip: Vec,
    val shoulder: Vec,
    val head: Vec,
    val headRotation: Float,
    val armRoot: Vec,
    val armRoot2: Vec,
    val elbow: Vec,
    val elbow2: Vec,
    val hand: Vec,
    val hand2: Vec,
    val legRoot: Vec,
    val legRoot2: Vec,
    val knee: Vec,
    val knee2: Vec,
    val ankle: Vec,
    val ankle2: Vec,
    val up: Vec,
    val front: Vec,
) {
    /** Todos os pontos, para conferências. */
    val joints: List<Vec>
        get() = listOf(
            hip, shoulder, head, armRoot, armRoot2, elbow, elbow2, hand, hand2,
            legRoot, legRoot2, knee, knee2, ankle, ankle2,
        )

    internal fun at(anchor: DemoAnchor): Vec = when (anchor) {
        DemoAnchor.HAND -> hand
        DemoAnchor.HAND2 -> hand2
        DemoAnchor.ANKLE -> ankle
        DemoAnchor.ANKLE2 -> ankle2
    }

    companion object {
        /** Calcula os ossos de [pose] conforme a vista do exercício. */
        fun of(ex: DemoExercise, pose: DemoPose): DemoSkeleton =
            if (ex.view == DemoView.FRONT) front(ex, pose) else side(ex, pose)

        /**
         * Cinemática inversa de dois ossos, de [a] até [b]. O alvo fora de alcance é trazido para
         * a distância possível. [bend] (1 ou -1) escolhe o lado da dobra. Devolve a articulação e
         * a ponta alcançada.
         */
        internal fun ik(a: Vec, b: Vec, l1: Float, l2: Float, bend: Int): Pair<Vec, Vec> {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val d0 = hypot(dx, dy).let { if (it == 0f) .001f else it }
            val d = d0.coerceIn(abs(l1 - l2) + .5f, l1 + l2 - .5f)
            val t = atan2(dy, dx)
            val q = acos(((l1 * l1 + d * d - l2 * l2) / (2 * l1 * d)).coerceIn(-1f, 1f))
            val angle = t - bend * q
            return Vec(a.x + l1 * cos(angle), a.y + l1 * sin(angle)) to Vec(a.x + dx / d0 * d, a.y + dy / d0 * d)
        }

        private fun side(ex: DemoExercise, pose: DemoPose): DemoSkeleton {
            val q = pose.hip
            val u = (pose.shoulder - q).unit()
            val o = q + u * DemoDims.TRUNK
            val f = Vec(-u.y, u.x)
            val q2 = q + DemoDims.DEPTH
            val o2 = o + DemoDims.DEPTH
            val handTarget2 = if (ex.mirroredHands) pose.hand + DemoDims.DEPTH else pose.hand2
            val ankleTarget2 = if (ex.mirroredFeet) pose.ankle + DemoDims.DEPTH else pose.ankle2
            val (knee, ankle) = ik(q, pose.ankle, DemoDims.THIGH, DemoDims.SHIN, ex.knee)
            val (knee2, ankle2) = ik(q2, ankleTarget2, DemoDims.THIGH, DemoDims.SHIN, ex.knee2)
            val (elbow, hand) = ik(o, pose.hand, DemoDims.UPPER_ARM, DemoDims.FOREARM, ex.elbow)
            val (elbow2, hand2) = ik(o2, handTarget2, DemoDims.UPPER_ARM, DemoDims.FOREARM, ex.elbow2)
            // A cabeça acompanha o tronco, mas gira menos quando ele está pouco inclinado.
            var rot = atan2(u.y, u.x) / DemoDims.RAD + 90
            if (rot > 180) rot -= 360
            if (rot < -180) rot += 360
            val follow = .72f + .28f * smooth(((abs(rot) - 45) / 40).coerceIn(0f, 1f))
            rot = pose.headTilt ?: (rot * follow)
            val head = (o + u * DemoDims.NECK + pose.headOffset)
                .let { Vec(it.x, min(it.y, DemoDims.FLOOR - DemoDims.HEAD_RADIUS + 2)) }
            return DemoSkeleton(
                hip = q, shoulder = o, head = head, headRotation = rot,
                armRoot = o, armRoot2 = o2, elbow = elbow, elbow2 = elbow2, hand = hand, hand2 = hand2,
                legRoot = q, legRoot2 = q2, knee = knee, knee2 = knee2, ankle = ankle, ankle2 = ankle2,
                up = u, front = f,
            )
        }

        private fun front(ex: DemoExercise, pose: DemoPose): DemoSkeleton {
            val q = pose.hip
            val o = Vec(pose.shoulder.x, q.y - DemoDims.TRUNK)
            val cx = q.x
            fun mirror(p: Vec) = Vec(2 * cx - p.x, p.y)
            val sr = Vec(o.x + 31, o.y + 9)
            val sl = Vec(o.x - 31, o.y + 9)
            val hr = Vec(cx + 16, q.y + 2)
            val hl = Vec(cx - 16, q.y + 2)
            val handTarget2 = if (ex.mirroredHands) mirror(pose.hand) else pose.hand2
            val ankleTarget2 = if (ex.mirroredFeet) mirror(pose.ankle) else pose.ankle2
            val (er, mr) = ik(sr, pose.hand, DemoDims.UPPER_ARM, DemoDims.FOREARM, ex.elbow)
            val (el, ml) = ik(sl, handTarget2, DemoDims.UPPER_ARM, DemoDims.FOREARM, -ex.elbow2)
            val (kr, pr) = ik(hr, pose.ankle, DemoDims.THIGH, DemoDims.SHIN, ex.knee)
            val (kl, pl) = ik(hl, ankleTarget2, DemoDims.THIGH, DemoDims.SHIN, -ex.knee)
            val head = Vec(o.x, o.y - DemoDims.NECK) + pose.headOffset
            return DemoSkeleton(
                hip = q, shoulder = o, head = head, headRotation = 0f,
                armRoot = sr, armRoot2 = sl, elbow = er, elbow2 = el, hand = mr, hand2 = ml,
                legRoot = hr, legRoot2 = hl, knee = kr, knee2 = kl, ankle = pr, ankle2 = pl,
                up = Vec(0f, -1f), front = Vec(1f, 0f),
            )
        }

        /** Mesma conta de `limites` do motor de referência. */
        internal fun bounds(ex: DemoExercise): DemoBounds {
            var x0 = 1e9f
            var x1 = -1e9f
            var y0 = 1e9f
            fun pt(x: Float, y: Float, r: Float = 0f) {
                x0 = min(x0, x - r)
                x1 = max(x1, x + r)
                y0 = min(y0, y - r)
            }
            fun pt(p: Vec, r: Float = 0f) = pt(p.x, p.y, r)

            val handRadius = if (ex.dumbbells.isNotEmpty()) 30f else 14f
            val footRadius = if (ex.props.any { it.kind == DemoPropKind.PLATFORM }) 46f else 32f
            for (pose in ex.poses) {
                val j = of(ex, pose)
                pt(j.hand, handRadius)
                pt(j.hand2, handRadius)
                pt(j.ankle, footRadius)
                pt(j.ankle2, footRadius)
                pt(j.head, DemoDims.HEAD_RADIUS + 22)
                pt(j.hip, 32f)
                pt(j.shoulder, 32f)
                pt(j.elbow, 15f)
                pt(j.elbow2, 15f)
                pt(j.knee, 20f)
                pt(j.knee2, 20f)
            }
            for (prop in ex.props) {
                val v = prop.numbers
                when (prop.kind) {
                    DemoPropKind.BENCH, DemoPropKind.BOX -> {
                        pt(v[0], v[2])
                        pt(v[1], v[2])
                    }
                    DemoPropKind.BACKREST -> {
                        pt(v[0], v[1], 10f)
                        pt(v[2], v[3], 10f)
                    }
                    DemoPropKind.SUPPORT -> for (i in 0 until 8 step 2) pt(v[i], v[i + 1], 8f)
                    DemoPropKind.PULLEY -> {
                        pt(v[0], v[1], 18f)
                        pt(v[0], DemoDims.FLOOR, 18f)
                    }
                    DemoPropKind.ROLLER, DemoPropKind.LEVER -> pt(v[0], v[1], 10f)
                    DemoPropKind.PULL_UP_BAR -> {
                        pt(v[0], v[2] - 26, 6f)
                        pt(v[1], v[2] - 26, 6f)
                    }
                    DemoPropKind.RAILS -> {
                        pt(v[0] - v[1], v[2], 8f)
                        pt(v[0] + v[1], v[2], 8f)
                    }
                    DemoPropKind.SEAT -> {
                        val half = seatHalfWidth(prop)
                        pt(v[0] - half, v[1])
                        pt(v[0] + half, v[1])
                    }
                    DemoPropKind.PLATFORM, DemoPropKind.HAND_BAR, DemoPropKind.BAND -> Unit
                }
            }
            return DemoBounds(x0, y0, x1, DemoDims.FLOOR + 9)
        }

        /** Meia largura do assento; 0 ou ausente vale 30, como no motor de referência. */
        internal fun seatHalfWidth(prop: DemoProp): Float = prop.n(2).let { if (it == 0f) 30f else it }
    }
}
