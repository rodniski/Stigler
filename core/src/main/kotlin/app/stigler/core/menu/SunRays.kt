package app.stigler.core.menu

import app.stigler.core.model.Nutrients

/**
 * Os raios que o sol do Stig mostra. Um raio por meta dava onze raios, demais para ler de
 * relance; aqui as metas se juntam em até cinco, e o detalhe de cada uma continua em [RayGroup.members].
 *
 * A ordem é a do desenho, da esquerda para a direita, com a proteína no meio.
 */
enum class RayGroupId(val label: String, val short: String) {
    ENERGY("Energia", "kcal"),
    MACROS("Carboidrato e gordura", "Carb·Gord"),
    PROTEIN("Proteína", "Prot"),
    FIBER("Fibra", "Fibra"),
    MICROS("Vitaminas e minerais", "Vit·Min"),
}

/**
 * Um raio do sol: uma ou mais metas do dia.
 *
 * @property fraction média do progresso das metas com dado, de 0 a 1; `null` quando nenhuma tem dado.
 * @property state [RayState.NO_DATA] quando nenhuma meta do grupo tem dado; [RayState.OVER] se
 * alguma passou do teto; [RayState.IN_PROGRESS] se alguma ainda não fechou; senão [RayState.CLOSED].
 * Meta sem dado fica de fora da conta: desconhecido não é zero e não trava o raio.
 */
data class RayGroup(
    val id: RayGroupId,
    val members: List<Ray>,
    val fraction: Float?,
    val state: RayState,
)

object SunRays {

    /** Junta os raios por meta nos raios do sol. Grupo sem meta nenhuma não aparece. */
    fun group(rays: List<Ray>): List<RayGroup> {
        val byGroup = rays.groupBy { groupOf(it) }
        return RayGroupId.entries.mapNotNull { id ->
            val members = byGroup[id] ?: return@mapNotNull null
            val known = members.filter { it.state != RayState.NO_DATA }
            val state = when {
                known.isEmpty() -> RayState.NO_DATA
                known.any { it.state == RayState.OVER } -> RayState.OVER
                known.any { it.state == RayState.IN_PROGRESS } -> RayState.IN_PROGRESS
                else -> RayState.CLOSED
            }
            val fractions = known.mapNotNull { it.fraction }
            val fraction = when {
                state == RayState.NO_DATA || fractions.isEmpty() -> null
                state == RayState.CLOSED -> 1f
                else -> fractions.average().toFloat()
            }
            RayGroup(id, members, fraction, state)
        }
    }

    /** Meta que o app não conhece (importada) entra em vitaminas e minerais. */
    private fun groupOf(ray: Ray): RayGroupId = when (ray.nutrient.id) {
        Nutrients.ENERGY.id -> RayGroupId.ENERGY
        Nutrients.CARBS.id, Nutrients.FAT.id -> RayGroupId.MACROS
        Nutrients.PROTEIN.id -> RayGroupId.PROTEIN
        Nutrients.FIBER.id -> RayGroupId.FIBER
        else -> RayGroupId.MICROS
    }
}
