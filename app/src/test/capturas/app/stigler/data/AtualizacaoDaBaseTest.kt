package app.stigler.data

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.stigler.core.foods.FoodBase
import app.stigler.core.io.Backup
import app.stigler.core.io.BackupJson
import app.stigler.core.io.BackupMenuItem
import app.stigler.core.io.BackupProfile
import app.stigler.core.io.ImportResult
import app.stigler.core.menu.DayProgress
import app.stigler.core.model.Food
import app.stigler.core.model.Meal
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.Goal
import app.stigler.core.profile.Profile
import app.stigler.core.profile.Sex
import app.stigler.core.profile.TargetCalculator
import app.stigler.core.solver.NutrientConstraint
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Um aparelho com o app de antes das vitaminas e minerais novos (onze nutrientes por alimento, onze
 * metas) abre a versão nova: os alimentos da base ganham os nutrientes, as metas que faltam entram,
 * e nada do que é da pessoa muda. Banco em memória e dados fictícios. Roda só com -Pcapturas, que é
 * quando o Robolectric está no build.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AtualizacaoDaBaseTest {

    private val today = LocalDate.of(2026, 12, 30)
    private val base = FoodBase.load()

    private val oldNutrients = listOf(
        Nutrients.ENERGY, Nutrients.PROTEIN, Nutrients.CARBS, Nutrients.FAT, Nutrients.FIBER, Nutrients.CALCIUM,
        Nutrients.IRON, Nutrients.VITAMIN_C, Nutrients.SODIUM, Nutrients.ZINC, Nutrients.VITAMIN_K,
    ).map { it.id }

    private fun old(food: Food): Food = food.copy(nutrients = oldNutrients.associateWith { food.nutrients[it] })

    private val ownFood = Food("meu_bolo", "Meu bolo", portionGrams = 50.0, pricePerPortion = 1.0, nutrients = mapOf(Nutrients.ENERGY.id to 150.0))

    // Perfil fictício.
    private val profile = BackupProfile(82.0, 178.0, "1992-05-01", Sex.MALE, Goal.MAINTAIN, 3, emptySet(), emptySet(), done = true)
    private val plan = TargetCalculator.calculate(Profile(82.0, 178.0, LocalDate.of(1992, 5, 1), Sex.MALE, Goal.MAINTAIN, 3), today)

    /** O aparelho como estava: base antiga com um preço informado, um banido, um alimento próprio. */
    private val before = Backup(
        exportedAt = "2026-12-29T12:00:00Z",
        appVersion = "antiga",
        foods = base.map { food ->
            if (food.id == "arroz_branco_cozido") old(food).copy(pricePerPortion = 9.99, priceEstimated = false) else old(food)
        } + ownFood,
        targets = oldNutrients.map { id ->
            if (id == Nutrients.PROTEIN.id) NutrientConstraint(id, min = 111.0, max = 222.0) else plan.targets.single { it.nutrient == id }
        },
        banned = setOf("figado_bovino_na_frigideira"),
        routine = null,
        menu = listOf(
            BackupMenuItem(today.toString(), "arroz_branco_cozido", Meal.ALMOCO, 2.0, locked = false, eaten = true),
            BackupMenuItem(today.toString(), "feijao_carioca_cozido", Meal.JANTAR, 2.0, locked = false, eaten = false),
            BackupMenuItem(today.plusDays(1).toString(), "arroz_branco_cozido", Meal.ALMOCO, 3.0, locked = false, eaten = false),
        ),
        sessions = emptyList(),
        weights = emptyList(),
        xp = emptyList(),
        profile = profile,
    )

    private fun database(): StiglerDatabase =
        Room.inMemoryDatabaseBuilder<StiglerDatabase>(RuntimeEnvironment.getApplication()).setDriver(AndroidSQLiteDriver()).build()

    private fun state(repo: StiglerRepository): Backup =
        (BackupJson.decode(runBlocking { repo.exportBackup("x") }) as ImportResult.Ok).value

    @Test
    fun aparelhoAntigoRecebeNutrientesEMetasSemPerderNadaDaPessoa() = runBlocking {
        val db = database()
        val repo = StiglerRepository(db, appVersion = "teste", today = { today }, baseFoods = { base })
        repo.restore(before)
        assertEquals(11, state(repo).targets.size)

        val upgrade = repo.bringUpToDate(today)
        assertEquals(0, upgrade.sync.newFoods)
        assertEquals(base.size * (Nutrients.all.size - oldNutrients.size), upgrade.sync.filledNutrients)
        assertEquals(Nutrients.all.size - oldNutrients.size, upgrade.sync.newTargets)
        val menu = assertNotNullValue(upgrade.menu)
        assertNull(menu.failure)
        assertEquals("dias que não fecharam: ${menu.blocking}", 0, menu.infeasibleDays)
        // Hoje tem refeição registrada e fica como estava; os outros seis dias foram refeitos.
        assertEquals(1, menu.keptDays)
        assertEquals(6, menu.generatedDays)

        val after = state(repo)
        val foods = after.foods.associateBy { it.id }
        // Os alimentos da base ficaram iguais aos da base nova, menos o que é da pessoa: o preço.
        for (item in base) {
            val mine = foods.getValue(item.id)
            assertEquals(item.id, item.nutrients, mine.nutrients)
            if (item.id == "arroz_branco_cozido") {
                assertEquals(9.99, mine.pricePerPortion!!, 0.0)
                assertFalse(mine.priceEstimated)
            } else {
                assertEquals(item.id, item.pricePerPortion, mine.pricePerPortion)
            }
        }
        // O alimento da pessoa não foi tocado, e o banido continua banido.
        assertEquals(ownFood.nutrients, foods.getValue(ownFood.id).nutrients)
        assertEquals(setOf("figado_bovino_na_frigideira"), after.banned)
        // Todas as metas, na ordem da tela; as antigas com os valores que tinham.
        assertEquals(Nutrients.all.map { it.id }, after.targets.map { it.nutrient })
        assertEquals(NutrientConstraint(Nutrients.PROTEIN.id, min = 111.0, max = 222.0), after.targets.single { it.nutrient == Nutrients.PROTEIN.id })
        assertEquals(plan.targets.single { it.nutrient == Nutrients.MAGNESIUM.id }, after.targets.single { it.nutrient == Nutrients.MAGNESIUM.id })

        // Hoje ficou como estava, com a refeição registrada.
        val todayMenu = after.menu.filter { it.date == today.toString() }
        assertEquals(before.menu.filter { it.date == today.toString() }, todayMenu)
        // Amanhã foi refeito para as metas novas: não é mais só arroz, e não é acusado de fora das metas.
        val tomorrow = after.menu.filter { it.date == today.plusDays(1).toString() }
        assertTrue(tomorrow.map { it.foodId }.toSet().size > 3)
        assertTrue(tomorrow.none { it.foodId == "figado_bovino_na_frigideira" })
        val planned = DayProgress.totals(tomorrow.groupBy { it.foodId }.mapValues { (_, v) -> v.sumOf { it.portions } }, foods, after.targets)
        assertEquals(emptyList<Any>(), DayProgress.offTargets(planned))

        // Segunda passada: nada muda, nem alimento, nem meta, nem cardápio.
        val again = repo.bringUpToDate(today)
        assertFalse(again.sync.changed)
        assertNull(again.menu)
        assertEquals(after, state(repo))
        db.close()
    }

    @Test
    fun backupAntigoImportadoJaChegaCompleto() = runBlocking {
        val db = database()
        val repo = StiglerRepository(db, appVersion = "teste", today = { today }, baseFoods = { base })
        val outcome = repo.importText(BackupJson.encode(before))
        val done = outcome as ImportOutcome.Done
        assertTrue(done.message, "metas novas de vitaminas e minerais" in done.message)
        val after = state(repo)
        assertEquals(Nutrients.all.map { it.id }, after.targets.map { it.nutrient })
        assertEquals(base.first().nutrients, after.foods.first { it.id == base.first().id }.nutrients)
        // Importar o backup já completo não acrescenta mais nada.
        val second = repo.importText(BackupJson.encode(after)) as ImportOutcome.Done
        assertFalse(second.message, "metas novas" in second.message)
        db.close()
    }

    @Test
    fun appQueNaoUsaABaseNaoRecebeNada() = runBlocking {
        val db = database()
        val repo = StiglerRepository(db, appVersion = "teste", today = { today }, baseFoods = { base })
        // Só alimentos da pessoa, com as metas dela: nada da base entra, e nenhuma meta é inventada.
        repo.restore(before.copy(foods = listOf(ownFood), banned = emptySet(), menu = emptyList()))
        val upgrade = repo.bringUpToDate(today)
        assertFalse(upgrade.sync.changed)
        assertNull(upgrade.menu)
        assertEquals(11, state(repo).targets.size)
        db.close()
    }

    private fun <T> assertNotNullValue(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
