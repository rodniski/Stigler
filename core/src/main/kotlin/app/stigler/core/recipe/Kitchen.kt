package app.stigler.core.recipe

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.roundToInt

internal enum class Gender { M, F }

/** Substantivo com gênero e número, para o texto concordar ("o arroz", "da moela", "aos ovos"). */
internal data class Noun(val name: String, val gender: Gender, val plural: Boolean = false, val short: String = name) {
    private val article: String = (if (gender == Gender.M) "o" else "a") + (if (plural) "s" else "")

    /** "o arroz". */
    fun the(text: String = name): String = "$article $text"

    /** "do arroz". */
    fun of(text: String = name): String = "d$article $text"

    /** "no arroz". */
    fun at(text: String = name): String = "n$article $text"

    /** "ao arroz", "à moela". */
    fun to(text: String = name): String = when {
        gender == Gender.M -> "a$article $text"
        plural -> "às $text"
        else -> "à $text"
    }

    /** Concorda um adjetivo dado no masculino singular: "pronto" vira "prontas", "cru" vira "crua". */
    fun agree(adjective: String): String {
        val gendered = when {
            gender == Gender.M -> adjective
            adjective.endsWith("o") -> adjective.dropLast(1) + "a"
            else -> adjective + "a"
        }
        return if (plural) gendered + "s" else gendered
    }
}

internal object PtBr {
    /** "a", "a e b", "a, b e c". */
    fun list(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " e " + items.last()
    }

    fun capitalize(text: String): String = text.replaceFirstChar { it.uppercase() }

    fun decapitalize(text: String): String = text.replaceFirstChar { it.lowercase() }

    private val marks = Regex("\\p{M}+")
    private val notWord = Regex("[^a-z0-9]+")

    /** Minúsculas, sem acento, só letras e números separados por um espaço, com espaço nas pontas. */
    fun normalize(text: String): String =
        " " + Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(marks, "").replace(notWord, " ").trim() + " "

    private val parens = Regex("\\([^)]*\\)")

    /**
     * Junta orações numa frase só: "A, b e c". Verbo repetido logo em seguida é omitido ("Cozinhe
     * o arroz … e o macarrão …"). Se alguma oração já tem vírgula, ou "e" antes da última, a
     * separação é por ponto e vírgula, para a frase não ficar ambígua.
     */
    fun sentence(clauses: List<String>): String {
        fun bare(text: String) = text.replace(parens, "")
        fun compound(text: String) = bare(text).contains(" e ")
        val heavy = clauses.size > 1 && (clauses.any { bare(it).contains(", ") } || clauses.dropLast(1).any(::compound))
        val out = ArrayList<String>()
        clauses.forEachIndexed { i, clause ->
            out += when {
                i == 0 -> capitalize(clause)
                !heavy && clause.substringBefore(' ').equals(clauses[i - 1].substringBefore(' '), ignoreCase = true) -> clause.substringAfter(' ')
                else -> decapitalize(clause)
            }
        }
        return (if (heavy) out.joinToString("; ") else list(out)) + "."
    }
}

/** Papel do alimento na refeição. */
internal enum class Kind {
    MEAT, CANNED, COLD_CUT, EGG, TOFU,
    GRAIN, TUBER, BREAD, POPCORN, OATS, FLOUR, LEGUME,
    VEG_COOKED, VEG_RAW, ONION, GARLIC, HERB, SAUCE, ACID,
    FRUIT, JUICE, MILK, MILK_POWDER, YOGURT, CHEESE,
    NUT, SEED, NUT_BUTTER, OIL, SPREAD,
}

internal enum class Flag {
    /** Fígado: com cebola na refeição, vira acebolado. */
    LIVER,

    /** Massa: o molho de tomate vai nela. */
    PASTA,

    /** Pão que se abre e recheia. */
    SANDWICH,

    /** Base de lanche que se serve quente com manteiga por cima (cuscuz, mandioca, milho). */
    SNACK_BASE,

    /** Fruta que vai bem batida com leite ou cortada no mingau. */
    BLENDS,

    /** Queijo ralado: polvilha. */
    GRATED,

    /** Queijo de passar no pão. */
    CREAMY,

    /** Azeite: o preferido da salada. */
    OLIVE,

    /** Tomate: com cebola na refeição, vira vinagrete. */
    TOMATO,

    /** Entra no vinagrete quando há um (pimentão). */
    VINAGRETE,
    EGG_FRIED,
    EGG_BOILED,
}

/** Como falar do peso antes do preparo. */
internal enum class Raw {
    /** Não fala. */
    NONE,

    /** "125 g pronto, cerca de 45 g cru". */
    COOKED,

    /** "150 g, cerca de 215 g na compra". */
    BOUGHT,
}

/**
 * Um jeito de preparar. No [text], `{x}` é o alimento com as gramas e `{g}` é a gordura da
 * refeição usada no preparo; sem gordura sobrando, `{g}` vira [noFat].
 *
 * @property minutes tempo típico, aproximado; conhecimento geral de cozinha.
 * @property dry `true` = grelhado, assado ou dourado; `false` = cozido em água, pressão ou molho.
 */
internal data class Cook(val text: String, val minutes: Int, val noFat: String? = null, val dry: Boolean = true) {
    val usesFat: Boolean get() = "{g}" in text

    /** Passa pela frigideira ou pela grelha (cabe numa "tábua de grelhados"); só de forno não conta. */
    val grilled: Boolean get() = dry && (usesFat || "grelhe" in text.lowercase())
}

/**
 * Como um alimento é preparado e chamado.
 *
 * @property title nome num título de prato ("frango grelhado").
 * @property board nome numa tábua ("frango").
 * @property cook preparo normal; `null` = já vem pronto.
 * @property saute legume cozido: preparo quando sobra gordura para refogar.
 * @property sauteTitle nome no título quando refogado.
 * @property rawOf do que é o peso antes do preparo, quando não é "cru" nem "na compra" ("de fubá").
 * @property fruit fruta: como deixar pronta para comer, com `{x}`.
 */
internal data class Prep(
    val kind: Kind,
    val noun: Noun,
    val title: String = noun.name,
    val board: String = noun.short,
    val cook: Cook? = null,
    val saute: Cook? = null,
    val sauteTitle: String? = null,
    val raw: Raw = Raw.NONE,
    val rawOf: String? = null,
    val fruit: String? = null,
    val flags: Set<Flag> = emptySet(),
)

/** Um alimento da refeição com o preparo que a tabela conhece, ou `null` se ela não conhece. */
internal class Part(val item: RecipeItem, val prep: Prep?) {
    val grams: Int = item.grams.roundToInt().coerceAtLeast(1)
    val kind: Kind? get() = prep?.kind

    fun has(flag: Flag): Boolean = prep?.flags?.contains(flag) == true

    /**
     * Quantos ovos, quando a porção do alimento é de um ovo. Porção fora da faixa de um ovo comum
     * não é contada: aí vale só o peso.
     */
    val eggCount: Int? = if (prep?.kind == Kind.EGG) {
        val portion = item.portionGrams
        val count = if (portion != null && portion in ONE_EGG) item.grams / portion else null
        if (count != null && count >= 1.0 && abs(count - count.roundToInt()) < 1e-6) count.roundToInt() else null
    } else {
        null
    }

    val noun: Noun? = when {
        prep == null -> null
        prep.kind != Kind.EGG -> prep.noun
        eggCount == 1 -> Noun("ovo", Gender.M)
        eggCount != null -> Noun("$eggCount ovos", Gender.M, plural = true, short = "ovos")
        else -> Noun("ovos", Gender.M, plural = true)
    }

    private val plainName: String = PtBr.decapitalize(item.name)

    /** Peso antes do preparo, arredondado de 5 em 5 g; `null` se o rendimento é desconhecido ou não muda o peso. */
    private val rawGrams: Int? = item.yieldFactor?.takeIf { it > 0.0 && it.isFinite() && abs(it - 1.0) >= 0.03 }?.let { y ->
        val raw = (item.grams / y / 5.0).roundToInt() * 5
        raw.takeIf { it > 0 && it != grams }
    }

    private val amount: String = when {
        rawGrams == null || eggCount != null -> "$grams g"
        prep == null || noun == null -> "$grams g, cerca de $rawGrams g na compra"
        prep.raw == Raw.COOKED -> "$grams g ${noun.agree("pronto")}, cerca de $rawGrams g ${prep.rawOf ?: noun.agree("cru")}"
        prep.raw == Raw.BOUGHT -> "$grams g, cerca de $rawGrams g ${prep.rawOf ?: "na compra"}"
        else -> "$grams g"
    }

    /** "o arroz (125 g pronto, cerca de 45 g cru)". Alimento desconhecido vai sem artigo. */
    val full: String = (noun?.the() ?: plainName) + " ($amount)"

    /** "o arroz": para falar de novo do alimento, sem as gramas. */
    val ref: String = noun?.let { it.the(it.short) } ?: plainName

    /** "ao arroz". */
    val toRef: String = noun?.let { it.to(it.short) } ?: "a $plainName"

    /** Nome num título de prato. */
    fun title(sauteed: Boolean = false, fried: Boolean? = null): String = when {
        prep == null -> plainName
        prep.kind == Kind.EGG -> eggTitle(fried ?: has(Flag.EGG_FRIED))
        sauteed && prep.sauteTitle != null -> prep.sauteTitle
        else -> prep.title
    }

    private fun eggTitle(fried: Boolean): String = when {
        eggCount == 1 -> if (fried) "ovo frito" else "ovo cozido"
        else -> if (fried) "ovos fritos" else "ovos cozidos"
    }

    companion object {
        /** Faixa de peso, sem casca, em que uma porção é lida como um ovo. */
        val ONE_EGG = 40.0..65.0
    }
}

/** Para quê a gordura é pedida; cada uso prefere um tipo. */
internal enum class FatUse { PAN, EGG, AROMA, SALAD, SALAD_OLIVE, VEG, SPREAD }

internal enum class FatForm { EM, COM, OBJECT }

/**
 * A gordura da refeição (óleo, azeite, manteiga, margarina), dividida entre os preparos. Cada 5 g
 * dão para um preparo: 5 g vão inteiros para um só, 15 g se dividem em até três. O texto cita as
 * gramas na primeira vez e depois fala em "outra metade" ou "restante".
 */
internal class Fats(private val fats: List<Part>) {
    class Grant(val fat: Part)

    private val granted = HashMap<Part, Int>()
    private val written = HashMap<Part, Int>()

    val any: Boolean get() = fats.isNotEmpty()

    private fun type(fat: Part): Int = when {
        fat.kind == Kind.SPREAD -> 2
        fat.has(Flag.OLIVE) -> 1
        else -> 0
    }

    private fun preference(use: FatUse): List<Int> = when (use) {
        FatUse.PAN, FatUse.AROMA -> listOf(0, 1, 2)
        FatUse.EGG -> listOf(2, 0, 1)
        FatUse.SALAD -> listOf(1, 0)
        FatUse.SALAD_OLIVE -> listOf(1)
        FatUse.VEG -> listOf(1, 0, 2)
        FatUse.SPREAD -> listOf(2)
    }

    /** Pede gordura para um preparo. Chame na ordem de prioridade; `null` = não sobrou. */
    fun request(use: FatUse): Grant? {
        val order = preference(use)
        val fat = fats.filter { type(it) in order && (granted[it] ?: 0) < maxOf(1, it.grams / 5) }
            .minByOrNull { order.indexOf(type(it)) } ?: return null
        granted.merge(fat, 1, Int::plus)
        return Grant(fat)
    }

    /** Há gordura deste uso ainda sem destino? */
    fun available(use: FatUse): Boolean {
        val order = preference(use)
        return fats.any { type(it) in order && (granted[it] ?: 0) < maxOf(1, it.grams / 5) }
    }

    /** Texto da gordura num preparo. Chame na ordem em que os passos aparecem. */
    fun phrase(grant: Grant, form: FatForm): String {
        val fat = grant.fat
        val noun = fat.noun!!
        val total = granted.getValue(fat)
        val index = written.merge(fat, 1, Int::plus)!! - 1
        val full = fat.full.substringAfter(' ')
        val whole = when {
            total == 1 -> fat.full
            index == 0 && total == 2 -> "metade d${fat.full}"
            index == 0 -> "um pouco d${fat.full}"
            index == total - 1 && total == 2 -> "a outra metade ${noun.of(noun.short)}"
            index == total - 1 -> "o restante ${noun.of(noun.short)}"
            else -> "mais um pouco ${noun.of(noun.short)}"
        }
        return when (form) {
            FatForm.OBJECT -> whole
            FatForm.COM -> "com $whole"
            FatForm.EM -> when {
                total == 1 -> noun.at(full)
                whole.startsWith("a ") || whole.startsWith("o ") -> "n$whole"
                else -> "em $whole"
            }
        }
    }

    /** Gorduras que nenhum preparo usou. */
    fun unused(): List<Part> = fats.filter { it !in granted }

    companion object {
        /** Gordura que não tem onde entrar na refeição (nem pão, nem panela, nem nada quente). */
        fun nowhere(spare: List<Part>): String =
            "Use ${PtBr.list(spare.map { it.full })} no preparo de outra refeição do dia: nesta não há onde pôr"
    }
}

/** Passos de preparo, com o tempo do mais demorado. */
internal class Steps {
    val times = ArrayList<Int>()

    fun cook(part: Part, cook: Cook, fats: Fats, grant: Fats.Grant?): String {
        times += cook.minutes
        val fat = if (!cook.usesFat) "" else grant?.let { fats.phrase(it, FatForm.EM) } ?: cook.noFat.orEmpty()
        return cook.text.replace("{x}", part.full).replace("{g}", fat).replace("  ", " ")
    }

    /** Tempo total: o preparo mais demorado mais [extra] minutos de bancada, de 5 em 5. */
    fun total(extra: Int): Int = (((times.maxOrNull() ?: 0) + extra + 4) / 5) * 5
}

/** Tira os alimentos da refeição por papel; o que sobra não pode ficar de fora da receita. */
internal class Bag(parts: List<Part>) {
    private val left = parts.toMutableList()

    fun take(vararg kinds: Kind): List<Part> {
        val got = left.filter { it.kind in kinds }
        left.removeAll(got)
        return got
    }

    fun rest(): List<Part> = left.toList().also { left.clear() }
}
