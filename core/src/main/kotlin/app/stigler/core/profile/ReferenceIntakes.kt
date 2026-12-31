package app.stigler.core.profile

import app.stigler.core.model.Nutrient
import app.stigler.core.model.NutrientId
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.NutrientConstraint

/** O que o gerador de cardápio faz com o MÍNIMO de uma meta. O máximo, quando existe, vale sempre. */
enum class TargetRole {
    /** O cardápio só fecha se o mínimo for cumprido. */
    REQUIRED,

    /**
     * O app mostra o progresso e avisa quando falta dado, mas o gerador não exige o mínimo: o dia
     * fecha sem ele, e ficar abaixo não conta como "fora da meta".
     */
    TRACKED,
}

/** De que tipo é o mínimo: recomendação (RDA) ou ingestão adequada (AI), quando não há RDA. */
enum class IntakeBasis(val label: String) {
    RDA("valor recomendado (RDA)"),
    AI("ingestão adequada (AI)"),
}

/** Relatório das DRIs de onde um valor foi tirado. */
enum class DriReport(val title: String, val year: Int) {
    BONE_MINERALS_1997("Dietary Reference Intakes for Calcium, Phosphorus, Magnesium, Vitamin D, and Fluoride", 1997),
    B_VITAMINS_1998(
        "Dietary Reference Intakes for Thiamin, Riboflavin, Niacin, Vitamin B6, Folate, Vitamin B12, " +
            "Pantothenic Acid, Biotin, and Choline",
        1998,
    ),
    ANTIOXIDANTS_2000("Dietary Reference Intakes for Vitamin C, Vitamin E, Selenium, and Carotenoids", 2000),
    MICRONUTRIENTS_2001(
        "Dietary Reference Intakes for Vitamin A, Vitamin K, Arsenic, Boron, Chromium, Copper, Iodine, Iron, " +
            "Manganese, Molybdenum, Nickel, Silicon, Vanadium, and Zinc",
        2001,
    ),
    CALCIUM_VITAMIN_D_2011("Dietary Reference Intakes for Calcium and Vitamin D", 2011),
    SODIUM_POTASSIUM_2019("Dietary Reference Intakes for Sodium and Potassium", 2019),
}

/** Mínimo que vale a partir de [fromAge] anos, até a próxima faixa. */
data class IntakeBand(val fromAge: Int, val male: Double, val female: Double)

/** Máximo que vale a partir de [fromAge] anos, até a próxima faixa. Igual para os dois sexos. */
data class CeilingBand(val fromAge: Int, val value: Double)

/**
 * Referência diária de um nutriente para adultos.
 *
 * @property basis tipo do mínimo; `null` = a meta não tem mínimo (só teto).
 * @property minimum faixas de idade do mínimo, em ordem. Vazio = sem mínimo.
 * @property ceiling faixas de idade do máximo (UL; no sódio, o limite de redução de risco, CDRR).
 * Vazio = sem máximo na meta.
 * @property role se o gerador de cardápio exige o mínimo.
 * @property note frase para a tela, junto da conta: o que o número mede ou por que ele é só
 * acompanhado.
 */
data class ReferenceIntake(
    val nutrient: Nutrient,
    val basis: IntakeBasis?,
    val minimum: List<IntakeBand>,
    val ceiling: List<CeilingBand>,
    val report: DriReport,
    val role: TargetRole = TargetRole.REQUIRED,
    val note: String? = null,
) {
    /**
     * Mínimo do dia. Sem o sexo, vale o maior entre os dois. Sem a idade, vale o maior da faixa de
     * 19 a 50 anos. Menor de 19 anos entra na primeira faixa (a de adulto jovem).
     */
    fun minimumFor(sex: Sex?, age: Int?): Double? {
        if (minimum.isEmpty()) return null
        val bands = if (age == null) minimum.filter { it.fromAge <= UNKNOWN_AGE_UP_TO } else listOf(bandAt(minimum, age) { it.fromAge })
        return bands.maxOf { band ->
            when (sex) {
                Sex.MALE -> band.male
                Sex.FEMALE -> band.female
                null -> maxOf(band.male, band.female)
            }
        }
    }

    /** Máximo do dia. Sem a idade, vale o menor de todas as faixas. */
    fun ceilingFor(age: Int?): Double? {
        if (ceiling.isEmpty()) return null
        return if (age == null) ceiling.minOf { it.value } else bandAt(ceiling, age) { it.fromAge }.value
    }

    /** `true` se, sem a idade, o mínimo teve de ser escolhido entre faixas diferentes. */
    fun minimumDependsOnAge(): Boolean = minimum.count { it.fromAge <= UNKNOWN_AGE_UP_TO } > 1

    private fun <T> bandAt(bands: List<T>, age: Int, from: (T) -> Int): T = bands.lastOrNull { from(it) <= age } ?: bands.first()

    private companion object {
        /** Sem a idade, vale a faixa de 19 a 50 anos. */
        const val UNKNOWN_AGE_UP_TO = 50
    }
}

/**
 * Referências diárias de vitaminas e minerais para adultos: a ÚNICA tabela de onde o app tira esses
 * números. Todo valor daqui vem das Dietary Reference Intakes (DRI), das National Academies of
 * Sciences, Engineering, and Medicine (antes Institute of Medicine), no relatório indicado em cada
 * linha ([DriReport]). Mínimo = RDA, ou AI quando não há RDA; máximo = UL.
 *
 * Não é prescrição: são referências gerais para adultos saudáveis.
 *
 * O que NÃO entra como máximo, de propósito, porque o limite das DRIs não vale para o que vem
 * naturalmente da comida: o UL de niacina, o de folato (só ácido fólico sintético), o de vitamina E
 * e o de magnésio (só suplemento e remédio). O UL de vitamina A vale para a vitamina A pré-formada,
 * por isso o teto está na linha do retinol, e não na da vitamina A total.
 *
 * Quais mínimos o gerador exige ([TargetRole.REQUIRED]) e quais ele só acompanha
 * ([TargetRole.TRACKED]) foi decidido medindo, com a base embarcada, se o cardápio da semana
 * continua fechando para homem e mulher, nos três objetivos, nos três estilos, e sem peixe, sem
 * leite e sem carne. Mínimo que deixa de fechar nessas combinações, ou que obriga o cardápio a
 * girar em torno de um alimento só, fica acompanhado.
 */
object ReferenceIntakes {

    private fun all(value: Double) = listOf(IntakeBand(19, value, value))

    private fun bySex(male: Double, female: Double) = listOf(IntakeBand(19, male, female))

    private fun upTo(value: Double) = listOf(CeilingBand(19, value))

    val table: List<ReferenceIntake> = listOf(
        // ---------------------------------------------------------------- vitaminas
        ReferenceIntake(
            Nutrients.VITAMIN_A, IntakeBasis.RDA, bySex(900.0, 700.0), emptyList(), DriReport.MICRONUTRIENTS_2001,
            note = "Em equivalentes de retinol (RAE). O máximo fica na meta de retinol.",
        ),
        ReferenceIntake(
            Nutrients.RETINOL, null, emptyList(), upTo(3000.0), DriReport.MICRONUTRIENTS_2001,
            note = "É a vitamina A já pronta, de origem animal (fígado, ovo, leite): só ela tem máximo.",
        ),
        ReferenceIntake(Nutrients.THIAMIN, IntakeBasis.RDA, bySex(1.2, 1.1), emptyList(), DriReport.B_VITAMINS_1998),
        ReferenceIntake(Nutrients.RIBOFLAVIN, IntakeBasis.RDA, bySex(1.3, 1.1), emptyList(), DriReport.B_VITAMINS_1998),
        ReferenceIntake(
            Nutrients.NIACIN, IntakeBasis.RDA, bySex(16.0, 14.0), emptyList(), DriReport.B_VITAMINS_1998,
            role = TargetRole.TRACKED,
            note = "O cardápio acompanha sem exigir: a referência conta também a niacina que o corpo faz a partir " +
                "da proteína, e a tabela de alimentos só traz a que já vem pronta.",
        ),
        ReferenceIntake(
            Nutrients.VITAMIN_B6, IntakeBasis.RDA,
            listOf(IntakeBand(19, 1.3, 1.3), IntakeBand(51, 1.7, 1.5)), emptyList(), DriReport.B_VITAMINS_1998,
        ),
        ReferenceIntake(
            Nutrients.FOLATE, IntakeBasis.RDA, all(400.0), emptyList(), DriReport.B_VITAMINS_1998,
            note = "Em equivalentes de folato (DFE).",
        ),
        ReferenceIntake(Nutrients.VITAMIN_B12, IntakeBasis.RDA, all(2.4), emptyList(), DriReport.B_VITAMINS_1998),
        ReferenceIntake(Nutrients.VITAMIN_C, IntakeBasis.RDA, bySex(90.0, 75.0), upTo(2000.0), DriReport.ANTIOXIDANTS_2000),
        ReferenceIntake(
            Nutrients.VITAMIN_D, IntakeBasis.RDA,
            listOf(IntakeBand(19, 15.0, 15.0), IntakeBand(71, 20.0, 20.0)), emptyList(), DriReport.CALCIUM_VITAMIN_D_2011,
            role = TargetRole.TRACKED,
            note = "O cardápio acompanha sem exigir: comida raramente chega a esse valor, e a pele produz " +
                "vitamina D com sol.",
        ),
        ReferenceIntake(Nutrients.VITAMIN_E, IntakeBasis.RDA, all(15.0), emptyList(), DriReport.ANTIOXIDANTS_2000),
        ReferenceIntake(Nutrients.VITAMIN_K, IntakeBasis.AI, bySex(120.0, 90.0), emptyList(), DriReport.MICRONUTRIENTS_2001),

        // ----------------------------------------------------------------- minerais
        ReferenceIntake(
            Nutrients.CALCIUM, IntakeBasis.RDA,
            listOf(IntakeBand(19, 1000.0, 1000.0), IntakeBand(51, 1000.0, 1200.0), IntakeBand(71, 1200.0, 1200.0)),
            listOf(CeilingBand(19, 2500.0), CeilingBand(51, 2000.0)),
            DriReport.CALCIUM_VITAMIN_D_2011,
        ),
        ReferenceIntake(
            Nutrients.IRON, IntakeBasis.RDA,
            listOf(IntakeBand(19, 8.0, 18.0), IntakeBand(51, 8.0, 8.0)), upTo(45.0), DriReport.MICRONUTRIENTS_2001,
        ),
        ReferenceIntake(
            Nutrients.MAGNESIUM, IntakeBasis.RDA,
            listOf(IntakeBand(19, 400.0, 310.0), IntakeBand(31, 420.0, 320.0)), emptyList(), DriReport.BONE_MINERALS_1997,
        ),
        ReferenceIntake(
            Nutrients.PHOSPHORUS, IntakeBasis.RDA, all(700.0),
            listOf(CeilingBand(19, 4000.0), CeilingBand(71, 3000.0)), DriReport.BONE_MINERALS_1997,
        ),
        ReferenceIntake(Nutrients.POTASSIUM, IntakeBasis.AI, bySex(3400.0, 2600.0), emptyList(), DriReport.SODIUM_POTASSIUM_2019),
        ReferenceIntake(Nutrients.ZINC, IntakeBasis.RDA, bySex(11.0, 8.0), upTo(40.0), DriReport.MICRONUTRIENTS_2001),
        ReferenceIntake(Nutrients.COPPER, IntakeBasis.RDA, all(0.9), upTo(10.0), DriReport.MICRONUTRIENTS_2001),
        ReferenceIntake(Nutrients.MANGANESE, IntakeBasis.AI, bySex(2.3, 1.8), upTo(11.0), DriReport.MICRONUTRIENTS_2001),
        ReferenceIntake(Nutrients.SELENIUM, IntakeBasis.RDA, all(55.0), upTo(400.0), DriReport.ANTIOXIDANTS_2000),
        ReferenceIntake(Nutrients.SODIUM, null, emptyList(), upTo(2300.0), DriReport.SODIUM_POTASSIUM_2019),
    )

    private val byId: Map<NutrientId, ReferenceIntake> = table.associateBy { it.nutrient.id }

    /** Nome da fonte, para a tela. */
    const val SOURCE = "Dietary Reference Intakes (DRI), das National Academies of Sciences, Engineering, and Medicine"

    fun find(id: NutrientId): ReferenceIntake? = byId[id]

    /**
     * Papel do mínimo de uma meta. O que não está na tabela (energia, macronutrientes, limites de
     * grupo, nutriente de arquivo importado) é sempre exigido.
     */
    fun role(id: NutrientId): TargetRole = byId[id]?.role ?: TargetRole.REQUIRED

    fun isTracked(id: NutrientId): Boolean = role(id) == TargetRole.TRACKED

    /**
     * As metas como o gerador de cardápio as vê: o mínimo das acompanhadas sai, o máximo fica. Meta
     * acompanhada que não tem máximo sai inteira. O diagnóstico de "sem solução" recebe esta mesma
     * lista, então nunca acusa um mínimo que o gerador não exige.
     */
    fun solverTargets(targets: List<NutrientConstraint>): List<NutrientConstraint> = targets.mapNotNull { target ->
        when {
            !isTracked(target.nutrient) -> target
            target.max == null -> null
            else -> target.copy(min = null)
        }
    }
}
