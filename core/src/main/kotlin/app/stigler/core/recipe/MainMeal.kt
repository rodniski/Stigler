package app.stigler.core.recipe

import app.stigler.core.model.FoodGroup

/** Ovo é cozido ou frito, nunca omelete nem mexido: é como o dono do app come. */
internal object Eggs {
    private val fry = Cook("Frite {x} {g} por cerca de 3 min", 3, noFat = "em frigideira antiaderente")
    private val boil = Cook("Cozinhe {x} em água fervente por cerca de 10 min e descasque", 10)

    /**
     * Vale o que o nome do alimento diz (os dados nutricionais são daquele preparo). Se o nome não
     * diz, frita quando a refeição tem gordura para isso e cozinha quando não tem.
     */
    fun fried(part: Part, fats: Fats): Boolean = when {
        part.has(Flag.EGG_FRIED) -> true
        part.has(Flag.EGG_BOILED) -> false
        else -> fats.available(FatUse.EGG)
    }

    fun cook(fried: Boolean): Cook = if (fried) fry else boil
}

/** Um passo em montagem: orações que viram uma frase. */
internal class Draft(val tag: Tag, clauses: List<String>, private val solo: String = "") {
    enum class Tag { BASE, LEGUME, STARCH, AROMA, PROTEIN, WET, TOPPING, SANDWICH, FRUIT, VEG, SALAD, FINISH, DESSERT }

    val clauses = clauses.toMutableList()

    /** [solo] é um complemento que só cabe quando o passo tem uma oração só. */
    fun text(): String = PtBr.sentence(if (clauses.size == 1) listOf(clauses[0] + solo) else clauses)
}

internal const val MAX_STEPS = 6

/** Junta passos até caberem em [MAX_STEPS], tentando primeiro os pares de [pairs], na ordem. */
internal fun fit(drafts: MutableList<Draft>, pairs: List<Pair<Draft.Tag, Draft.Tag>>): List<String> {
    fun merge(a: Int, b: Int) {
        drafts[a].clauses += drafts[b].clauses
        drafts.removeAt(b)
    }
    while (drafts.size > MAX_STEPS) {
        val pair = pairs.firstNotNullOfOrNull { (first, second) ->
            val b = drafts.indexOfLast { it.tag == second }
            val a = if (b < 0) null else drafts.indices.lastOrNull { it != b && drafts[it].tag == first && (first != second || it < b) }
            a?.let { minOf(it, b) to maxOf(it, b) }
        }
        if (pair != null) merge(pair.first, pair.second) else merge(drafts.size - 2, drafts.size - 1)
    }
    return drafts.map { it.text() }
}

/**
 * Almoço e jantar. Cada alimento é preparado sozinho, no seu passo e com o seu tempo, e tudo vai
 * lado a lado: num prato quando é uma combinação comum (uma proteína com arroz, massa, raiz ou
 * feijão), numa tábua quando é mistura estranha (duas ou mais proteínas, ou proteína sem base).
 * Nada é misturado numa panela só.
 */
internal object MainMeal {
    private const val MAX_SIDES = 4
    private const val MAX_BOARD_SIDES = 3

    fun compose(parts: List<Part>): Recipe {
        val bag = Bag(parts)
        val meats = bag.take(Kind.MEAT, Kind.CANNED, Kind.COLD_CUT).sortedByDescending { it.grams }
        val eggs = bag.take(Kind.EGG)
        val tofu = bag.take(Kind.TOFU)
        val starches = bag.take(Kind.GRAIN, Kind.TUBER, Kind.POPCORN).sortedByDescending { it.grams }
        val legumes = bag.take(Kind.LEGUME).sortedByDescending { it.grams }
        val cooked = bag.take(Kind.VEG_COOKED)
        var raw = bag.take(Kind.VEG_RAW)
        var onions = bag.take(Kind.ONION)
        val garlic = bag.take(Kind.GARLIC)
        var herbs = bag.take(Kind.HERB)
        var sauces = bag.take(Kind.SAUCE)
        var acids = bag.take(Kind.ACID)
        val fats = Fats(bag.take(Kind.OIL, Kind.SPREAD))
        val dessert = bag.take(Kind.FRUIT, Kind.YOGURT)
        val drinks = bag.take(Kind.JUICE, Kind.MILK)
        val seeds = bag.take(Kind.SEED)
        val flours = bag.take(Kind.FLOUR)
        val cheeses = bag.take(Kind.CHEESE)
        val nuts = bag.take(Kind.NUT)
        val breads = bag.take(Kind.BREAD)
        var others = bag.rest()

        val proteins = meats + eggs + tofu

        // Tomate com cebola vira vinagrete; pimentão e ervas vão junto.
        var vinagrete = emptyList<Part>()
        if (raw.any { it.has(Flag.TOMATO) } && onions.isNotEmpty()) {
            vinagrete = raw.filter { it.has(Flag.TOMATO) } + onions + raw.filter { it.has(Flag.VINAGRETE) } + herbs
            raw = raw.filter { it !in vinagrete }
            onions = emptyList()
            herbs = emptyList()
        }

        // Cebola e alho temperam um preparo só: o fígado (acebolado), o feijão, a carne, a base.
        // É tempero, não mistura: o resto continua cada um no seu passo.
        val liver = meats.firstOrNull { it.has(Flag.LIVER) }
        var aroma = onions + garlic
        val aromaTarget = if (aroma.isEmpty()) null else liver
            ?: legumes.firstOrNull()
            ?: meats.firstOrNull { it.kind == Kind.MEAT }
            ?: tofu.firstOrNull()
            ?: starches.firstOrNull()
            ?: cooked.firstOrNull()
        // Carne de frigideira: o tempero doura na mesma frigideira, logo depois dela.
        val samePan = aromaTarget != null && (aromaTarget.kind == Kind.MEAT || aromaTarget.kind == Kind.TOFU) && aromaTarget.prep?.cook?.usesFat == true
        if (aromaTarget == null) {
            raw = raw + onions
            others = garlic + others
            aroma = emptyList()
        }

        // A gordura da refeição, na ordem de quem mais precisa dela.
        val fried = eggs.associateWith { Eggs.fried(it, fats) }
        fun cookOf(part: Part): Cook? = if (part.kind == Kind.EGG) Eggs.cook(fried.getValue(part)) else part.prep?.cook
        val grants = HashMap<Part, Fats.Grant>()
        val inOrder = proteins.sortedByDescending { cookOf(it)?.minutes ?: -1 }
        val hasSalad = vinagrete.isNotEmpty() || raw.isNotEmpty()
        // Azeite vai primeiro para a salada; óleo e manteiga, primeiro para a frigideira.
        val oliveGrant = if (hasSalad) fats.request(FatUse.SALAD_OLIVE) else null
        for (protein in proteins) {
            if (cookOf(protein)?.usesFat == true) fats.request(if (protein.kind == Kind.EGG) FatUse.EGG else FatUse.PAN)?.let { grants[protein] = it }
        }
        val aromaGrant = if (aromaTarget != null && !samePan) fats.request(FatUse.AROMA) else null
        val saladGrant = oliveGrant ?: if (hasSalad) fats.request(FatUse.SALAD) else null
        for (veg in cooked) {
            if (veg.prep?.saute != null || veg.prep?.cook?.usesFat == true) fats.request(FatUse.VEG)?.let { grants[veg] = it }
        }
        val starchGrant = if (starches.isNotEmpty()) fats.request(FatUse.SPREAD) else null
        fun sauteed(veg: Part) = veg in grants && veg.prep?.saute != null

        // ------------------------------------------------------------------------------ passos
        val steps = Steps()
        val drafts = ArrayList<Draft>()
        fun add(tag: Draft.Tag, clauses: List<String>) {
            if (clauses.isNotEmpty()) drafts += Draft(tag, clauses)
        }

        // Feijão do zero demora; quem já tem cozido só aquece.
        if (legumes.isNotEmpty()) {
            val clauses = legumes.map { steps.cook(it, it.prep!!.cook!!, fats, null) }
            drafts += Draft(Draft.Tag.LEGUME, clauses, solo = ", ou só aqueça se já estiver ${legumes[0].noun!!.agree("cozido")}")
        }

        val pasta = starches.firstOrNull { it.has(Flag.PASTA) }?.takeIf { sauces.isNotEmpty() }
        val starchClauses = ArrayList<String>()
        for (starch in starches.sortedByDescending { it.prep?.cook?.minutes ?: 0 }) {
            starch.prep?.cook?.let { starchClauses += steps.cook(starch, it, fats, null) }
        }
        if (pasta != null) {
            starchClauses += "aqueça ${PtBr.list(sauces.map { it.full })} e misture ${pasta.toRef}"
            sauces = emptyList()
        }
        if (starchGrant != null) starchClauses += "misture ${fats.phrase(starchGrant, FatForm.OBJECT)} ${starches.first().toRef} ainda quente"
        add(Draft.Tag.STARCH, starchClauses)

        if (aromaTarget != null && !samePan) {
            val list = PtBr.list(aroma.map { it.full })
            val onProtein = aromaTarget.kind == Kind.MEAT || aromaTarget.kind == Kind.TOFU
            val chopped = if (aroma.size == 1) aroma[0].noun!!.agree("picado") else if (aroma.all { it.noun!!.gender == Gender.F }) "picadas" else "picados"
            steps.times += 5
            val clause = when {
                aromaGrant != null && onProtein -> "Refogue $list ${fats.phrase(aromaGrant, FatForm.EM)} até dourar e sirva sobre ${aromaTarget.ref}"
                aromaGrant != null -> "Refogue $list ${fats.phrase(aromaGrant, FatForm.EM)} até dourar e misture ${aromaTarget.toRef}"
                onProtein -> "Doure $list em frigideira antiaderente e sirva sobre ${aromaTarget.ref}"
                else -> "Junte $list $chopped ${aromaTarget.toRef} enquanto cozinha"
            }
            add(Draft.Tag.AROMA, listOf(clause))
        }

        for (protein in inOrder) {
            val cook = cookOf(protein)
            val clause = if (cook != null) steps.cook(protein, cook, fats, grants[protein]) else "Separe ${protein.full} em fatias"
            val after = if (protein == aromaTarget && samePan) "na mesma frigideira, doure ${PtBr.list(aroma.map { it.full })}" else null
            add(Draft.Tag.PROTEIN, listOfNotNull(clause, after))
        }

        add(
            Draft.Tag.VEG,
            cooked.map { veg -> steps.cook(veg, if (sauteed(veg)) veg.prep!!.saute!! else veg.prep!!.cook!!, fats, grants[veg]) },
        )

        val dressing = (if (vinagrete.isNotEmpty() || raw.isNotEmpty()) acids.map { it.full } else emptyList()) +
            listOfNotNull(saladGrant?.let { fats.phrase(it, FatForm.OBJECT) })
        if (vinagrete.isNotEmpty() || raw.isNotEmpty()) acids = emptyList()
        val seasoned = if (dressing.isEmpty()) "" else " e tempere com ${PtBr.list(dressing)}"
        val saladClauses = ArrayList<String>()
        if (vinagrete.isNotEmpty()) saladClauses += "Pique bem miúdo ${PtBr.list(vinagrete.map { it.full })} para o vinagrete$seasoned"
        if (raw.isNotEmpty()) saladClauses += "Pique ${PtBr.list(raw.map { it.full })} para a salada" + if (vinagrete.isEmpty()) seasoned else ""
        add(Draft.Tag.SALAD, saladClauses)

        val board = proteins.size >= 2 || (proteins.size == 1 && starches.isEmpty() && legumes.isEmpty())
        val hasSides = starches.isNotEmpty() || legumes.isNotEmpty() || cooked.isNotEmpty() || raw.isNotEmpty() || vinagrete.isNotEmpty()
        val finish = ArrayList<String>()
        finish += when {
            board && meats.size >= 2 && hasSides -> "Arrume tudo lado a lado numa tábua, com as carnes no centro e os acompanhamentos em volta"
            board && meats.size >= 2 -> "Arrume as carnes lado a lado numa tábua"
            board -> "Arrume tudo lado a lado numa tábua"
            else -> "Monte o prato com tudo lado a lado"
        }
        val unusedFats = fats.unused()
        val sprinkle = seeds + cheeses.filter { it.has(Flag.GRATED) } + herbs + if (legumes.isEmpty()) flours else emptyList()
        if (sprinkle.isNotEmpty()) finish += "polvilhe ${PtBr.list(sprinkle.map { it.full })} por cima"
        if (legumes.isNotEmpty() && flours.isNotEmpty()) finish += "polvilhe ${PtBr.list(flours.map { it.full })} sobre ${legumes.first().ref}"
        val extras = cheeses.filter { !it.has(Flag.GRATED) } + nuts
        if (extras.isNotEmpty()) finish += "junte ${PtBr.list(extras.map { it.full })}"
        val drizzle = acids + unusedFats.filter { it.kind == Kind.OIL }
        if (drizzle.isNotEmpty()) finish += "regue com ${PtBr.list(drizzle.map { it.full })}"
        if (sauces.isNotEmpty()) finish += "aqueça ${PtBr.list(sauces.map { it.full })} para servir por cima"
        val with = breads + drinks + unusedFats.filter { it.kind == Kind.SPREAD }
        if (with.isNotEmpty()) finish += "sirva com ${PtBr.list(with.map { it.full })}"
        if (others.isNotEmpty()) finish += "sirva também ${PtBr.list(others.map { it.full })}"
        add(Draft.Tag.FINISH, finish)

        if (dessert.isNotEmpty()) add(Draft.Tag.DESSERT, listOf("Deixe ${PtBr.list(dessert.map { it.full })} para a sobremesa"))

        val text = fit(
            drafts,
            listOf(
                Draft.Tag.FINISH to Draft.Tag.DESSERT,
                Draft.Tag.VEG to Draft.Tag.SALAD,
                Draft.Tag.LEGUME to Draft.Tag.AROMA,
                Draft.Tag.LEGUME to Draft.Tag.STARCH,
                Draft.Tag.STARCH to Draft.Tag.AROMA,
                Draft.Tag.PROTEIN to Draft.Tag.PROTEIN,
            ),
        )

        // ------------------------------------------------------------------------------ título
        val starchNames = starches.map { if (it == pasta) "${it.title()} ao molho de tomate" else it.title() }
        val legumeNames = legumes.map { it.title() }
        val cookedNames = if (cooked.size > 2) listOf("legumes") else cooked.map { it.title(sauteed = sauteed(it)) }
        val saladNames = listOfNotNull(
            "vinagrete".takeIf { vinagrete.isNotEmpty() },
            when (raw.size) {
                0 -> null
                1 -> "salada de ${raw[0].prep?.noun?.short ?: raw[0].title()}"
                else -> "salada"
            },
        )
        // Na ordem do prato; quando não cabe tudo no nome, sai primeiro a segunda base.
        val sides = starchNames.take(1).map { it to 0 } + legumeNames.take(1).map { it to 1 } + cookedNames.map { it to 2 } +
            saladNames.map { it to 3 } + starchNames.drop(1).map { it to 0 } + legumeNames.drop(1).map { it to 1 } +
            others.map { it.title() to 4 }
        fun pick(max: Int, from: List<Pair<String, Int>> = sides): List<String> = from.take(max).sortedBy { it.second }.map { it.first }

        fun proteinTitle(part: Part): String {
            val title = if (part.kind == Kind.EGG) part.title(fried = fried.getValue(part)) else part.title()
            return if (part == liver && part == aromaTarget && aroma.any { it.kind == Kind.ONION }) title.removeSuffix(" grelhado") + " acebolado" else title
        }
        fun boardName(part: Part): String = if (part.kind == Kind.EGG) part.title(fried = fried.getValue(part)) else part.prep?.board ?: part.title()

        val title = when {
            board && meats.size >= 2 -> {
                val head = when {
                    meats.all { it.prep?.cook?.dry == true } -> "Tábua de grelhados"
                    meats.any { it.item.group == FoodGroup.PEIXES } -> "Tábua mista"
                    else -> "Tábua de carnes"
                }
                val around = (eggs + tofu).map(::boardName) + pick(MAX_BOARD_SIDES)
                "$head: ${PtBr.list(meats.take(3).map(::boardName))}" + if (around.isEmpty()) "" else ", com ${PtBr.list(around.take(MAX_SIDES))}"
            }
            board -> {
                val names = proteins.map(::boardName)
                if (starches.isEmpty() && legumes.isEmpty()) {
                    "Tábua de ${PtBr.list((names + pick(MAX_SIDES)).take(MAX_SIDES))}"
                } else {
                    "Tábua de ${PtBr.list(names)}, com ${PtBr.list(pick(MAX_BOARD_SIDES))}"
                }
            }
            proteins.isNotEmpty() -> proteinTitle(proteins[0]) + if (sides.isEmpty()) "" else " com ${PtBr.list(pick(MAX_SIDES))}"
            sides.isNotEmpty() -> {
                // Sem proteína, a base dá o nome ao prato.
                val head = sides.minBy { it.second }
                val rest = pick(MAX_SIDES - 1, sides - head)
                head.first + if (rest.isEmpty()) "" else " com ${PtBr.list(rest)}"
            }
            else -> PtBr.list(parts.take(MAX_SIDES).map { it.title() })
        }
        return Recipe(PtBr.capitalize(title), text, steps.total(extra = 10))
    }
}
