package app.stigler.core.menu

import app.stigler.core.model.Nutrient
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SunRaysTest {
    private fun ray(nutrient: Nutrient, fraction: Float?, state: RayState) =
        Ray(nutrient, fraction?.toDouble(), 1.0, null, fraction, state, incomplete = false)

    private fun closed(n: Nutrient) = ray(n, 1f, RayState.CLOSED)
    private fun half(n: Nutrient) = ray(n, 0.5f, RayState.IN_PROGRESS)
    private fun noData(n: Nutrient) = Ray(n, null, 1.0, null, null, RayState.NO_DATA, incomplete = true)

    @Test
    fun `as onze metas do app viram cinco raios, com a proteína no meio`() {
        val groups = SunRays.group(Nutrients.all.map(::closed))
        assertEquals(
            listOf(RayGroupId.ENERGY, RayGroupId.MACROS, RayGroupId.PROTEIN, RayGroupId.FIBER, RayGroupId.MICROS),
            groups.map { it.id },
        )
        assertEquals(listOf(1, 2, 1, 1, 6), groups.map { it.members.size })
        assertEquals(Nutrients.all.size, groups.sumOf { it.members.size })
        assertEquals(List(5) { RayState.CLOSED }, groups.map { it.state })
    }

    @Test
    fun `grupo só fecha quando todas as metas com dado fecham`() {
        val micros = SunRays.group(listOf(closed(Nutrients.CALCIUM), half(Nutrients.IRON), closed(Nutrients.ZINC))).single()
        assertEquals(RayState.IN_PROGRESS, micros.state)
        assertEquals((1f + 0.5f + 1f) / 3f, micros.fraction)
    }

    @Test
    fun `meta sem dado não trava o raio nem conta como zero`() {
        val micros = SunRays.group(listOf(closed(Nutrients.CALCIUM), noData(Nutrients.VITAMIN_K))).single()
        assertEquals(RayState.CLOSED, micros.state)
        assertEquals(1f, micros.fraction)

        val nothing = SunRays.group(listOf(noData(Nutrients.FIBER))).single()
        assertEquals(RayState.NO_DATA, nothing.state)
        assertNull(nothing.fraction)
    }

    @Test
    fun `passar do teto em uma meta marca o grupo`() {
        val over = ray(Nutrients.SODIUM, 1f, RayState.OVER)
        assertEquals(RayState.OVER, SunRays.group(listOf(closed(Nutrients.CALCIUM), over)).single().state)
    }

    @Test
    fun `grupo sem meta não aparece e meta desconhecida entra em vitaminas e minerais`() {
        val other = Nutrient(NutrientId("magnesio_mg"), "Magnésio", "mg")
        val groups = SunRays.group(listOf(half(Nutrients.PROTEIN), closed(other)))
        assertEquals(listOf(RayGroupId.PROTEIN, RayGroupId.MICROS), groups.map { it.id })
    }

    @Test
    fun `o sol inteiro é o mesmo com raios agrupados`() {
        val rays = Nutrients.all.map(::closed)
        assertEquals(true, DayProgress.full(rays))
        assertEquals(true, SunRays.group(rays).all { it.state == RayState.CLOSED })
        val oneOpen = rays.dropLast(1) + half(Nutrients.all.last())
        assertEquals(false, DayProgress.full(oneOpen))
        assertEquals(false, SunRays.group(oneOpen).all { it.state == RayState.CLOSED })
    }
}
