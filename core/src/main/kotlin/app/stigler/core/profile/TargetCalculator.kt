package app.stigler.core.profile

import app.stigler.core.model.Nutrient
import app.stigler.core.model.Nutrients
import app.stigler.core.solver.NutrientConstraint
import java.time.LocalDate
import java.time.Period
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Uma linha da conta que a tela mostra: o que é, a fórmula com os números e o resultado. */
data class CalcStep(val title: String, val formula: String, val result: String)

/**
 * Aviso de segurança que acompanha as metas.
 *
 * @property limited `true` = um limite seguro mudou algum número da conta.
 */
data class SafetyNote(val text: String, val limited: Boolean)

/**
 * Metas do dia e a conta que levou a elas.
 *
 * @property targets uma meta por nutriente de [Nutrients.all], na mesma ordem. Quais mínimos o
 * gerador de cardápio exige e quais só acompanha está em [ReferenceIntakes.role].
 * @property steps a conta, na ordem em que foi feita.
 * @property notes avisos. O penúltimo diz a fonte das referências de vitaminas e minerais; o último
 * é sempre o de que isto é uma estimativa geral.
 * @property usedDefaults `true` = faltou dado e entraram valores de referência, não calculados
 * para a pessoa.
 */
data class TargetPlan(
    val targets: List<NutrientConstraint>,
    val steps: List<CalcStep>,
    val notes: List<SafetyNote>,
    val usedDefaults: Boolean,
)

/**
 * Calcula as metas do dia a partir do perfil, no aparelho, e guarda a conta para mostrar.
 *
 * NÃO é prescrição: é uma estimativa geral para adultos saudáveis, e toda resposta leva esse aviso.
 *
 * Cada número que aparece numa etapa é arredondado ali, e a etapa seguinte usa o número já
 * arredondado: quem refizer a conta da tela à mão chega ao mesmo resultado.
 *
 * Regras e de onde vêm:
 *
 * 1. Idade: anos completos entre o nascimento e o dia da conta.
 * 2. Gasto em repouso: Mifflin-St Jeor, `10 × peso (kg) + 6,25 × altura (cm) − 5 × idade + 5`
 *    para o sexo masculino e `− 161` para o feminino. Mifflin MD, St Jeor ST e outros, "A new
 *    predictive equation for resting energy expenditure in healthy individuals", Am J Clin Nutr
 *    1990;51(2):241-247.
 * 3. Gasto total: gasto em repouso × fator de atividade. 0 dias de treino = 1,2; 1 a 3 = 1,375;
 *    4 a 5 = 1,55; 6 a 7 = 1,725. São os multiplicadores usuais de nível de atividade (sedentário,
 *    leve, moderado e intenso) aplicados a equações de gasto em repouso. Ligar dias de treino a
 *    nível de atividade é uma simplificação deste app.
 * 4. Objetivo. Perder gordura: déficit de 20% do gasto total, no máximo 500 kcal por dia. Ganhar
 *    massa: 10% a mais, no máximo 300 kcal por dia. Manter: nada. O déficit de 500 kcal por dia é o
 *    menor dos indicados na diretriz AHA/ACC/TOS de 2013 para sobrepeso e obesidade em adultos
 *    (Jensen MD e outros, Circulation 2014;129(25 Suppl 2):S102-S138). O superávit é a ponta baixa
 *    da faixa de 10% a 20% de Iraki J e outros, "Nutrition Recommendations for Bodybuilders in the
 *    Off-Season", Sports 2019;7(7):154.
 * 5. Limites seguros. Cada um que atua vira uma [SafetyNote] com `limited = true`:
 *    - a meta de energia nunca fica abaixo do gasto em repouso nem de 1.500 kcal (masculino) ou
 *      1.200 kcal (feminino), os menores valores de dieta da mesma diretriz AHA/ACC/TOS;
 *    - com IMC abaixo de 18,5 (baixo peso na classificação da OMS, Technical Report Series 894,
 *      2000) não há déficit: o objetivo vira manter;
 *    - menor de 18 anos não tem déficit nem superávit, e entra o aviso de que o app é feito para
 *      adultos (as referências usadas continuam sendo as de adulto);
 *    - peso fora de 30 a 300 kg, altura fora de 120 a 230 cm e idade fora de 14 a 100 anos são
 *      tratados como não informados.
 * 6. Energia: faixa de −5% a +5% do alvo, sem o mínimo descer abaixo do piso do item 5.
 * 7. Proteína mínima: 1,6 g por kg para manter, 2,0 para perder gordura e 1,8 para ganhar massa.
 *    Morton RW e outros, Br J Sports Med 2018;52(6):376-384 (ganho com treino estabiliza perto de
 *    1,6 g/kg, com intervalo até 2,2); Jäger R e outros, posição da ISSN sobre proteína e
 *    exercício, J Int Soc Sports Nutr 2017;14:20 (1,4 a 2,0 g/kg, mais em déficit). Máximo: teto
 *    de segurança de 2,2 g/kg × 1,25. Com IMC acima de 30, o peso da conta é o que corresponde a
 *    IMC 25 na mesma altura, para a gordura corporal não inflar a proteína; a etapa explica.
 *    Se proteína, carboidrato e gordura mínimos somarem mais energia que o alvo, a proteína mínima
 *    baixa até caber (nunca abaixo de 0,8 g/kg, a RDA), com [SafetyNote].
 * 8. Gordura: 20% a 35% da energia alvo, a 9 kcal por grama (faixa aceitável, AMDR). Carboidrato:
 *    mínimo de 130 g (RDA), sem máximo. Fibra: mínimo de 14 g a cada 1.000 kcal (AI). Institute of
 *    Medicine, "Dietary Reference Intakes for Energy, Carbohydrate, Fiber, Fat, Fatty Acids,
 *    Cholesterol, Protein, and Amino Acids", 2005.
 * 9. Vitaminas e minerais: DRIs das National Academies para adultos, por sexo e idade (mínimo =
 *    RDA ou AI; máximo = UL). Todos os números estão numa tabela só, [ReferenceIntakes.table], com
 *    o relatório de onde cada um saiu; aqui não há nenhum valor solto. Sem o sexo, vale o maior
 *    mínimo entre os dois; sem a idade, vale a faixa de 19 a 50 anos (o maior mínimo dela) com o
 *    menor máximo. Menor de idade entra como adulto da primeira faixa.
 *    Vitamina D e niacina são só acompanhadas ([TargetRole.TRACKED]): têm meta e progresso, mas o
 *    gerador de cardápio não exige o mínimo. A conta de cada uma diz por quê.
 * 10. Faltando peso, altura, nascimento ou sexo, não há conta: entram valores de referência
 *     (energia de 2.000 kcal ±5%, proteína mínima de 60 g, o restante pelos itens 8 e 9),
 *     [TargetPlan.usedDefaults] fica `true` e a primeira etapa diz isso com todas as letras.
 */
object TargetCalculator {

    private val WEIGHT_KG = 30.0..300.0
    private val HEIGHT_CM = 120.0..230.0
    private val AGE_YEARS = 14..100
    private const val ADULT_AGE = 18

    private const val BMI_UNDERWEIGHT = 18.5
    private const val BMI_OBESITY = 30.0
    private const val BMI_REFERENCE = 25.0

    private const val DEFICIT_FRACTION = 0.20
    private const val DEFICIT_MAX_KCAL = 500.0
    private const val SURPLUS_FRACTION = 0.10
    private const val SURPLUS_MAX_KCAL = 300.0
    private const val ENERGY_FLOOR_MALE = 1500.0
    private const val ENERGY_FLOOR_FEMALE = 1200.0
    private const val ENERGY_BAND = 0.05

    private const val PROTEIN_CEILING_PER_KG = 2.2
    private const val PROTEIN_CEILING_MARGIN = 1.25
    private const val PROTEIN_RDA_PER_KG = 0.8
    private const val KCAL_PER_G_PROTEIN = 4.0
    private const val KCAL_PER_G_CARBS = 4.0
    private const val KCAL_PER_G_FAT = 9.0
    private const val FAT_MIN_FRACTION = 0.20
    private const val FAT_MAX_FRACTION = 0.35
    private const val CARBS_MIN_G = 130.0
    private const val FIBER_G_PER_1000_KCAL = 14.0

    private const val REFERENCE_ENERGY_KCAL = 2000.0
    private const val REFERENCE_PROTEIN_G = 60.0

    private const val MINOR_NOTE =
        "Este app é feito para adultos. Para menores de 18 anos não há déficit nem superávit, e as " +
            "referências de vitaminas e minerais usadas são as de adulto. Procure um profissional de saúde."

    private const val DISCLAIMER =
        "Estas metas são uma estimativa geral e não substituem a orientação de nutricionista ou médico."

    /**
     * @param today dia da conta; a idade sai daqui. É parâmetro para a conta não depender do
     * relógio.
     */
    fun calculate(profile: Profile, today: LocalDate): TargetPlan {
        val account = Account()
        val weight = plausible(profile.weightKg, WEIGHT_KG, "O peso informado", "kg", account)
        val height = plausible(profile.heightCm, HEIGHT_CM, "A altura informada", "cm", account)
        val age = age(profile.birthDate, today, account)
        val sex = profile.sex

        val birthDate = profile.birthDate
        val personal = weight != null && height != null && age != null && sex != null && birthDate != null
        if (weight != null && height != null && age != null && sex != null && birthDate != null) {
            account.personal(profile, weight, height, age, sex, birthDate, today)
        } else {
            val missing = buildList {
                if (weight == null) add("peso")
                if (height == null) add("altura")
                if (age == null) add("data de nascimento")
                if (sex == null) add("sexo")
            }
            account.reference(missing, sex, age, profile.menuStyle)
        }
        account.notes += SafetyNote(DISCLAIMER, limited = false)

        val targets = Nutrients.all.map { nutrient ->
            account.targets[nutrient] ?: error("Meta de ${nutrient.id} não foi calculada.")
        }
        return TargetPlan(targets, account.steps, account.notes, usedDefaults = !personal)
    }

    // ---------- entrada ----------

    /** O valor, ou `null` (com aviso) se estiver fora da faixa plausível. */
    private fun plausible(
        value: Double?,
        range: ClosedFloatingPointRange<Double>,
        what: String,
        unit: String,
        account: Account,
    ): Double? {
        if (value == null) return null
        if (value in range) return value
        val shown = if (value.isFinite()) " (${n(value)} $unit)" else ""
        account.notes += SafetyNote(
            "$what$shown está fora da faixa aceita, de ${n(range.start)} a ${n(range.endInclusive)} $unit, " +
                "e não entrou na conta.",
            limited = true,
        )
        return null
    }

    /** Anos completos, ou `null` (com aviso) se a data não der uma idade plausível. */
    private fun age(birthDate: LocalDate?, today: LocalDate, account: Account): Int? {
        if (birthDate == null) return null
        if (birthDate.isAfter(today)) {
            account.notes += SafetyNote("A data de nascimento está no futuro e não entrou na conta.", limited = true)
            return null
        }
        val years = Period.between(birthDate, today).years
        if (years in AGE_YEARS) return years
        account.notes += SafetyNote(
            "A idade pela data de nascimento (${years(years)}) está fora da faixa aceita, " +
                "de ${AGE_YEARS.first} a ${AGE_YEARS.last} anos, e não entrou na conta.",
            limited = true,
        )
        return null
    }

    private fun fatMaxFraction(style: MenuStyle): Double =
        if (style == MenuStyle.LOW_CARB) MenuStyle.LOW_CARB_FAT_MAX_FRACTION else FAT_MAX_FRACTION

    private fun carbsMin(style: MenuStyle): Double =
        if (style == MenuStyle.LOW_CARB) MenuStyle.LOW_CARB_MIN_GRAMS else CARBS_MIN_G

    private fun percent(fraction: Double): String = "${Math.round(fraction * 100)}%"

    private fun activityFactor(trainingDays: Int): Double = when (trainingDays) {
        0 -> 1.2
        in 1..3 -> 1.375
        in 4..5 -> 1.55
        else -> 1.725
    }

    private fun proteinPerKg(goal: Goal): Double = when (goal) {
        Goal.MAINTAIN -> 1.6
        Goal.LOSE_FAT -> 2.0
        Goal.GAIN_MUSCLE -> 1.8
    }

    // ---------- a conta ----------

    private class Account {
        val steps = mutableListOf<CalcStep>()
        val notes = mutableListOf<SafetyNote>()
        val targets = LinkedHashMap<Nutrient, NutrientConstraint>()

        fun step(title: String, formula: String, result: String) {
            steps += CalcStep(title, formula, result)
        }

        fun target(nutrient: Nutrient, min: Double? = null, max: Double? = null) {
            targets[nutrient] = NutrientConstraint(nutrient.id, min, max)
        }

        fun personal(
            profile: Profile,
            weight: Double,
            height: Double,
            age: Int,
            sex: Sex,
            birthDate: LocalDate,
            today: LocalDate,
        ) {
            val days = profile.trainingDays.coerceIn(0, 7)
            val meters = height / 100.0
            val metersText = "${PtBrNumbers.decimals(meters, 2, 3)} m"

            step("Idade", "De ${date(birthDate)} até ${date(today)}", years(age))

            val bmi = round1(weight / (meters * meters))
            step("IMC", "${n(weight)} kg ÷ ($metersText × $metersText)", PtBrNumbers.fixed(bmi, 1))

            val sexTerm = if (sex == Sex.MALE) 5.0 else -161.0
            val bmr = whole(10.0 * weight + 6.25 * height - 5.0 * age + sexTerm)
            step(
                "Gasto em repouso (Mifflin-St Jeor)",
                "10 × ${n(weight)} kg + 6,25 × ${n(height)} cm − 5 × ${years(age)} " +
                    if (sex == Sex.MALE) "+ 5" else "− 161",
                kcal(bmr),
            )

            val factor = activityFactor(days)
            val total = whole(bmr * factor)
            step("Gasto total do dia", "${kcal(bmr)} × ${PtBrNumbers.number(factor, 3)} (${trainingText(days)})", kcal(total))

            // Limites seguros que trocam o objetivo.
            var goal = profile.goal
            var goalReason: String? = null
            if (age < ADULT_AGE) {
                notes += SafetyNote(MINOR_NOTE, limited = goal != Goal.MAINTAIN)
                if (goal != Goal.MAINTAIN) goalReason = "menor de 18 anos"
                goal = Goal.MAINTAIN
            } else if (goal == Goal.LOSE_FAT && bmi < BMI_UNDERWEIGHT) {
                notes += SafetyNote(
                    "O IMC de ${PtBrNumbers.fixed(bmi, 1)} está abaixo de 18,5: o déficit saiu da conta e a meta " +
                        "passou a ser manter o peso.",
                    limited = true,
                )
                goalReason = "IMC abaixo de 18,5"
                goal = Goal.MAINTAIN
            }

            val adjusted = when (goal) {
                Goal.MAINTAIN -> {
                    val reason = goalReason?.let { " ($it)" }.orEmpty()
                    step("Objetivo: manter", "Sem déficit nem superávit$reason", kcal(total))
                    total
                }
                Goal.LOSE_FAT -> {
                    val percent = whole(total * DEFICIT_FRACTION)
                    val deficit = min(percent, DEFICIT_MAX_KCAL)
                    val formula = if (percent > DEFICIT_MAX_KCAL) {
                        notes += SafetyNote(
                            "O déficit de 20% seria de ${kcal(percent)}; ficou no limite de " +
                                "${kcal(DEFICIT_MAX_KCAL)} por dia.",
                            limited = true,
                        )
                        "${kcal(total)} − ${kcal(deficit)} (20% seriam ${kcal(percent)}; o limite é " +
                            "${kcal(DEFICIT_MAX_KCAL)} por dia)"
                    } else {
                        "${kcal(total)} − ${kcal(deficit)} (20% do gasto total)"
                    }
                    step("Objetivo: perder gordura", formula, kcal(total - deficit))
                    total - deficit
                }
                Goal.GAIN_MUSCLE -> {
                    val percent = whole(total * SURPLUS_FRACTION)
                    val surplus = min(percent, SURPLUS_MAX_KCAL)
                    val formula = if (percent > SURPLUS_MAX_KCAL) {
                        notes += SafetyNote(
                            "O superávit de 10% seria de ${kcal(percent)}; ficou no limite de " +
                                "${kcal(SURPLUS_MAX_KCAL)} por dia.",
                            limited = true,
                        )
                        "${kcal(total)} + ${kcal(surplus)} (10% seriam ${kcal(percent)}; o limite é " +
                            "${kcal(SURPLUS_MAX_KCAL)} por dia)"
                    } else {
                        "${kcal(total)} + ${kcal(surplus)} (10% do gasto total)"
                    }
                    step("Objetivo: ganhar massa", formula, kcal(total + surplus))
                    total + surplus
                }
            }

            // Piso de energia.
            val absoluteFloor = if (sex == Sex.MALE) ENERGY_FLOOR_MALE else ENERGY_FLOOR_FEMALE
            val energyFloor = max(bmr, absoluteFloor)
            val raised = adjusted < energyFloor
            val energy = if (raised) energyFloor else adjusted
            if (raised) {
                notes += SafetyNote(
                    "A meta de energia subiu de ${kcal(adjusted)} para ${kcal(energyFloor)}: ela nunca fica abaixo " +
                        "do gasto em repouso nem de ${kcal(absoluteFloor)}.",
                    limited = true,
                )
            }
            step(
                "Piso de segurança da energia",
                "O maior entre o gasto em repouso (${kcal(bmr)}) e ${kcal(absoluteFloor)}",
                if (raised) {
                    "${kcal(energyFloor)}: a meta subiu de ${kcal(adjusted)} até o piso"
                } else {
                    "${kcal(energyFloor)}: a meta de ${kcal(adjusted)} não fica abaixo"
                },
            )

            val bandMin = whole(energy * (1 - ENERGY_BAND))
            val energyMin = max(bandMin, energyFloor)
            val energyMax = whole(energy * (1 + ENERGY_BAND))
            step(
                "Energia",
                "De −5% a +5% de ${kcal(energy)}" + if (bandMin < energyFloor) ", sem descer abaixo do piso" else "",
                "${whole0(energyMin)} a ${kcal(energyMax)}",
            )
            target(Nutrients.ENERGY, energyMin, energyMax)

            // Proteína.
            val proteinWeight = if (bmi > BMI_OBESITY) {
                val reference = round1(BMI_REFERENCE * meters * meters)
                step(
                    "Peso usado na proteína",
                    "IMC acima de 30: entra o peso de IMC 25 na mesma altura, 25 × $metersText × $metersText",
                    "${n(reference)} kg",
                )
                reference
            } else {
                weight
            }
            val perKg = proteinPerKg(goal)
            var proteinMin = whole(perKg * proteinWeight)
            val proteinMax = whole(PROTEIN_CEILING_PER_KG * PROTEIN_CEILING_MARGIN * proteinWeight)
            step(
                "Proteína (${goal.label.lowercase()})",
                "${PtBrNumbers.fixed(perKg, 1)} g × ${n(proteinWeight)} kg",
                "${grams(proteinMin)} ou mais por dia",
            )
            step(
                "Teto de segurança da proteína",
                "2,2 g × 1,25 × ${n(proteinWeight)} kg",
                "no máximo ${grams(proteinMax)} por dia",
            )

            val style = profile.menuStyle
            val fatMin = whole(energy * FAT_MIN_FRACTION / KCAL_PER_G_FAT)
            val fatMax = whole(energy * fatMaxFraction(style) / KCAL_PER_G_FAT)
            val carbsMin = carbsMin(style)

            // Os três mínimos precisam caber na energia alvo.
            val otherKcal = carbsMin * KCAL_PER_G_CARBS + fatMin * KCAL_PER_G_FAT
            if (proteinMin * KCAL_PER_G_PROTEIN + otherKcal > energy) {
                val fits = floor((energy - otherKcal) / KCAL_PER_G_PROTEIN)
                val reduced = max(fits, whole(PROTEIN_RDA_PER_KG * proteinWeight))
                if (reduced < proteinMin) {
                    notes += SafetyNote(
                        "A proteína mínima baixou de ${grams(proteinMin)} para ${grams(reduced)} para caber na " +
                            "meta de energia junto com os mínimos de carboidrato e de gordura.",
                        limited = true,
                    )
                    step(
                        "Ajuste da proteína",
                        "O que cabe na energia: (${kcal(energy)} − ${grams(carbsMin)} de carboidrato × 4 − " +
                            "${grams(fatMin)} de gordura × 9) ÷ 4",
                        "${grams(reduced)} ou mais por dia",
                    )
                    proteinMin = reduced
                }
            }
            target(Nutrients.PROTEIN, proteinMin, proteinMax)

            macros(energy, fatMin, fatMax, style)
            micronutrients(sex, age)
        }

        /** Sem conta: valores gerais de referência. */
        fun reference(missing: List<String>, sex: Sex?, age: Int?, style: MenuStyle) {
            // Sem conta, nenhum número mudou por causa da idade; o aviso entra do mesmo jeito.
            if (age != null && age < ADULT_AGE) notes += SafetyNote(MINOR_NOTE, limited = false)
            step(
                "Valores de referência",
                "Faltou informar: ${PtBrNumbers.list(missing)}",
                "Sem esses dados não há conta. Os números abaixo são valores gerais de referência: " +
                    "não foram calculados para você.",
            )
            val energy = REFERENCE_ENERGY_KCAL
            val energyMin = whole(energy * (1 - ENERGY_BAND))
            val energyMax = whole(energy * (1 + ENERGY_BAND))
            step("Energia", "Referência de ${kcal(energy)}, de −5% a +5%", "${whole0(energyMin)} a ${kcal(energyMax)}")
            target(Nutrients.ENERGY, energyMin, energyMax)

            step("Proteína", "Mínimo de referência, sem conta pelo peso", "${grams(REFERENCE_PROTEIN_G)} ou mais por dia")
            target(Nutrients.PROTEIN, min = REFERENCE_PROTEIN_G)

            macros(
                energy,
                fatMin = whole(energy * FAT_MIN_FRACTION / KCAL_PER_G_FAT),
                fatMax = whole(energy * fatMaxFraction(style) / KCAL_PER_G_FAT),
                style = style,
            )
            micronutrients(sex, age)
        }

        /** Gordura, carboidrato e fibra, iguais com ou sem conta. O [style] muda gordura e carboidrato. */
        private fun macros(energy: Double, fatMin: Double, fatMax: Double, style: MenuStyle) {
            val lowCarb = style == MenuStyle.LOW_CARB
            step(
                "Gordura",
                "20% a ${percent(fatMaxFraction(style))} de ${kcal(energy)}, a 9 kcal por grama" +
                    if (lowCarb) " (teto mais alto por causa do pouco carboidrato)" else "",
                "${whole0(fatMin)} a ${grams(fatMax)} por dia",
            )
            target(Nutrients.FAT, fatMin, fatMax)

            if (lowCarb) {
                val carbsMax = max(whole(energy * MenuStyle.LOW_CARB_MAX_FRACTION / KCAL_PER_G_CARBS), MenuStyle.LOW_CARB_MIN_GRAMS + 30.0)
                step(
                    "Carboidrato (pouco carboidrato)",
                    "No máximo ${percent(MenuStyle.LOW_CARB_MAX_FRACTION)} de ${kcal(energy)}, a 4 kcal por grama, " +
                        "e nunca menos que ${grams(MenuStyle.LOW_CARB_MIN_GRAMS)}",
                    "${whole0(MenuStyle.LOW_CARB_MIN_GRAMS)} a ${grams(carbsMax)} por dia",
                )
                target(Nutrients.CARBS, MenuStyle.LOW_CARB_MIN_GRAMS, carbsMax)
                notes += SafetyNote(
                    "Pouco carboidrato aqui é moderado, não cetogênico: o cardápio fica com menos de " +
                        "${percent(MenuStyle.LOW_CARB_MAX_FRACTION)} da energia em carboidrato e mais gordura. " +
                        "Quem tem diabetes ou usa remédio para glicemia ou pressão deve falar com o médico antes.",
                    limited = false,
                )
            } else {
                step("Carboidrato", "Mínimo recomendado (RDA), sem máximo", "${grams(CARBS_MIN_G)} ou mais por dia")
                target(Nutrients.CARBS, min = CARBS_MIN_G)
            }
            if (style == MenuStyle.MORE_MEAT) {
                step(
                    "Mais carne",
                    "Preferência de cardápio, não meta de nutriente",
                    "pelo menos ${grams(MenuStyle.MORE_MEAT_MIN_GRAMS)} de carne pronta por dia, sem contar miúdos, se você come carne",
                )
                notes += SafetyNote(
                    "Mais carne não é dieta só de carne: verdura, fruta, fibra, vitaminas e minerais " +
                        "continuam com os mesmos mínimos.",
                    limited = false,
                )
            }

            val fiber = whole(FIBER_G_PER_1000_KCAL * energy / 1000.0)
            step("Fibra", "14 g a cada 1.000 kcal: 14 × ${whole0(energy)} ÷ 1.000", "${grams(fiber)} ou mais por dia")
            target(Nutrients.FIBER, min = fiber)
        }

        /**
         * Uma meta por linha de [ReferenceIntakes.table]. [sex] `null` = o maior mínimo entre os
         * sexos. [age] `null` = faixa de 19 a 50 anos, com o maior mínimo dela e o menor máximo de
         * todas. Menor de idade entra como adulto da primeira faixa.
         */
        private fun micronutrients(sex: Sex?, age: Int?) {
            val male = sex == Sex.MALE
            val who = when {
                sex != null && age != null && age >= ADULT_AGE -> "${person(sex)} de ${years(age)}"
                sex != null && age != null -> if (male) "homem adulto" else "mulher adulta"
                sex != null -> "${person(sex)}, sem a idade (vale a faixa de 19 a 50 anos)"
                age != null && age >= ADULT_AGE -> "adulto de ${years(age)}, o maior valor entre homem e mulher"
                else -> "adulto, o maior valor entre homem e mulher"
            }
            for (reference in ReferenceIntakes.table) {
                val min = reference.minimumFor(sex, age)
                val max = reference.ceilingFor(age)
                val basis = buildString {
                    if (min != null) {
                        append("Referência (DRI) para $who; ${reference.basis?.label ?: "mínimo"}")
                        if (age == null && reference.minimumDependsOnAge()) append(", o maior da faixa")
                        if (age == null && reference.ceiling.size > 1) append(", com o menor máximo")
                        if (max == null && reference.nutrient == Nutrients.VITAMIN_K) append("; não há máximo definido")
                    } else {
                        append("Limite (DRI) para adultos; não há mínimo na meta")
                        if (age == null && reference.ceiling.size > 1) append(", e vale o menor máximo")
                    }
                    append('.')
                    reference.note?.let { append(' ').append(it) }
                }
                micronutrient(reference, min, max, basis)
            }
            notes += SafetyNote(
                "Vitaminas e minerais seguem as ${ReferenceIntakes.SOURCE}: o mínimo é o valor recomendado " +
                    "(RDA) ou a ingestão adequada (AI), e o máximo é o limite tolerável (UL)." +
                    trackedNote(),
                limited = false,
            )
        }

        /** Frase sobre as metas que o cardápio só acompanha, ou vazio se todas são exigidas. */
        private fun trackedNote(): String {
            val tracked = ReferenceIntakes.table.filter { it.role == TargetRole.TRACKED && it.minimum.isNotEmpty() }
            if (tracked.isEmpty()) return ""
            val names = PtBrNumbers.list(tracked.map { it.nutrient.name.replaceFirstChar(Char::lowercase) })
            return " O cardápio acompanha $names sem exigir o mínimo: a conta de cada meta diz por quê."
        }

        private fun micronutrient(reference: ReferenceIntake, min: Double?, max: Double?, basis: String) {
            val nutrient = reference.nutrient
            val unit = nutrient.unit
            val tracked = reference.role == TargetRole.TRACKED && min != null
            val result = when {
                tracked && max != null -> "${n(min!!)} $unit por dia, só para acompanhar; no máximo ${n(max)} $unit por dia"
                tracked -> "${n(min!!)} $unit por dia, só para acompanhar"
                min != null && max != null -> "${n(min)} $unit ou mais, no máximo ${n(max)} $unit por dia"
                min != null -> "${n(min)} $unit ou mais por dia"
                else -> "no máximo ${n(max!!)} $unit por dia"
            }
            step(nutrient.name, basis, result)
            target(nutrient, min, max)
        }
    }

    // ---------- texto e arredondamento ----------

    /** Arredonda para inteiro, meio para cima. */
    private fun whole(value: Double): Double = Math.round(value).toDouble()

    /** Arredonda para uma casa, meio para cima. */
    private fun round1(value: Double): Double = Math.round(value * 10.0) / 10.0

    /** Número informado pela pessoa ou tabelado: até duas casas, sem zeros sobrando. */
    private fun n(value: Double): String = PtBrNumbers.number(value, 2)

    private fun whole0(value: Double): String = PtBrNumbers.number(value, 0)

    private fun kcal(value: Double): String = "${whole0(value)} kcal"

    private fun grams(value: Double): String = "${whole0(value)} g"

    private fun years(age: Int): String = if (age == 1) "1 ano" else "$age anos"

    private fun person(sex: Sex): String = if (sex == Sex.MALE) "homem" else "mulher"

    private fun date(date: LocalDate): String =
        String.format(Locale.ROOT, "%02d/%02d/%04d", date.dayOfMonth, date.monthValue, date.year)

    private fun trainingText(days: Int): String = when (days) {
        0 -> "sem treino na semana"
        1 -> "1 dia de treino por semana"
        else -> "$days dias de treino por semana"
    }
}
