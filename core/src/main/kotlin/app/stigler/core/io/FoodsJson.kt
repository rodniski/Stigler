package app.stigler.core.io

import app.stigler.core.model.Allergen
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.FoodSource
import app.stigler.core.model.Meal
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.NutrientConstraint
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Alimentos e metas de um arquivo. */
data class FoodsFile(val foods: List<Food>, val targets: List<NutrientConstraint>, val example: Boolean)

/**
 * Formato `stigler.alimentos` (ver docs/formatos.md). O preço pode vir como `preco_porcao` ou
 * como `preco_kg` (a porção é calculada por `porcao_g`); se vierem os dois, vale `preco_porcao`.
 * `grupo`, `alergenicos`, `preco_estimado`, `rendimento` e `fonte` são opcionais. `refeicoes`
 * guarda o que o arquivo diz; quem só nomeia `almoco`, `lanche` e `jantar` ganha café, lanche da
 * manhã e ceia pela regra de `MealFit`, na hora de dividir o dia.
 */
object FoodsJson {
    private const val FORMAT = "stigler.alimentos"
    private const val VERSION = 1

    fun decode(text: String): ImportResult<FoodsFile> = decodeDocument(text, FORMAT, VERSION) { root, warnings ->
        val example = root.optBoolean("exemplo") ?: false
        FoodsFile(readFoods(root, example, warnings), readTargets(root, warnings), example)
    }

    fun encode(file: FoodsFile): String = write(
        buildJsonObject {
            put("formato", FORMAT)
            put("versao", VERSION)
            put("exemplo", file.example)
            putFoods(file.foods, file.example)
            putTargets(file.targets)
        },
    )

    internal fun mealKey(meal: Meal): String = meal.name.lowercase()

    /** Outras formas de escrever uma refeição, além do nome da constante em minúsculas. */
    private val mealAliases = mapOf(
        "cafe_da_manha" to Meal.CAFE,
        "lanche_da_manha" to Meal.LANCHE_MANHA,
        "lanche_tarde" to Meal.LANCHE,
        "lanche_da_tarde" to Meal.LANCHE,
    )

    /** Aceita acento, maiúscula e espaço no lugar de `_` ("Café da manhã" vale `cafe`). */
    internal fun readMeal(node: Node, key: String, text: String): Meal {
        val plain = text.trim().lowercase()
            .replace('ç', 'c').replace('é', 'e').replace('ã', 'a')
            .replace(' ', '_').replace('-', '_')
        return Meal.entries.firstOrNull { mealKey(it) == plain } ?: mealAliases[plain]
            ?: node.bad(key, "refeição desconhecida \"$text\" (use ${Meal.entries.joinToString(", ") { mealKey(it) }})")
    }

    internal fun readFoods(root: Node, example: Boolean, warnings: Warnings): List<Food> {
        val ids = HashSet<String>()
        return root.objects("alimentos", "alimento").map { node ->
            val id = node.string("id")
            if (!ids.add(id)) node.bad("id", "repetido; cada alimento precisa de um id próprio")
            val name = node.string("nome")
            val grams = node.positive("porcao_g")

            val perPortion = node.optNumber("preco_porcao")
            val perKilo = node.optNumber("preco_kg")
            if (perPortion != null && perKilo != null) {
                warnings.add("${node.where}: há preco_porcao e preco_kg; foi usado preco_porcao.")
            }
            val price = perPortion ?: perKilo?.let { it * grams / 1000.0 }
            if (price == null) warnings.add("${node.where}: sem preço, fica fora do gerador de cardápio.")

            val meals = node.optStrings("refeicoes")?.map { readMeal(node, "refeicoes", it) }?.toSet()
            if (meals != null && meals.isEmpty()) {
                warnings.add("${node.where}: lista de refeições vazia, o alimento não entra no cardápio.")
            }

            val values = node.optObject("nutrientes")
            val nutrients = values?.keys.orEmpty().associate { key ->
                val nutrient = NutrientId(key)
                if (Nutrients.find(nutrient) == null) {
                    warnings.add("${node.where}: nutriente desconhecido \"$key\" (confira a grafia).")
                }
                nutrient to values!!.optNumber(key)
            }

            Food(
                id = id,
                name = name,
                shortName = node.optString("nome_curto") ?: name,
                portionGrams = grams,
                pricePerPortion = price,
                nutrients = nutrients,
                meals = meals ?: Meal.entries.toSet(),
                maxPortionsPerDay = node.optNumber("max_porcoes_dia"),
                example = node.optBoolean("exemplo") ?: example,
                group = readGroup(node, warnings),
                allergens = readAllergens(node, warnings),
                priceEstimated = node.optBoolean("preco_estimado") ?: false,
                yieldFactor = node.optNumber("rendimento")?.also {
                    if (it <= 0) node.bad("rendimento", "deve ser maior que zero")
                },
                source = node.optObject("fonte")?.let { source ->
                    FoodSource(
                        name = source.string("nome"),
                        itemId = source.optString("id"),
                        license = source.string("licenca"),
                        url = source.optString("url"),
                    )
                },
            )
        }
    }

    internal fun groupKey(group: FoodGroup): String = group.name.lowercase()

    internal fun allergenKey(allergen: Allergen): String = allergen.name.lowercase()

    /** Grupo desconhecido vira aviso: um arquivo de versão mais nova do app ainda é lido. */
    private fun readGroup(node: Node, warnings: Warnings): FoodGroup? {
        val text = node.optString("grupo") ?: return null
        val group = FoodGroup.entries.firstOrNull { groupKey(it) == text.trim().lowercase() }
        if (group == null) warnings.add("${node.where}: grupo desconhecido \"$text\", ignorado.")
        return group
    }

    private fun readAllergens(node: Node, warnings: Warnings): Set<Allergen> =
        node.optStrings("alergenicos").orEmpty().mapNotNull { text ->
            val allergen = Allergen.entries.firstOrNull { allergenKey(it) == text.trim().lowercase() }
            if (allergen == null) warnings.add("${node.where}: alergênico desconhecido \"$text\", ignorado.")
            allergen
        }.toSet()

    internal fun readTargets(root: Node, warnings: Warnings): List<NutrientConstraint> {
        val seen = HashSet<String>()
        return root.objects("metas", "meta").map { node ->
            val key = node.string("nutriente")
            if (!seen.add(key)) node.bad("nutriente", "há duas metas para \"$key\"")
            val min = node.optNumber("min")
            val max = node.optNumber("max")
            if (min != null && max != null && min > max) node.bad("min", "é maior que o max de \"$key\"")
            if (min == null && max == null) warnings.add("Meta de \"$key\" sem min nem max.")
            NutrientConstraint(NutrientId(key), min, max)
        }
    }

    internal fun JsonObjectBuilder.putFoods(foods: List<Food>, fileExample: Boolean) {
        putJsonArray("alimentos") {
            foods.forEach { add(food(it, fileExample)) }
        }
    }

    private fun food(food: Food, fileExample: Boolean): JsonObject = buildJsonObject {
        put("id", food.id)
        put("nome", food.name)
        if (food.shortName != food.name) put("nome_curto", food.shortName)
        food.group?.let { put("grupo", groupKey(it)) }
        if (food.allergens.isNotEmpty()) {
            putJsonArray("alergenicos") {
                Allergen.entries.filter { it in food.allergens }.forEach { add(allergenKey(it)) }
            }
        }
        put("porcao_g", food.portionGrams)
        put("preco_porcao", food.pricePerPortion)
        if (food.priceEstimated) put("preco_estimado", true)
        food.yieldFactor?.let { put("rendimento", it) }
        putJsonArray("refeicoes") {
            Meal.entries.filter { it in food.meals }.forEach { add(mealKey(it)) }
        }
        food.maxPortionsPerDay?.let { put("max_porcoes_dia", it) }
        if (food.example != fileExample) put("exemplo", food.example)
        putJsonObject("nutrientes") {
            food.nutrients.forEach { (id, value) ->
                put(id.value, value?.let { JsonPrimitive(it) } ?: JsonNull)
            }
        }
        food.source?.let { source ->
            putJsonObject("fonte") {
                put("nome", source.name)
                source.itemId?.let { put("id", it) }
                put("licenca", source.license)
                source.url?.let { put("url", it) }
            }
        }
    }

    internal fun JsonObjectBuilder.putTargets(targets: List<NutrientConstraint>) {
        putJsonArray("metas") {
            targets.forEach { target ->
                addJsonObject {
                    put("nutriente", target.nutrient.value)
                    target.min?.let { put("min", it) }
                    target.max?.let { put("max", it) }
                }
            }
        }
    }
}
