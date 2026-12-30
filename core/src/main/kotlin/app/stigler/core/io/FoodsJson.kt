package app.stigler.core.io

import app.stigler.core.model.Food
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

    internal fun readMeal(node: Node, key: String, text: String): Meal {
        val plain = text.lowercase().replace('ç', 'c')
        return Meal.entries.firstOrNull { mealKey(it) == plain }
            ?: node.bad(key, "refeição desconhecida \"$text\" (use almoco, lanche ou jantar)")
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
            )
        }
    }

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
        put("porcao_g", food.portionGrams)
        put("preco_porcao", food.pricePerPortion)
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
