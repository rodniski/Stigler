package app.stigler.core.demo

import app.stigler.core.io.FormatException
import app.stigler.core.io.fail
import java.text.Normalizer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Biblioteca de demonstrações: os exercícios que o Stig sabe mostrar. Vem do recurso
 * `/demo/exercicios.json`, lido e validado uma vez, na primeira consulta.
 */
object DemoLibrary {

    const val FORMAT = "stigler.demonstracoes"
    const val VERSION = 1
    private const val RESOURCE = "/demo/exercicios.json"

    /** Todos os exercícios, pelo id, na ordem do arquivo. */
    val all: Map<String, DemoExercise> by lazy {
        val stream = DemoLibrary::class.java.getResourceAsStream(RESOURCE)
            ?: error("Recurso $RESOURCE não encontrado.")
        val text = stream.use { it.readBytes().toString(Charsets.UTF_8) }
        try {
            parse(text)
        } catch (e: FormatException) {
            throw IllegalStateException("Biblioteca de demonstrações inválida: ${e.message}", e)
        }
    }

    /** Cores de fundo por grupo (`FUNDO` do motor de referência), em ARGB. */
    internal val backgrounds: Map<String, Int> = mapOf(
        "perna" to 0xFF9EDDB8.toInt(),
        "empurra" to 0xFFF6B4C8.toInt(),
        "puxa" to 0xFFC6B4F2.toInt(),
        "core" to 0xFFF8D9A8.toInt(),
    )

    /**
     * Acha a demonstração de um exercício da ficha: primeiro por id igual; depois pelo nome, sem
     * acento e em minúsculas, usando `chaves`: vale o conjunto de chaves todo presente no texto,
     * e ganha o conjunto com mais palavras; empate = ordem do arquivo. Nome com " ou " devolve a
     * primeira parte que casar.
     *
     * Uma chave está presente quando alguma palavra do texto começa com ela ("joelho" casa com
     * "joelhos"). Sem [name], o próprio [idOrName] é tratado como nome.
     */
    fun find(idOrName: String, name: String? = null): DemoExercise? {
        all[idOrName]?.let { return it }
        if (name != null) findAll(name).firstOrNull()?.let { return it }
        return findAll(idOrName).firstOrNull()
    }

    /** Para "X ou Y": todas as que casarem, na ordem do texto e sem repetir. */
    fun findAll(text: String): List<DemoExercise> {
        all[text.trim()]?.let { return listOf(it) }
        return normalize(text).split(" ou ").mapNotNull(::match).distinct()
    }

    /** Minúsculas, sem acento, com `_` e `-` virando espaço. */
    internal fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[_\\-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private val wordBreak = Regex("[^a-z0-9]+")

    private fun match(normalized: String): DemoExercise? {
        // Plural em "ões" conta como o singular em "ão": "flexões" casa com a chave "flexao".
        val words = normalized.split(wordBreak).filter { it.isNotEmpty() }
            .flatMap { if (it.endsWith("oes")) listOf(it, it.dropLast(3) + "ao") else listOf(it) }
        var best: DemoExercise? = null
        var bestSize = 0
        for (ex in all.values) {
            for (set in ex.keys) {
                if (set.size > bestSize && set.all { key -> words.any { it.startsWith(key) } }) {
                    best = ex
                    bestSize = set.size
                }
            }
        }
        return best
    }

    // ---------- leitura ----------

    /** Lê o texto do arquivo. Erro de conteúdo vira [FormatException], com o exercício e o campo. */
    internal fun parse(text: String): Map<String, DemoExercise> {
        val root = try {
            Json.parseToJsonElement(text.removePrefix("\uFEFF"))
        } catch (e: SerializationException) {
            fail("O texto não é um JSON válido. (${e.message?.lineSequence()?.first()})")
        }
        val file = Obj(root as? JsonObject ?: fail("O arquivo deve ser um objeto JSON, entre { e }."), "arquivo")
        if (file.string("formato") != FORMAT) fail("Campo \"formato\": esperado \"$FORMAT\".")
        if (file.number("versao") > VERSION) fail("O arquivo é de uma versão mais nova que este app.")
        val entries = file.obj("exercicios")
        val result = LinkedHashMap<String, DemoExercise>()
        for ((id, element) in entries.json) {
            val where = "exercício \"$id\""
            result[id] = exercise(id, Obj(element as? JsonObject ?: fail("O $where deve ser um objeto."), where))
        }
        if (result.isEmpty()) fail("Campo \"exercicios\": a lista está vazia.")
        return result
    }

    private fun exercise(id: String, o: Obj): DemoExercise {
        val view = when (val v = o.string("vista")) {
            "lado" -> DemoView.SIDE
            "frente" -> DemoView.FRONT
            else -> o.bad("vista", "deve ser \"lado\" ou \"frente\", veio \"$v\"")
        }
        val group = o.string("grupo")
        if (group !in backgrounds) o.bad("grupo", "\"$group\" não existe; use ${backgrounds.keys.joinToString()}")
        val poses = poses(o)
        val phases = o.objects("ritmo").map { p ->
            val phase = DemoPhase(
                label = p.string("rotulo"),
                seconds = p.number("segundos"),
                from = p.index("de", poses.poses.size),
                to = p.index("para", poses.poses.size),
                effort = p.boolean("esforco"),
            )
            if (phase.seconds <= 0f) p.bad("segundos", "deve ser maior que zero")
            phase
        }
        if (phases.isEmpty()) o.bad("ritmo", "precisa de pelo menos uma fase")
        val default = if (view == DemoView.FRONT) 1 else -1
        val knee = o.optSign("joelho") ?: 1
        val elbow = o.optSign("cotovelo") ?: default
        return DemoExercise(
            id = id,
            name = o.string("nome"),
            view = view,
            group = group,
            muscle = o.string("musculo"),
            tips = o.strings("dicas"),
            avoid = o.string("evite"),
            isometric = o.optBoolean("isometrico") ?: false,
            bodyweight = o.optBoolean("peso_do_corpo") ?: false,
            machine = o.optBoolean("maquina") ?: false,
            perSide = o.optBoolean("por_lado") ?: false,
            phases = phases,
            totalSeconds = phases.fold(0f) { sum, p -> sum + p.seconds },
            poses = poses.poses,
            highlights = o.strings("acende").map { key ->
                DemoMuscle.entries.firstOrNull { it.key == key } ?: o.bad("acende", "\"$key\" não é uma parte do corpo conhecida")
            }.toSet(),
            keys = o.array("chaves").map { set ->
                val words = (set as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
                if (words == null || words.isEmpty() || words.any { it.isNullOrBlank() }) {
                    o.bad("chaves", "deve ser uma lista de listas de palavras")
                }
                words.map { normalize(it!!) }
            },
            dumbbells = o.optObjects("halteres").map { h ->
                val hand = h.string("em")
                if (hand != "m" && hand != "m2") h.bad("em", "deve ser \"m\" ou \"m2\"")
                val type = h.string("tipo")
                DemoDumbbell(
                    otherHand = hand == "m2",
                    type = DemoDumbbellType.entries.firstOrNull { it.key == type } ?: h.bad("tipo", "\"$type\" não existe"),
                )
            },
            props = o.optObjects("aparelhos").map { prop(it, view) },
            knee = knee,
            knee2 = o.optSign("joelho2") ?: knee,
            elbow = elbow,
            elbow2 = o.optSign("cotovelo2") ?: elbow,
            armBehind = o.optBoolean("braco_atras") ?: false,
            singleDumbbell = o.optBoolean("um_halter") ?: false,
            mirroredHands = poses.mirroredHands,
            mirroredFeet = poses.mirroredFeet,
        )
    }

    private class Poses(val poses: List<DemoPose>, val mirroredHands: Boolean, val mirroredFeet: Boolean)

    /** Pose como está no arquivo: só o que muda. */
    private data class RawPose(
        val q: Vec? = null, val o: Vec? = null, val m: Vec? = null, val m2: Vec? = null,
        val p: Vec? = null, val p2: Vec? = null, val cb: Vec? = null,
        val c: Float? = null, val pe: Float? = null, val pe2: Float? = null,
    )

    /** Mesmo preparo do motor de referência (`prepara`): cada pose herda da anterior. */
    private fun poses(o: Obj): Poses {
        val raw = o.objects("poses").map { p ->
            RawPose(
                p.optPoint("q"), p.optPoint("o"), p.optPoint("m"), p.optPoint("m2"),
                p.optPoint("p"), p.optPoint("p2"), p.optPoint("cb"),
                p.optNumber("c"), p.optNumber("pe"), p.optNumber("pe2"),
            )
        }
        if (raw.isEmpty()) o.bad("poses", "precisa de pelo menos uma pose")
        val mirroredHands = raw.none { it.m2 != null }
        val mirroredFeet = raw.none { it.p2 != null }
        var previous = RawPose(cb = Vec.ZERO, pe = 0f)
        val poses = raw.mapIndexed { i, p ->
            var r = RawPose(
                p.q ?: previous.q, p.o ?: previous.o, p.m ?: previous.m, p.m2 ?: previous.m2,
                p.p ?: previous.p, p.p2 ?: previous.p2, p.cb ?: previous.cb,
                p.c ?: previous.c, p.pe ?: previous.pe, p.pe2 ?: previous.pe2,
            )
            if (mirroredHands) r = r.copy(m2 = r.m)
            if (mirroredFeet) {
                r = r.copy(p2 = r.p)
                if (p.pe != null || r.pe2 == null) r = r.copy(pe2 = r.pe)
            }
            if (r.pe2 == null) r = r.copy(pe2 = r.pe)
            previous = r
            fun need(value: Vec?, key: String): Vec =
                value ?: o.bad("poses", "falta \"$key\" na pose ${i + 1} (a primeira pose precisa de q, o, m e p)")
            DemoPose(
                hip = need(r.q, "q"),
                shoulder = need(r.o, "o"),
                hand = need(r.m, "m"),
                hand2 = need(r.m2, "m2"),
                ankle = need(r.p, "p"),
                ankle2 = need(r.p2, "p2"),
                headOffset = r.cb ?: Vec.ZERO,
                headTilt = r.c,
                foot = r.pe ?: 0f,
                foot2 = r.pe2 ?: 0f,
            )
        }
        return Poses(poses, mirroredHands, mirroredFeet)
    }

    /** Quantos números cada aparelho aceita em `valores`, e se cita um ponto do boneco. */
    private fun arity(kind: DemoPropKind): Triple<Int, Int, Boolean> = when (kind) {
        DemoPropKind.BENCH, DemoPropKind.BOX -> Triple(3, 3, false)
        DemoPropKind.BACKREST -> Triple(4, 5, false)
        DemoPropKind.SUPPORT -> Triple(8, 8, false)
        DemoPropKind.PULLEY -> Triple(2, 2, true)
        DemoPropKind.PLATFORM -> Triple(1, 2, true)
        DemoPropKind.ROLLER -> Triple(3, 3, true)
        DemoPropKind.LEVER -> Triple(2, 2, true)
        DemoPropKind.HAND_BAR -> Triple(1, 2, false)
        DemoPropKind.PULL_UP_BAR -> Triple(3, 3, false)
        DemoPropKind.BAND -> Triple(2, 3, false)
        DemoPropKind.RAILS -> Triple(3, 3, false)
        DemoPropKind.SEAT -> Triple(2, 4, false)
    }

    private fun prop(o: Obj, view: DemoView): DemoProp {
        val type = o.string("tipo")
        val kind = DemoPropKind.entries.firstOrNull { it.key == type } ?: o.bad("tipo", "aparelho \"$type\" não existe")
        val layerKey = o.optString("camada") ?: DemoLayer.BACK.key
        val layer = DemoLayer.entries.firstOrNull { it.key == layerKey } ?: o.bad("camada", "\"$layerKey\" não existe")
        val numbers = mutableListOf<Float>()
        var anchor: DemoAnchor? = null
        var bar = false
        for (value in o.array("valores")) {
            val primitive = value as? JsonPrimitive ?: o.bad("valores", "só aceita números e textos")
            when {
                !primitive.isString -> numbers += primitive.content.toFloatOrNull()?.takeIf { it.isFinite() }
                    ?: o.bad("valores", "\"${primitive.content}\" não é um número")
                primitive.content.isEmpty() -> Unit
                primitive.content == "barra" -> bar = true
                else -> anchor = DemoAnchor.entries.firstOrNull { it.key == primitive.content }
                    ?: o.bad("valores", "\"${primitive.content}\" não é um ponto do boneco")
            }
        }
        val (min, max, anchored) = arity(kind)
        if (numbers.size !in min..max) o.bad("valores", "\"$type\" pede de $min a $max números, vieram ${numbers.size}")
        if (anchored && anchor == null) o.bad("valores", "\"$type\" precisa dizer o ponto do boneco (\"m\" ou \"p\")")
        // Estes três usam as duas mãos ou os dois pés lado a lado: só existem de frente. O rolo
        // usa o joelho de lado.
        val frontOnly = kind == DemoPropKind.HAND_BAR || kind == DemoPropKind.BAND || kind == DemoPropKind.RAILS
        if (frontOnly && view != DemoView.FRONT) o.bad("tipo", "\"$type\" só existe na vista de frente")
        if (kind == DemoPropKind.ROLLER && view != DemoView.SIDE) o.bad("tipo", "\"$type\" só existe na vista de lado")
        return DemoProp(kind, layer, numbers, anchor, bar)
    }

    /** Objeto JSON com o nome do item, para as mensagens de erro. Aqui número pode ser negativo. */
    private class Obj(val json: JsonObject, val where: String) {
        fun bad(key: String, problem: String): Nothing = fail("Campo \"$key\" em $where: $problem.")

        private fun get(key: String): JsonElement? = json[key]?.takeUnless { it is JsonNull }

        private fun primitive(key: String): JsonPrimitive? =
            get(key)?.let { it as? JsonPrimitive ?: bad(key, "deve ser um valor simples") }

        fun optString(key: String): String? = primitive(key)?.let {
            if (!it.isString) bad(key, "deve ser um texto entre aspas")
            it.content
        }

        fun string(key: String): String = optString(key)?.takeIf { it.isNotBlank() } ?: bad(key, "é obrigatório")

        fun optBoolean(key: String): Boolean? = primitive(key)?.let {
            if (it.isString || (it.content != "true" && it.content != "false")) bad(key, "deve ser true ou false")
            it.content == "true"
        }

        fun boolean(key: String): Boolean = optBoolean(key) ?: bad(key, "é obrigatório")

        fun optNumber(key: String): Float? = primitive(key)?.let { number(key, it) }

        fun number(key: String): Float = optNumber(key) ?: bad(key, "é obrigatório")

        private fun number(key: String, element: JsonElement): Float =
            (element as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toFloatOrNull()?.takeIf { it.isFinite() }
                ?: bad(key, "deve ser um número (com ponto, sem aspas)")

        fun optSign(key: String): Int? = optNumber(key)?.let {
            if (it != 1f && it != -1f) bad(key, "deve ser 1 ou -1")
            it.toInt()
        }

        fun index(key: String, size: Int): Int {
            val value = number(key)
            if (value != Math.rint(value.toDouble()).toFloat() || value < 0 || value >= size) {
                bad(key, "deve ser o número de uma pose, de 0 a ${size - 1}")
            }
            return value.toInt()
        }

        fun optPoint(key: String): Vec? = get(key)?.let {
            val list = it as? JsonArray ?: bad(key, "deve ser um ponto [x, y]")
            if (list.size != 2) bad(key, "deve ser um ponto [x, y]")
            Vec(number(key, list[0]), number(key, list[1]))
        }

        fun array(key: String): JsonArray =
            get(key)?.let { it as? JsonArray ?: bad(key, "deve ser uma lista, entre [ e ]") } ?: bad(key, "é obrigatório")

        fun strings(key: String): List<String> = array(key).map {
            (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: bad(key, "deve ser uma lista de textos")
        }

        fun obj(key: String): Obj =
            Obj(get(key) as? JsonObject ?: bad(key, "deve ser um objeto, entre { e }"), "$key de $where")

        fun objects(key: String): List<Obj> = array(key).mapIndexed { i, element ->
            Obj(element as? JsonObject ?: bad(key, "o item ${i + 1} deve ser um objeto"), "$key nº ${i + 1} de $where")
        }

        fun optObjects(key: String): List<Obj> = if (get(key) == null) emptyList() else objects(key)
    }
}
