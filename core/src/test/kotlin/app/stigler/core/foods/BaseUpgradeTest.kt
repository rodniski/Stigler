package app.stigler.core.foods

import app.stigler.core.model.Food
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.profile.Goal
import app.stigler.core.profile.Profile
import app.stigler.core.profile.Sex
import app.stigler.core.profile.TargetCalculator
import app.stigler.core.solver.NutrientConstraint
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** O que um aparelho com a base e as metas de antes recebe quando o app é atualizado. */
class BaseUpgradeTest {

    private val base = FoodBase.load()

    /** Os nutrientes que o app tinha antes das vitaminas e minerais novos. */
    private val oldNutrients = listOf(
        Nutrients.ENERGY, Nutrients.PROTEIN, Nutrients.CARBS, Nutrients.FAT, Nutrients.FIBER, Nutrients.CALCIUM,
        Nutrients.IRON, Nutrients.VITAMIN_C, Nutrients.SODIUM, Nutrients.ZINC, Nutrients.VITAMIN_K,
    ).map { it.id }

    /** A base como estava instalada: só com os nutrientes antigos. */
    private fun old(food: Food): Food = food.copy(nutrients = oldNutrients.associateWith { food.nutrients[it] })

    private fun apply(installed: List<Food>, fills: List<BaseUpgrade.NutrientFill>): List<Food> {
        val byFood = fills.groupBy { it.foodId }
        return installed.map { food -> food.copy(nutrients = food.nutrients + byFood[food.id].orEmpty().associate { it.nutrient to it.amount }) }
    }

    @Test
    fun `base antiga recebe os nutrientes novos e a segunda passada nao muda nada`() {
        val installed = base.map(::old)
        val fills = BaseUpgrade.missingNutrients(installed, base)
        // Uma linha por nutriente novo de cada alimento, inclusive "sem dado" (null), nunca zero inventado.
        assertEquals(base.size * (Nutrients.all.size - oldNutrients.size), fills.size)
        assertTrue(fills.none { it.nutrient in oldNutrients })
        assertTrue(fills.any { it.amount == null })
        val upgraded = apply(installed, fills)
        assertEquals(base, upgraded)
        assertEquals(emptyList(), BaseUpgrade.missingNutrients(upgraded, base))
    }

    @Test
    fun `preco banido e valores ja gravados nao mudam`() {
        val rice = base.first { it.id == "arroz_branco_cozido" }
        // A pessoa informou o próprio preço e corrigiu o ferro à mão.
        val mine = old(rice).copy(pricePerPortion = 9.99, priceEstimated = false, nutrients = old(rice).nutrients + (Nutrients.IRON.id to 77.0))
        val fills = BaseUpgrade.missingNutrients(listOf(mine), base)
        assertTrue(fills.none { it.nutrient == Nutrients.IRON.id })
        val upgraded = apply(listOf(mine), fills).single()
        assertEquals(9.99, upgraded.pricePerPortion)
        assertFalse(upgraded.priceEstimated)
        assertEquals(77.0, upgraded.nutrients[Nutrients.IRON.id])
        assertEquals(rice.nutrients[Nutrients.MAGNESIUM.id], upgraded.nutrients[Nutrients.MAGNESIUM.id])
    }

    @Test
    fun `desconhecido que a base passou a conhecer e preenchido e o contrario nao`() {
        val rice = base.first { it.id == "arroz_branco_cozido" }
        val unknownIron = rice.copy(nutrients = rice.nutrients + (Nutrients.IRON.id to null))
        assertEquals(
            listOf(BaseUpgrade.NutrientFill(rice.id, Nutrients.IRON.id, rice.nutrients[Nutrients.IRON.id])),
            BaseUpgrade.missingNutrients(listOf(unknownIron), base),
        )
        // A base diz "sem dado" e o aparelho tem um valor: fica o valor do aparelho.
        val taco = base.first { it.source?.name == FoodBase.TACO_NAME }
        assertNull(taco.nutrients.getValue(Nutrients.FOLATE.id))
        val withFolate = taco.copy(nutrients = taco.nutrients + (Nutrients.FOLATE.id to 12.0))
        assertEquals(emptyList(), BaseUpgrade.missingNutrients(listOf(withFolate), base))
    }

    @Test
    fun `alimento da pessoa nao e tocado mesmo com o id de um item da base`() {
        val rice = base.first { it.id == "arroz_branco_cozido" }
        // Importado pela pessoa, sem fonte; com outra fonte; e o item da base com a porção trocada.
        val noSource = old(rice).copy(source = null)
        val otherSource = old(rice).copy(source = rice.source!!.copy(name = "Tabela da pessoa"))
        val otherItem = old(rice).copy(source = rice.source!!.copy(itemId = "000"))
        val otherPortion = old(rice).copy(portionGrams = rice.portionGrams * 4)
        for (mine in listOf(noSource, otherSource, otherItem, otherPortion)) {
            assertFalse(BaseUpgrade.isSameItem(mine, rice))
            assertEquals(emptyList(), BaseUpgrade.missingNutrients(listOf(mine), base))
        }
        val own = Food("meu_bolo", "Meu bolo", portionGrams = 50.0, pricePerPortion = 1.0, nutrients = mapOf(Nutrients.ENERGY.id to 150.0))
        assertEquals(emptyList(), BaseUpgrade.missingNutrients(listOf(own), base))
        assertTrue(BaseUpgrade.isSameItem(old(rice), rice))
    }

    // Perfil fictício.
    private val plan = TargetCalculator.calculate(
        Profile(60.0, 165.0, LocalDate.of(1996, 5, 1), Sex.FEMALE, Goal.MAINTAIN, 3),
        LocalDate.of(2026, 12, 30),
    )

    @Test
    fun `metas novas entram sem mexer nas que ja existem`() {
        // As onze metas antigas, na ordem antiga, com valores ajustados pela pessoa.
        val stored = oldNutrients.map { id ->
            when (id) {
                Nutrients.PROTEIN.id -> NutrientConstraint(id, min = 111.0, max = 222.0)
                Nutrients.SODIUM.id -> NutrientConstraint(id, max = 1500.0)
                else -> plan.targets.single { it.nutrient == id }
            }
        }
        val merged = BaseUpgrade.withMissingTargets(stored, plan.targets)!!
        // Todas as metas do app, na ordem da tela.
        assertEquals(Nutrients.all.map { it.id }, merged.map { it.nutrient })
        // As antigas ficam com o que tinham.
        assertEquals(stored.sortedBy { it.nutrient.value }, merged.filter { it.nutrient in oldNutrients }.sortedBy { it.nutrient.value })
        assertEquals(NutrientConstraint(Nutrients.PROTEIN.id, min = 111.0, max = 222.0), merged.single { it.nutrient == Nutrients.PROTEIN.id })
        // As novas vêm do perfil.
        assertEquals(plan.targets.single { it.nutrient == Nutrients.MAGNESIUM.id }, merged.single { it.nutrient == Nutrients.MAGNESIUM.id })
        assertEquals(310.0, merged.single { it.nutrient == Nutrients.MAGNESIUM.id }.min)
        // Segunda passada: nada a gravar.
        assertNull(BaseUpgrade.withMissingTargets(merged, plan.targets))
    }

    @Test
    fun `meta de nutriente desconhecido fica onde estava no fim`() {
        val custom = NutrientConstraint(NutrientId("iodo_ug"), min = 150.0)
        val stored = listOf(custom) + plan.targets.take(5)
        val merged = BaseUpgrade.withMissingTargets(stored, plan.targets)!!
        assertEquals(Nutrients.all.map { it.id } + custom.nutrient, merged.map { it.nutrient })
        assertEquals(custom, merged.last())
    }
}
