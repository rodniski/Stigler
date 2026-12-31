package app.stigler.core.recipe

/**
 * Ovo é cozido ou frito, nunca omelete nem mexido: é como o dono do app come.
 *
 * "Ovo frito" nos dados é sempre frito, e pede gordura junto com as carnes. Os outros (cozido, ou
 * sem preparo no nome) pedem por último: são fritos quando sobra gordura na refeição, que assim
 * não fica sem destino, e cozidos quando não sobra.
 */
internal object Eggs {
    private val fry = Cook("Frite {x} {g} por cerca de 3 min", 3, noFat = "em frigideira antiaderente")
    private val boil = Cook("Cozinhe {x} em água fervente por cerca de 10 min e descasque", 10)

    fun alwaysFried(part: Part): Boolean = part.has(Flag.EGG_FRIED)

    fun cook(fried: Boolean): Cook = if (fried) fry else boil
}

/** Tamanho máximo de um título de prato: cabe em duas linhas no painel da refeição. */
internal const val MAX_TITLE = 50

/** Tamanho máximo do título curto, para lugares estreitos como o widget. */
internal const val MAX_SHORT_TITLE = 36

/** Os títulos possíveis de um prato, do mais completo para o mais enxuto. */
internal fun titles(candidates: List<String>): List<String> = candidates.distinct()

/** O primeiro título que cabe em [max]; se nenhum couber, o mais curto. */
internal fun fitTitle(candidates: List<String>, max: Int = MAX_TITLE): String =
    PtBr.capitalize(candidates.firstOrNull { it.length <= max } ?: candidates.minBy { it.length })

/** Um acompanhamento no título: nome completo ("brócolis refogado"), nome curto e peso. */
internal class Side(val name: String, val short: String, val grams: Int, val order: Int)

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
    /** Proteína abaixo disso (pronta) é complemento: ganha passo, mas não nome nem tábua. */
    private const val MAIN_PROTEIN_GRAMS = 40.0
    private const val MAX_NAMED = 2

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
        val grants = HashMap<Part, Fats.Grant>()
        val hasSalad = vinagrete.isNotEmpty() || raw.isNotEmpty()
        // Azeite vai primeiro para a salada; óleo e manteiga, primeiro para a frigideira.
        val oliveGrant = if (hasSalad) fats.request(FatUse.SALAD_OLIVE) else null
        for (protein in proteins) {
            val wantsFat = if (protein.kind == Kind.EGG) Eggs.alwaysFried(protein) else protein.prep?.cook?.usesFat == true
            if (wantsFat) fats.request(if (protein.kind == Kind.EGG) FatUse.EGG else FatUse.PAN)?.let { grants[protein] = it }
        }
        val aromaGrant = if (aromaTarget != null && !samePan) fats.request(FatUse.AROMA) else null
        val saladGrant = oliveGrant ?: if (hasSalad) fats.request(FatUse.SALAD) else null
        for (veg in cooked) {
            if (veg.prep?.saute != null || veg.prep?.cook?.usesFat == true) fats.request(FatUse.VEG)?.let { grants[veg] = it }
        }
        val starchGrant = if (starches.isNotEmpty()) fats.request(FatUse.SPREAD) else null
        // Ovo cozido só vai para a frigideira se ainda sobrou gordura depois de tudo isso.
        for (egg in eggs) if (!Eggs.alwaysFried(egg)) fats.request(FatUse.EGG)?.let { grants[egg] = it }
        val fried = eggs.associateWith { Eggs.alwaysFried(it) || it in grants }
        fun cookOf(part: Part): Cook? = if (part.kind == Kind.EGG) Eggs.cook(fried.getValue(part)) else part.prep?.cook
        val inOrder = proteins.sortedByDescending { cookOf(it)?.minutes ?: -1 }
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

        // Quem dá nome ao prato: as proteínas de verdade, da maior para a menor. Um punhado de
        // miúdos ao lado de arroz e feijão não faz do prato uma tábua.
        val hasBase = starches.isNotEmpty() || legumes.isNotEmpty()
        val mainProteins = proteins.filter { it.grams >= MAIN_PROTEIN_GRAMS }.sortedByDescending { it.grams }
            .ifEmpty { if (hasBase || cooked.isNotEmpty() || hasSalad) emptyList() else proteins.sortedByDescending { it.grams }.take(1) }
        val board = mainProteins.size >= 2 || (mainProteins.size == 1 && !hasBase)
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
        // Manteiga ou margarina que ninguém usou vai derreter sobre algo quente, ou no pão.
        val spreads = unusedFats.filter { it.kind == Kind.SPREAD }
        val hotSpot = cooked.firstOrNull() ?: legumes.firstOrNull() ?: proteins.firstOrNull { cookOf(it) != null }
        val loose = when {
            spreads.isEmpty() -> emptyList()
            hotSpot != null -> emptyList<Part>().also { finish += "derreta ${PtBr.list(spreads.map { it.full })} sobre ${hotSpot.ref}" }
            breads.isNotEmpty() -> emptyList<Part>().also { finish += "passe ${PtBr.list(spreads.map { it.full })} n${breads.first().ref}" }
            else -> spreads
        }
        val with = breads + drinks
        if (with.isNotEmpty()) finish += "sirva com ${PtBr.list(with.map { it.full })}"
        if (others.isNotEmpty()) finish += "sirva também ${PtBr.list(others.map { it.full })}"
        add(Draft.Tag.FINISH, finish)
        if (loose.isNotEmpty()) add(Draft.Tag.FINISH, listOf(Fats.nowhere(loose)))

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
        // No máximo duas proteínas e dois acompanhamentos, os de mais peso. O resto fica nos passos.
        val sides = ArrayList<Side>()
        for (starch in starches) {
            val short = starch.prep?.noun?.short ?: starch.title()
            sides += Side(if (starch == pasta) "${starch.title()} ao molho de tomate" else starch.title(), short, starch.grams, 0)
        }
        for (legume in legumes) sides += Side(legume.title(), legume.prep?.noun?.short ?: legume.title(), legume.grams, 1)
        for (veg in cooked) sides += Side(veg.title(sauteed = sauteed(veg)), veg.title(), veg.grams, 2)
        if (vinagrete.isNotEmpty()) sides += Side("vinagrete", "vinagrete", vinagrete.sumOf { it.grams }, 3)
        if (raw.isNotEmpty()) {
            val name = if (raw.size == 1) "salada de ${raw[0].prep?.noun?.short ?: raw[0].title()}" else "salada"
            sides += Side(name, "salada", raw.sumOf { it.grams }, 3)
        }
        for (other in others) sides += Side(other.title(), other.title(), other.grams, 4)

        // Os de mais peso, mas um de cada tipo antes de repetir: "macarrão e feijão", não "macarrão e arroz".
        fun pick(max: Int, from: List<Side> = sides): List<Side> {
            val byWeight = from.sortedByDescending { it.grams }
            val varied = byWeight.distinctBy { it.order }
            return (varied + (byWeight - varied.toSet())).take(max).sortedBy { it.order }
        }
        fun full(list: List<Side>) = list.map { it.name }
        fun short(list: List<Side>) = list.map { it.short }

        fun proteinTitle(part: Part): String {
            val title = if (part.kind == Kind.EGG) part.title(fried = fried.getValue(part)) else part.title()
            return if (part == liver && part == aromaTarget && aroma.any { it.kind == Kind.ONION }) title.removeSuffix(" grelhado") + " acebolado" else title
        }
        fun boardName(part: Part): String = if (part.kind == Kind.EGG) part.title(fried = fried.getValue(part)) else part.prep?.board ?: part.title()
        fun with(head: String, names: List<String>, glue: String = " com ") = if (names.isEmpty()) head else head + glue + PtBr.list(names)

        // As duas de mais peso; no nome, carne e peixe vêm antes de ovo e tofu.
        val named = mainProteins.take(MAX_NAMED).sortedBy { if (it.kind == Kind.EGG || it.kind == Kind.TOFU) 1 else 0 }
        val two = pick(MAX_NAMED)
        val one = pick(1)
        val title = when {
            board && named.size >= 2 -> {
                val names = PtBr.list(named.map(::boardName))
                // "Grelhados" só quando as duas passam mesmo pela grelha ou pela frigideira.
                val grilled = named.all { it.kind != Kind.EGG && cookOf(it)?.grilled == true }
                val plain = "Tábua de $names"
                val grill = "Tábua de grelhados: $names"
                // Sem arroz nem feijão, o que acompanha entra na mesma lista: "coração, ovos e repolho".
                fun all(list: List<String>) = if (hasBase) with(plain, list, ", com ") else "Tábua de ${PtBr.list(named.map(::boardName) + list)}"
                titles(
                    (if (grilled) listOf(with(grill, full(two), ", com "), with(grill, short(two), ", com "), with(grill, full(one), ", com ")) else emptyList()) +
                        listOf(all(full(two)), all(short(two)), all(full(one)), all(short(one))) +
                        listOfNotNull(grill.takeIf { grilled }, plain, "Tábua de ${boardName(named[0])}"),
                )
            }
            board -> {
                // Uma proteína sem arroz nem feijão: ela e o que a acompanha, tudo na tábua.
                val head = boardName(named[0])
                titles(listOf(two, one, emptyList()).flatMap { listOf(full(it), short(it)) }.map { "Tábua de ${PtBr.list(listOf(head) + it)}" })
            }
            named.isNotEmpty() -> {
                val head = proteinTitle(named[0])
                titles(listOf(with(head, full(two)), with(head, short(two)), with(head, full(one)), with(head, short(one)), with(boardName(named[0]), short(one)), head))
            }
            sides.isNotEmpty() -> {
                // Sem proteína que dê nome, a base dá: arroz, massa ou feijão, e o que vai com ela.
                val head = sides.minBy { it.order }
                val rest = sides - head
                titles(
                    listOf(pick(MAX_NAMED, rest), pick(1, rest), emptyList()).flatMap { listOf(with(head.name, full(it)), with(head.short, short(it))) },
                )
            }
            else -> titles(listOf(2, 1).map { n -> PtBr.list(parts.sortedByDescending { it.grams }.take(n).map { it.title() }) })
        }
        return Recipe(fitTitle(title), text, steps.total(extra = 10), fitTitle(title, MAX_SHORT_TITLE))
    }
}
