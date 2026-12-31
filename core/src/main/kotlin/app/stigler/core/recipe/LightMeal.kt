package app.stigler.core.recipe

/**
 * Refeições leves (café da manhã, lanches, ceia). Aqui há mistura de verdade, nas combinações de
 * sempre: aveia com leite vira mingau, iogurte com fruta vira tigela, leite com fruta que bate
 * bem vira vitamina, pão se recheia. O que não entra em combinação nenhuma é servido ao lado, no
 * seu passo. Ovo continua cozido ou frito.
 */
internal object LightMeal {
    private enum class Wet { MINGAU, BOWL, VITAMINA, DRINK, NONE }

    private const val MAX_WITH = 3

    fun compose(parts: List<Part>): Recipe {
        val bag = Bag(parts)
        val oats = bag.take(Kind.OATS)
        val milks = bag.take(Kind.MILK)
        val powders = bag.take(Kind.MILK_POWDER)
        val yogurts = bag.take(Kind.YOGURT)
        var fruits = bag.take(Kind.FRUIT)
        val juices = bag.take(Kind.JUICE)
        val allBreads = bag.take(Kind.BREAD)
        val breads = allBreads.filter { it.has(Flag.SANDWICH) }
        val bases = allBreads.filter { !it.has(Flag.SANDWICH) } + bag.take(Kind.GRAIN, Kind.TUBER, Kind.POPCORN)
        val eggs = bag.take(Kind.EGG)
        var cheeses = bag.take(Kind.CHEESE)
        var coldCuts = bag.take(Kind.COLD_CUT)
        var canned = bag.take(Kind.CANNED)
        var nutButters = bag.take(Kind.NUT_BUTTER)
        var nuts = bag.take(Kind.NUT)
        var seeds = bag.take(Kind.SEED)
        val fats = Fats(bag.take(Kind.OIL, Kind.SPREAD))
        val hot = bag.take(Kind.MEAT, Kind.TOFU, Kind.LEGUME, Kind.VEG_COOKED)
        val rawVeg = bag.take(Kind.VEG_RAW, Kind.ONION, Kind.HERB)
        var others = bag.rest()

        val blend = fruits.filter { it.has(Flag.BLENDS) }
        val hasMilk = milks.isNotEmpty() || powders.isNotEmpty()
        val wet = when {
            oats.isNotEmpty() && (hasMilk || yogurts.isEmpty()) -> Wet.MINGAU
            yogurts.isNotEmpty() -> Wet.BOWL
            hasMilk && blend.isNotEmpty() -> Wet.VITAMINA
            hasMilk -> Wet.DRINK
            else -> Wet.NONE
        }
        val sandwich = breads.isNotEmpty()
        val popcorn = bases.firstOrNull { it.kind == Kind.POPCORN }

        // A gordura da refeição, na ordem de quem mais precisa dela.
        val grants = HashMap<Part, Fats.Grant>()
        for (egg in eggs) if (Eggs.alwaysFried(egg)) fats.request(FatUse.EGG)?.let { grants[egg] = it }
        for (item in hot) if (item.prep?.cook?.usesFat == true) fats.request(FatUse.PAN)?.let { grants[item] = it }
        // No lanche, a gordura que houver frita o ovo antes de ir para o pão: pão com ovo frito.
        for (egg in eggs) if (!Eggs.alwaysFried(egg)) fats.request(FatUse.EGG)?.let { grants[egg] = it }
        val fried = eggs.associateWith { Eggs.alwaysFried(it) || it in grants }
        val breadGrant = if (sandwich) fats.request(FatUse.SPREAD) else null
        val baseGrant = bases.firstOrNull()?.let { fats.request(FatUse.SPREAD) }
        val mingauGrant = if (wet == Wet.MINGAU) fats.request(FatUse.SPREAD) else null
        val toppingHost = wet == Wet.MINGAU || wet == Wet.BOWL
        val nutGrant = if (nuts.isNotEmpty() && !toppingHost && popcorn == null) fats.request(FatUse.SPREAD) else null

        val steps = Steps()
        val drafts = ArrayList<Draft>()
        fun add(tag: Draft.Tag, clauses: List<String>) {
            if (clauses.isNotEmpty()) drafts += Draft(tag, clauses)
        }
        fun all(list: List<Part>) = PtBr.list(list.map { it.full })

        // ------------------------------------------------------------- o que vai ao fogo primeiro
        val baseClauses = ArrayList<String>()
        for (base in bases.sortedByDescending { it.prep?.cook?.minutes ?: 0 }) {
            baseClauses += base.prep?.cook?.let { steps.cook(base, it, fats, null) } ?: "Separe ${base.full}"
        }
        if (baseGrant != null) baseClauses += "derreta ${fats.phrase(baseGrant, FatForm.OBJECT)} por cima"
        var inPopcorn = emptyList<Part>()
        if (popcorn != null && (seeds.isNotEmpty() || nuts.isNotEmpty())) {
            inPopcorn = nuts + seeds
            baseClauses += "misture ${all(inPopcorn)} ${popcorn.toRef}"
            nuts = emptyList()
            seeds = emptyList()
        }
        add(Draft.Tag.BASE, baseClauses)

        add(Draft.Tag.PROTEIN, hot.sortedByDescending { it.prep?.cook?.minutes ?: 0 }.map { steps.cook(it, it.prep!!.cook!!, fats, grants[it]) })
        if (!sandwich) {
            add(Draft.Tag.PROTEIN, canned.map { steps.cook(it, it.prep!!.cook!!, fats, null) })
        }
        add(Draft.Tag.PROTEIN, eggs.map { steps.cook(it, Eggs.cook(fried.getValue(it)), fats, grants[it]) })

        // ------------------------------------------------------- mingau, tigela, vitamina ou copo
        val titleInner = ArrayList<String>()
        val toppingNames = ArrayList<String>()
        var head: String? = null
        var drinkName: String? = null
        var looseYogurts = emptyList<Part>()
        when (wet) {
            Wet.MINGAU -> {
                val liquids = milks + powders
                val liquid = when {
                    liquids.isEmpty() -> "com água"
                    milks.isEmpty() -> "com ${all(powders)} e água"
                    milks.sumOf { it.grams } < 3 * oats.sumOf { it.grams } -> "com ${all(liquids)} e um pouco de água"
                    else -> "com ${all(liquids)}"
                }
                steps.times += 5
                val clauses = arrayListOf("Leve ao fogo ${all(oats)} $liquid e cozinhe, mexendo, por cerca de 5 min, até engrossar")
                if (mingauGrant != null) clauses += "misture ${fats.phrase(mingauGrant, FatForm.OBJECT)}"
                add(Draft.Tag.WET, clauses)
                if (blend.isNotEmpty()) add(Draft.Tag.WET, listOf("Junte ${all(blend)} em pedaços"))
                head = "mingau de aveia"
                titleInner += blend.map { it.title() }
                fruits = fruits - blend.toSet()
                looseYogurts = yogurts
            }
            Wet.BOWL -> {
                val mix = oats + if (milks.isEmpty()) powders else emptyList()
                val clauses = arrayListOf("Coloque ${all(yogurts)} numa tigela" + if (mix.isEmpty()) "" else " e misture ${all(mix)}")
                if (fruits.isNotEmpty()) clauses += "junte ${all(fruits)} em pedaços"
                add(Draft.Tag.WET, clauses)
                head = yogurts[0].prep!!.noun.short
                titleInner += fruits.map { it.title() } + oats.map { it.title() }
                fruits = emptyList()
                if (milks.isNotEmpty()) {
                    add(Draft.Tag.WET, listOf(drink(milks, powders)))
                    drinkName = "copo de leite"
                }
            }
            Wet.VITAMINA -> {
                val spreadable = if (sandwich) emptyList() else nutButters
                val inside = milks + powders + blend + seeds + spreadable
                val water = if (milks.isEmpty()) " com um copo de água" else ""
                add(Draft.Tag.WET, listOf("Bata no liquidificador ${all(inside)}$water por cerca de 1 min"))
                head = "vitamina de ${PtBr.list(blend.map { it.title() })}"
                fruits = fruits - blend.toSet()
                seeds = emptyList()
                if (!sandwich) nutButters = emptyList()
            }
            Wet.DRINK -> {
                // O copo entra depois, perto do fim: primeiro o que se come.
                drinkName = "copo de leite"
            }
            Wet.NONE -> Unit
        }
        if (toppingHost) {
            val toppings = nuts + seeds + if (sandwich) emptyList() else nutButters
            if (toppings.isNotEmpty()) add(Draft.Tag.TOPPING, listOf("Finalize com ${all(toppings)} por cima"))
            toppingNames += toppings.map { it.title() }
            nuts = emptyList()
            seeds = emptyList()
            if (!sandwich) nutButters = emptyList()
        }

        // --------------------------------------------------------------------------- pão recheado
        var sandwichTitle: String? = null
        if (sandwich) {
            val first = breads[0]
            val open = first.prep?.cook?.let { steps.cook(first, it, fats, null) } ?: "Abra ${all(breads)}"
            val spread = listOfNotNull(breadGrant?.let { fats.phrase(it, FatForm.OBJECT) }) + (cheeses.filter { it.has(Flag.CREAMY) } + nutButters).map { it.full }
            val filling = (cheeses.filter { !it.has(Flag.CREAMY) } + coldCuts + canned).map { it.full } + eggs.map { it.ref }
            val actions = listOfNotNull(
                open,
                "passe ${PtBr.list(spread)}".takeIf { spread.isNotEmpty() },
                "recheie com ${PtBr.list(filling)}".takeIf { filling.isNotEmpty() },
            )
            add(Draft.Tag.SANDWICH, listOf(PtBr.list(actions)))
            if (first.prep?.cook != null && breads.size > 1) others = breads.drop(1) + others
            val inside = eggs.map { it.title(fried = fried.getValue(it)) } + (cheeses + coldCuts + canned + nutButters).map { it.title() }
            sandwichTitle = first.prep!!.noun.name
            titleInner.addAll(0, inside.ifEmpty { listOfNotNull(breadGrant?.fat?.title()) })
            cheeses = emptyList()
            coldCuts = emptyList()
            canned = emptyList()
            nutButters = emptyList()
        }

        // ------------------------------------------------------------------- fruta e o que sobrou
        val fruitClauses = fruits.map { it.prep!!.fruit!!.replace("{x}", it.full) }.toMutableList()
        if (nutGrant != null) {
            steps.times += 2
            add(Draft.Tag.TOPPING, listOf("Aqueça ${all(nuts)} ${fats.phrase(nutGrant, FatForm.EM)} por cerca de 2 min, mexendo"))
        }
        add(Draft.Tag.FRUIT, fruitClauses)
        if (fruits.isNotEmpty()) {
            val fruit = if (fruits.size == 1) fruits[0].ref else "as frutas"
            val withNuts = nuts.isNotEmpty() && nutGrant == null
            when {
                withNuts && seeds.isNotEmpty() -> add(Draft.Tag.TOPPING, listOf("Sirva $fruit com ${all(nuts)}", "polvilhe ${all(seeds)} por cima"))
                withNuts -> add(Draft.Tag.TOPPING, listOf("Sirva $fruit com ${all(nuts)}"))
                seeds.isNotEmpty() -> add(Draft.Tag.TOPPING, listOf("Polvilhe ${all(seeds)} sobre $fruit"))
            }
        }
        val names = ArrayList<String>()
        names += bases.map { it.title() } + inPopcorn.map { it.title() }
        names += hot.map { it.title() }
        names += canned.map { it.title() }
        if (!sandwich) names += eggs.map { it.title(fried = fried.getValue(it)) }
        names += fruits.map { it.title() }
        names += (cheeses + coldCuts).map { it.title() }
        names += toppingNames + (nuts + seeds + nutButters).map { it.title() }
        names += rawVeg.map { it.title() }
        val looseNuts = if (fruits.isEmpty() && nutGrant == null) nuts else emptyList()
        var looseSeeds = if (fruits.isEmpty()) seeds else emptyList()

        if (wet == Wet.DRINK) {
            val clause = drink(milks, powders)
            if (looseSeeds.isNotEmpty()) {
                add(Draft.Tag.WET, listOf(clause, "misture ${all(looseSeeds)}"))
                looseSeeds = emptyList()
            } else {
                add(Draft.Tag.WET, listOf(clause))
            }
        }

        val finish = ArrayList<String>()
        if (rawVeg.isNotEmpty()) finish += "Pique ${all(rawVeg)} para acompanhar"
        val beside = cheeses + coldCuts
        if (beside.isNotEmpty()) finish += "Sirva ${all(beside)} em fatias, ao lado"
        if (juices.isNotEmpty()) finish += "Sirva com ${all(juices)}"
        // Manteiga ou margarina sem uso derrete sobre o que está quente; sem nada quente, vai ao lado.
        var spare = fats.unused()
        val warm = hot.firstOrNull() ?: bases.firstOrNull { it.prep?.cook != null }
        if (spare.isNotEmpty() && warm != null) {
            finish += (if (spare.all { it.kind == Kind.SPREAD }) "Derreta " else "Regue ") + all(spare) + " sobre ${warm.ref}"
            spare = emptyList()
        }
        val crunchy = looseNuts + looseSeeds + nutButters
        val rest = looseYogurts + others
        val first = drafts.isEmpty() && finish.isEmpty()
        if (crunchy.isNotEmpty()) finish += (if (first) "Sirva " else "Sirva com ") + all(crunchy)
        if (rest.isNotEmpty()) finish += (if (first && crunchy.isEmpty()) "Sirva " else "Sirva também ") + all(rest)
        // Gordura sem pão, sem panela e sem nada quente: melhor dizer que não tem par do que mandar servir.
        if (spare.isNotEmpty()) finish += Fats.nowhere(spare)
        add(Draft.Tag.FINISH, finish)

        val text = fit(
            drafts,
            listOf(
                Draft.Tag.PROTEIN to Draft.Tag.PROTEIN,
                Draft.Tag.FRUIT to Draft.Tag.FINISH,
                Draft.Tag.BASE to Draft.Tag.PROTEIN,
            ),
        )

        // ------------------------------------------------------------------------------ título
        names += listOfNotNull(drinkName)
        names += juices.map { it.title() }
        names += (looseYogurts + others).map { it.title() }
        val title = when {
            sandwichTitle != null -> withList(listOf(sandwichTitle, breads[0].prep!!.noun.short), titleInner + listOfNotNull(head) + names)
            head != null -> withList(listOf(head), titleInner + names)
            names.isNotEmpty() -> withList(listOf(names[0]), names.drop(1))
            else -> titles((MAX_WITH downTo 1).map { n -> PtBr.list(parts.take(n).map { it.title() }) })
        }
        return Recipe(fitTitle(title), text, steps.total(extra = 5), fitTitle(title, MAX_SHORT_TITLE))
    }

    /** "Pão com ovo frito e queijo": até [MAX_WITH] nomes depois do "com", ou menos se não couber. */
    private fun withList(heads: List<String>, rest: List<String>): List<String> {
        val names = rest.distinct()
        return titles(
            (minOf(MAX_WITH, names.size) downTo 0).flatMap { n -> heads.map { head -> if (n == 0) head else "$head com ${PtBr.list(names.take(n))}" } },
        )
    }

    /** Leite para beber: o leite em pó é dissolvido no leite da refeição, ou em água se não houver. */
    private fun drink(milks: List<Part>, powders: List<Part>): String {
        val milk = PtBr.list(milks.map { it.full })
        val powder = PtBr.list(powders.map { it.full })
        return when {
            powders.isEmpty() -> "Sirva $milk gelado ou morno"
            milks.isEmpty() -> "Dissolva $powder em um copo de água"
            // Pouco leite para muito pó: completa com água.
            milks.sumOf { it.grams } < 7 * powders.sumOf { it.grams } -> "Dissolva $powder n$milk e complete com água a gosto"
            else -> "Dissolva $powder n$milk"
        }
    }
}
