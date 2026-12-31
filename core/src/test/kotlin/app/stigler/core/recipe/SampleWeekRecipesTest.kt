package app.stigler.core.recipe

import app.stigler.core.profile.Goal
import app.stigler.core.profile.MenuStyle
import app.stigler.core.profile.Profile
import app.stigler.core.profile.Sex
import java.time.LocalDate
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test

/**
 * Semanas inteiras geradas como o app gera, com a receita de cada refeição. O teste imprime
 * tudo (para ler como soa) e cobra o que vale para qualquer refeição: tem título que cabe em duas linhas, tem de um a
 * seis passos, usa todos os alimentos com a quantidade e nunca manda fazer omelete.
 */
class SampleWeekRecipesTest {
    // Perfis fictícios. Uma semana inteira no padrão e três dias em dois estilos bem diferentes,
    // para o teste não ficar lento demais (cada dia é uma rodada do solver).
    private val profiles = listOf(
        Profile() to 7,
        Profile(82.0, 178.0, LocalDate.of(1992, 5, 1), Sex.MALE, Goal.LOSE_FAT, 3, menuStyle = MenuStyle.MORE_MEAT) to 3,
        Profile(60.0, 165.0, LocalDate.of(1996, 5, 1), Sex.FEMALE, Goal.MAINTAIN, 2, menuStyle = MenuStyle.LOW_CARB) to 3,
    )

    @Test
    fun `toda refeicao da semana vira receita`() {
        var meals = 0
        val titles = ArrayList<String>()
        for ((profile, days) in profiles) {
            println("=== ${profile.menuStyle} ${profile.goal}")
            val week = SampleWeek.generate(profile, days)
            assertTrue(week.isNotEmpty(), "nenhum dia fechou para ${profile.menuStyle}")
            week.forEachIndexed { day, items ->
                for ((meal, list) in items.groupBy { it.meal }) {
                    val recipe = assertNotNull(RecipeBuilder.build(meal, list.map { RecipeItem.of(SampleWeek.foods.getValue(it.foodId), it.grams) }))
                    println("Dia ${day + 1}, ${meal.name}: " + list.joinToString(", ") { "${it.foodId} ${it.grams.toInt()} g" })
                    println("  ${recipe.title} (${recipe.time})")
                    recipe.steps.forEachIndexed { n, step -> println("  ${n + 1}. $step") }

                    val where = "dia ${day + 1}, ${meal.name}: ${recipe.title}"
                    val text = recipe.steps.joinToString(" ")
                    assertTrue(recipe.title.isNotBlank(), where)
                    assertTrue(recipe.title.length <= MAX_TITLE, "$where: título com ${recipe.title.length} letras")
                    assertTrue(recipe.shortTitle.length <= MAX_SHORT_TITLE, "$where: título curto ${recipe.shortTitle}")
                    titles += "${profile.menuStyle} dia ${day + 1} ${meal.label}: ${recipe.title}"
                    assertTrue(recipe.steps.size in 1..6, "$where tem ${recipe.steps.size} passos")
                    assertTrue(recipe.steps.all { it.endsWith(".") && it.first().isUpperCase() }, where)
                    for (item in list) assertTrue("${item.grams.toInt()} g" in text, "$where não usa ${item.foodId}")
                    assertTrue(listOf("omelete", "mexid", "null", "{").none { it in (recipe.title + text).lowercase() }, where)
                    meals++
                }
            }
        }
        println("=== TÍTULOS")
        titles.forEach(::println)
        assertTrue(meals >= 30, "poucas refeições geradas: $meals")
    }
}
