package app.stigler.core.profile

import app.stigler.core.model.Allergen
import app.stigler.core.model.Food
import app.stigler.core.model.FoodGroup
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

// Alimentos fictícios de exemplo, só para os testes.
private fun food(id: String, group: FoodGroup? = null, vararg allergens: Allergen) = Food(
    id = id,
    name = "$id (exemplo)",
    portionGrams = 100.0,
    pricePerPortion = 1.0,
    nutrients = emptyMap(),
    example = true,
    group = group,
    allergens = allergens.toSet(),
)

class ProfileFilterTest {

    private val rice = food("ex_arroz", FoodGroup.CEREAIS)
    private val bread = food("ex_pao", FoodGroup.CEREAIS, Allergen.GLUTEN)
    private val milk = food("ex_leite", FoodGroup.LATICINIOS, Allergen.LEITE, Allergen.LACTOSE)
    private val lactoseFreeMilk = food("ex_leite_sem_lactose", FoodGroup.LATICINIOS, Allergen.LEITE)
    private val whey = food("ex_soro", null, Allergen.LACTOSE)
    private val pork = food("ex_lombo", FoodGroup.CARNE_SUINA)
    private val granola = food("ex_granola", FoodGroup.CEREAIS, Allergen.CASTANHAS, Allergen.GLUTEN, Allergen.SOJA)
    private val unknown = food("ex_sem_marcacao")

    @Test
    fun perfilVazioDeixaTudo() {
        for (food in listOf(rice, bread, milk, pork, granola, unknown)) {
            assertTrue(ProfileFilter.allows(food, Profile()))
            assertNull(ProfileFilter.blockedReason(food, Profile()))
        }
    }

    @Test
    fun alergiaTiraOAlimentoMarcado() {
        val profile = Profile(allergens = setOf(Allergen.GLUTEN))
        assertFalse(ProfileFilter.allows(bread, profile))
        assertEquals("Contém trigo e glúten.", ProfileFilter.blockedReason(bread, profile))
        assertTrue(ProfileFilter.allows(rice, profile))
        assertTrue(ProfileFilter.allows(milk, profile))
        // Sem marcação e sem grupo não é barrado: o filtro não adivinha pelo nome.
        assertTrue(ProfileFilter.allows(unknown, profile))
    }

    @Test
    fun motivoListaSoOsAlergenicosDoPerfil() {
        val profile = Profile(allergens = setOf(Allergen.SOJA, Allergen.CASTANHAS, Allergen.OVO))
        assertEquals("Contém castanhas e nozes, soja.", ProfileFilter.blockedReason(granola, profile))
    }

    @Test
    fun leiteELactose() {
        val milkAllergy = Profile(allergens = setOf(Allergen.LEITE))
        assertFalse(ProfileFilter.allows(milk, milkAllergy))
        assertFalse(ProfileFilter.allows(lactoseFreeMilk, milkAllergy))
        // Lactose vem do leite: quem tem alergia a leite também fica sem.
        assertFalse(ProfileFilter.allows(whey, milkAllergy))
        assertEquals("Contém lactose.", ProfileFilter.blockedReason(whey, milkAllergy))
        assertEquals("Contém leite, lactose.", ProfileFilter.blockedReason(milk, milkAllergy))

        val lactoseIntolerance = Profile(allergens = setOf(Allergen.LACTOSE))
        assertFalse(ProfileFilter.allows(milk, lactoseIntolerance))
        assertFalse(ProfileFilter.allows(whey, lactoseIntolerance))
        assertTrue(ProfileFilter.allows(lactoseFreeMilk, lactoseIntolerance))
        assertEquals("Contém lactose.", ProfileFilter.blockedReason(milk, lactoseIntolerance))
    }

    @Test
    fun grupoEvitado() {
        val profile = Profile(avoidedGroups = setOf(FoodGroup.CARNE_SUINA, FoodGroup.LATICINIOS))
        assertFalse(ProfileFilter.allows(pork, profile))
        assertEquals("Você não come carne de porco.", ProfileFilter.blockedReason(pork, profile))
        assertEquals("Você não come leite e derivados.", ProfileFilter.blockedReason(milk, profile))
        assertTrue(ProfileFilter.allows(rice, profile))
        assertTrue(ProfileFilter.allows(unknown, profile))
    }

    @Test
    fun alergiaVemAntesDoGrupoNoMotivo() {
        val profile = Profile(allergens = setOf(Allergen.GLUTEN), avoidedGroups = setOf(FoodGroup.CEREAIS))
        assertEquals("Contém trigo e glúten.", ProfileFilter.blockedReason(bread, profile))
        assertEquals("Você não come cereais, pães e massas.", ProfileFilter.blockedReason(rice, profile))
    }

    @Test
    fun allowsEMotivoAndamJuntos() {
        val foods = listOf(rice, bread, milk, lactoseFreeMilk, whey, pork, granola, unknown)
        val profiles = listOf(
            Profile(),
            Profile(allergens = Allergen.entries.toSet()),
            Profile(avoidedGroups = FoodGroup.entries.toSet()),
            Profile(allergens = setOf(Allergen.LEITE), avoidedGroups = setOf(FoodGroup.CEREAIS)),
        )
        for (profile in profiles) {
            for (food in foods) {
                assertEquals(ProfileFilter.allows(food, profile), ProfileFilter.blockedReason(food, profile) == null)
            }
            assertEquals(foods.filter { ProfileFilter.allows(it, profile) }, ProfileFilter.allowed(foods, profile))
        }
        assertEquals(listOf(unknown), ProfileFilter.allowed(foods, Profile(allergens = Allergen.entries.toSet(), avoidedGroups = FoodGroup.entries.toSet())))
    }
}
