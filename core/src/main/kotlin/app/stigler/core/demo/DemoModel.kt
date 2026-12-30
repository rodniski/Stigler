package app.stigler.core.demo

import kotlin.math.hypot

/** Ponto ou vetor no espaço do boneco (unidades do desenho; o chão fica em y = 288). */
data class Vec(val x: Float, val y: Float) {
    operator fun plus(other: Vec) = Vec(x + other.x, y + other.y)
    operator fun minus(other: Vec) = Vec(x - other.x, y - other.y)
    operator fun times(k: Float) = Vec(x * k, y * k)

    val length: Float get() = hypot(x, y)

    /** Vetor de tamanho 1 na mesma direção. O vetor nulo continua nulo. */
    fun unit(): Vec {
        val d = length
        return if (d == 0f) this else Vec(x / d, y / d)
    }

    companion object {
        val ZERO = Vec(0f, 0f)
    }
}

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

internal fun mix(a: Vec, b: Vec, t: Float) = Vec(lerp(a.x, b.x, t), lerp(a.y, b.y, t))

enum class DemoView { SIDE, FRONT }

/** Parte do corpo que acende. [key] é o nome usado em `acende` no arquivo. */
enum class DemoMuscle(val key: String) {
    THIGH("coxa"),
    GLUTE("gluteo"),
    HAMSTRING("posterior"),
    CALF("panturrilha"),
    CHEST("peito"),
    ABS("abdomen"),
    BACK("costas"),
    LATS("dorsal"),
    BICEPS("biceps"),
    TRICEPS("triceps"),
    SHOULDER("ombro"),
}

/**
 * Um trecho do ciclo: vai da pose [from] à pose [to] em [seconds]. Em fase de esforço ([effort])
 * o movimento sai rápido e freia no fim; nas outras, acelera e freia.
 */
data class DemoPhase(val label: String, val seconds: Float, val from: Int, val to: Int, val effort: Boolean)

/**
 * Pose completa: o que o exercício informa. Cotovelo e joelho NÃO estão aqui, saem por cinemática
 * inversa em [DemoSkeleton]. [hand2] e [ankle2] são o outro lado; [foot] e [foot2] são o ângulo do
 * pé em graus; [headTilt], quando existe, fixa o giro da cabeça em graus; [headOffset] desloca a
 * cabeça.
 */
data class DemoPose(
    val hip: Vec,
    val shoulder: Vec,
    val hand: Vec,
    val hand2: Vec,
    val ankle: Vec,
    val ankle2: Vec,
    val headOffset: Vec = Vec.ZERO,
    val headTilt: Float? = null,
    val foot: Float = 0f,
    val foot2: Float = 0f,
) {
    /** Pose entre esta (t = 0) e [other] (t = 1). */
    fun mixWith(other: DemoPose, t: Float): DemoPose = DemoPose(
        hip = mix(hip, other.hip, t),
        shoulder = mix(shoulder, other.shoulder, t),
        hand = mix(hand, other.hand, t),
        hand2 = mix(hand2, other.hand2, t),
        ankle = mix(ankle, other.ankle, t),
        ankle2 = mix(ankle2, other.ankle2, t),
        headOffset = mix(headOffset, other.headOffset, t),
        headTilt = if (headTilt == null && other.headTilt == null) {
            null
        } else {
            lerp(headTilt ?: other.headTilt!!, other.headTilt ?: headTilt!!, t)
        },
        foot = lerp(foot, other.foot, t),
        foot2 = lerp(foot2, other.foot2, t),
    )
}

/** Como o halter aparece: deitado, em pé, atravessado no antebraço ou visto de topo (um disco). */
enum class DemoDumbbellType(val key: String) {
    HORIZONTAL("h"),
    VERTICAL("v"),
    ACROSS_FOREARM("a"),
    ROUND("o"),
}

/** Halter numa das mãos. [otherHand] é `m2` no arquivo. */
data class DemoDumbbell(val otherHand: Boolean, val type: DemoDumbbellType)

enum class DemoPropKind(val key: String) {
    BENCH("banco"),
    BOX("caixa"),
    BACKREST("encosto"),
    SUPPORT("apoio"),
    PULLEY("polia"),
    PLATFORM("plataforma"),
    ROLLER("rolo"),
    LEVER("alavanca"),
    HAND_BAR("barramaos"),
    PULL_UP_BAR("barrafixa"),
    BAND("elastico"),
    RAILS("trilhos"),
    SEAT("assento"),
}

/**
 * Camada do aparelho. No motor de referência só `frente` muda a ordem: `meio` é desenhado junto
 * com `tras`, antes do boneco. O porte repete isso (ver [DemoProp.drawnInFront]).
 */
enum class DemoLayer(val key: String) {
    BACK("tras"),
    MIDDLE("meio"),
    FRONT("frente"),
}

/** Ponto do boneco em que um aparelho se prende. */
enum class DemoAnchor(val key: String) {
    HAND("m"),
    HAND2("m2"),
    ANKLE("p"),
    ANKLE2("p2"),
}

/**
 * Aparelho do cenário. [numbers] são os valores numéricos de `valores`, na ordem do arquivo;
 * [anchor] é o ponto do boneco citado (polia, plataforma, rolo e alavanca); [bar] é a barra curta
 * na ponta do cabo da polia.
 */
data class DemoProp(
    val kind: DemoPropKind,
    val layer: DemoLayer,
    val numbers: List<Float>,
    val anchor: DemoAnchor? = null,
    val bar: Boolean = false,
) {
    /** Verdadeiro só para a camada `frente`: é a única que o motor de referência desenha por cima. */
    val drawnInFront: Boolean get() = layer == DemoLayer.FRONT

    internal fun n(index: Int, default: Float = 0f): Float = numbers.getOrElse(index) { default }
}

/** Caixa que contém o boneco e os aparelhos em todas as poses. O quadro se ajusta a ela. */
data class DemoBounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * Um exercício da biblioteca. É só dado: poses, ritmo, músculo e dicas.
 *
 * [poses] já vêm completas (cada pose do arquivo só traz o que muda em relação à anterior, e a
 * leitura preenche o resto). [knee], [knee2], [elbow] e [elbow2] valem 1 ou -1 e dizem para que
 * lado dobram joelho e cotovelo. Com [singleDumbbell], de lado, só a mão de cá segura halter (a
 * outra está apoiada). [mirroredHands] e [mirroredFeet] dizem que o arquivo não informa
 * o outro lado: ele é a cópia deslocada (de lado) ou espelhada (de frente).
 */
data class DemoExercise(
    val id: String,
    val name: String,
    val view: DemoView,
    val group: String,
    val muscle: String,
    val tips: List<String>,
    val avoid: String,
    val isometric: Boolean,
    val bodyweight: Boolean,
    val machine: Boolean,
    val perSide: Boolean,
    val phases: List<DemoPhase>,
    val totalSeconds: Float,
    val poses: List<DemoPose>,
    val highlights: Set<DemoMuscle>,
    val keys: List<List<String>>,
    val dumbbells: List<DemoDumbbell> = emptyList(),
    val props: List<DemoProp> = emptyList(),
    val knee: Int = 1,
    val knee2: Int = 1,
    val elbow: Int = -1,
    val elbow2: Int = -1,
    val armBehind: Boolean = false,
    val singleDumbbell: Boolean = false,
    val mirroredHands: Boolean = true,
    val mirroredFeet: Boolean = true,
) {
    /** Calculada uma vez, na primeira vez que o exercício é desenhado. */
    val bounds: DemoBounds by lazy(LazyThreadSafetyMode.PUBLICATION) { DemoSkeleton.bounds(this) }

    internal fun lights(muscle: DemoMuscle): Boolean = muscle in highlights
}
