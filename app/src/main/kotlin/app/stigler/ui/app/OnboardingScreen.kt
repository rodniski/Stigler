package app.stigler.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.core.model.Allergen
import app.stigler.core.model.FoodGroup
import app.stigler.core.model.Meal
import app.stigler.core.profile.MenuStyle
import app.stigler.ui.stig.BigButton
import app.stigler.ui.stig.BigButtonStyle
import app.stigler.ui.stig.Chip
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.stig.LinkButton
import app.stigler.ui.stig.Note
import app.stigler.ui.stig.RoundButton
import app.stigler.ui.stig.RoundIcon
import app.stigler.ui.stig.StatTile
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType
import java.time.LocalDate

/** Passos do onboarding, na ordem. Uma pergunta por tela. */
enum class OnboardingStep {
    WELCOME, WEIGHT, HEIGHT, BIRTH, SEX, GOAL, DAYS, ALLERGIES, AVOID, STYLE, MEALS, MATH, WORK;

    val isQuestion: Boolean get() = this in WEIGHT..MEALS

    companion object {
        val questions: List<OnboardingStep> = entries.filter { it.isQuestion }
    }
}

/**
 * Respostas em edição, como o usuário digitou. Texto vazio ou `null` = pulou a pergunta.
 * [sex] e [goal] guardam o nome do enum do núcleo.
 */
data class OnboardingAnswers(
    val weight: String = "",
    val height: String = "",
    val birth: String = "",
    val sex: String? = null,
    val goal: String? = null,
    val trainingDays: Int? = null,
    val allergens: Set<Allergen> = emptySet(),
    val avoided: Set<FoodGroup> = emptySet(),
    /** Nome de `MenuStyle`; `null` = não escolhido, vale equilibrado. */
    val style: String? = null,
    /** Refeições que a pessoa faz; nunca menos de `Meal.MIN_SELECTED`. */
    val meals: Set<Meal> = Meal.DEFAULT,
) {
    val weightKg: Double? get() = weight.replace(',', '.').toDoubleOrNull()?.takeIf { it in 30.0..300.0 }
    val heightCm: Double? get() = height.toDoubleOrNull()?.takeIf { it in 120.0..230.0 }

    /** Data de nascimento se os oito dígitos formam uma data de alguém entre 14 e 100 anos. */
    fun birthDate(today: LocalDate): LocalDate? {
        if (birth.length != 8) return null
        val date = runCatching {
            LocalDate.of(birth.substring(4, 8).toInt(), birth.substring(2, 4).toInt(), birth.substring(0, 2).toInt())
        }.getOrNull() ?: return null
        val age = java.time.Period.between(date, today).years
        return date.takeIf { age in 14..100 }
    }

    /** As respostas sem a do passo [step], para quando o usuário pula a pergunta. */
    fun cleared(step: OnboardingStep): OnboardingAnswers = when (step) {
        OnboardingStep.WEIGHT -> copy(weight = "")
        OnboardingStep.HEIGHT -> copy(height = "")
        OnboardingStep.BIRTH -> copy(birth = "")
        OnboardingStep.SEX -> copy(sex = null)
        OnboardingStep.GOAL -> copy(goal = null)
        OnboardingStep.DAYS -> copy(trainingDays = null)
        OnboardingStep.ALLERGIES -> copy(allergens = emptySet())
        OnboardingStep.AVOID -> copy(avoided = emptySet())
        OnboardingStep.STYLE -> copy(style = null)
        OnboardingStep.MEALS -> copy(meals = Meal.DEFAULT)
        else -> this
    }

    /** Verdadeiro se a pergunta deste passo foi respondida com um valor que o app aceita. */
    fun answered(step: OnboardingStep, today: LocalDate): Boolean = when (step) {
        OnboardingStep.WEIGHT -> weightKg != null
        OnboardingStep.HEIGHT -> heightCm != null
        OnboardingStep.BIRTH -> birthDate(today) != null
        OnboardingStep.SEX -> sex != null
        OnboardingStep.GOAL -> goal != null
        OnboardingStep.DAYS -> trainingDays != null
        OnboardingStep.MEALS -> meals.size >= Meal.MIN_SELECTED
        else -> true
    }
}

/** Uma linha da conta das metas. */
data class CalcLine(val title: String, val formula: String, val result: String)

/** Um aviso da conta. [limited] = um limite seguro mudou o número. */
data class PlanNote(val text: String, val limited: Boolean)

/** A conta das metas, pronta para a tela. */
data class PlanUi(
    val lines: List<CalcLine>,
    val targets: List<Pair<String, String>>,
    val notes: List<PlanNote>,
    val usedDefaults: Boolean,
)

/** Estado da montagem do plano ao fim das perguntas. */
data class SetupUi(
    val state: State = State.IDLE,
    val stageIndex: Int = 0,
    val blocking: List<String> = emptyList(),
    val message: String? = null,
    val menuDays: Int = 0,
    val weekCost: Double? = null,
    val workouts: Int = 0,
) {
    enum class State { IDLE, RUNNING, DONE, BLOCKED, FAILED }

    companion object {
        val stages = listOf("Fazendo a conta das metas", "Separando os alimentos", "Montando o cardápio da semana", "Montando a ficha de treino", "Fechando a lista de compras")
    }
}

/** Título que o Stig "fala" em cada passo. */
internal fun onboardingTitle(step: OnboardingStep, editing: Boolean): String = when (step) {
    OnboardingStep.WELCOME -> if (editing) "Vamos\nrever" else "Oi, eu sou\no Stig"
    OnboardingStep.WEIGHT -> "Quanto você\npesa?"
    OnboardingStep.HEIGHT -> "Qual a sua\naltura?"
    OnboardingStep.BIRTH -> "Quando você\nnasceu?"
    OnboardingStep.SEX -> "Sexo para\na conta"
    OnboardingStep.GOAL -> "Qual o seu\nobjetivo?"
    OnboardingStep.DAYS -> "Quantos dias\nde treino?"
    OnboardingStep.ALLERGIES -> "Alguma\nalergia?"
    OnboardingStep.AVOID -> "O que você\nnão come?"
    OnboardingStep.STYLE -> "Como você\nprefere comer?"
    OnboardingStep.MEALS -> "Quais refeições\nvocê faz?"
    OnboardingStep.MATH -> "A conta"
    OnboardingStep.WORK -> "Montando"
}

private fun hint(step: OnboardingStep): String = when (step) {
    OnboardingStep.WEIGHT -> "Em quilos. Entra na conta das calorias e da proteína."
    OnboardingStep.HEIGHT -> "Em centímetros."
    OnboardingStep.BIRTH -> "Dia, mês e ano. A idade entra na conta das calorias."
    OnboardingStep.SEX -> "O gasto de calorias e as metas de ferro, zinco e outros nutrientes mudam conforme o sexo. Só uso para essa conta."
    OnboardingStep.GOAL -> "Perder gordura usa um déficit moderado. Nada de dieta agressiva."
    OnboardingStep.DAYS -> "Por semana. A ficha de treino e o gasto de calorias saem daqui."
    OnboardingStep.ALLERGIES -> "O que você marcar nunca entra no cardápio. Pode marcar mais de um."
    OnboardingStep.AVOID -> "Marque grupos inteiros. Um alimento sozinho você bane depois, direto no cardápio."
    OnboardingStep.STYLE -> "Muda o jeito do cardápio. As metas de calorias, proteína, fibra, vitaminas e minerais valem nos três."
    OnboardingStep.MEALS -> "O cardápio do dia é dividido só entre as que você marcar. $MEALS_MINIMUM"
    else -> ""
}

/** Por que o valor digitado não serve, ou `null` se está vazio, incompleto ou certo. */
private fun rangeProblem(step: OnboardingStep, a: OnboardingAnswers, today: LocalDate): String? = when (step) {
    OnboardingStep.WEIGHT -> if (a.weight.isNotEmpty() && a.weightKg == null && a.weight.replace(',', '.').toDoubleOrNull()?.let { it >= 10.0 } != false) "O app aceita de 30 a 300 kg." else null
    OnboardingStep.HEIGHT -> if (a.height.length == 3 && a.heightCm == null) "O app aceita de 120 a 230 cm." else null
    OnboardingStep.BIRTH -> if (a.birth.length == 8 && a.birthDate(today) == null) "Essa data não existe ou dá uma idade fora de 14 a 100 anos." else null
    else -> null
}

/** Aviso curto de valor fora da faixa. Ocupa o mesmo espaço vazio, para a tela não pular. */
@Composable
private fun RangeWarning(text: String?) {
    Text(
        text ?: " ",
        style = StigType.label,
        color = StigColors.ink,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (text != null) Modifier.background(StigColors.sun, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp) else Modifier.padding(vertical = 5.dp)),
    )
}

private val styleOptions = listOf(
    MenuStyle.BALANCED to "O mais barato que fecha as metas, com um pouco de tudo.",
    MenuStyle.MORE_MEAT to "Pelo menos ${MenuStyle.MORE_MEAT_MIN_GRAMS.toInt()} g de carne pronta por dia, sem contar miúdos. Verdura, fruta e fibra continuam no prato. Costuma sair mais caro.",
    MenuStyle.LOW_CARB to "Carboidrato até ${Math.round(MenuStyle.LOW_CARB_MAX_FRACTION * 100)}% das calorias e mais gordura. É moderado, não cetogênico.",
)

/** Por que não dá para ficar com uma refeição só. */
internal const val MEALS_MINIMUM = "Fique com pelo menos duas, para a comida do dia não ir toda num prato só."

/**
 * As seis refeições, na ordem do dia, para marcar as que a pessoa faz. Tocar numa marcada tira,
 * a não ser que só sobrem `Meal.MIN_SELECTED`.
 */
@Composable
internal fun MealPicker(selected: Set<Meal>, onChange: (Set<Meal>) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Meal.entries.chunked(2).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { meal ->
                    val on = meal in selected
                    Chip(
                        meal.label,
                        { if (!on) onChange(selected + meal) else if (selected.size > Meal.MIN_SELECTED) onChange(selected - meal) },
                        Modifier.weight(1f),
                        selected = on,
                    )
                }
            }
        }
    }
}

private val goalLabels = listOf("LOSE_FAT" to "Perder gordura", "MAINTAIN" to "Manter", "GAIN_MUSCLE" to "Ganhar massa")
private val sexLabels = listOf("MALE" to "Masculino", "FEMALE" to "Feminino")
private val meatGroups = setOf(FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.MIUDOS, FoodGroup.PEIXES)
private val avoidable = listOf(
    FoodGroup.CARNE_BOVINA, FoodGroup.CARNE_SUINA, FoodGroup.AVES, FoodGroup.MIUDOS, FoodGroup.PEIXES,
    FoodGroup.OVOS, FoodGroup.LATICINIOS, FoodGroup.OLEAGINOSAS,
)

/**
 * Onboarding: o Stig faz uma pergunta por tela e, no fim, mostra a conta e monta o plano.
 * Toda pergunta pode ser pulada; o que faltar entra com valor de referência, avisado na conta.
 */
@Composable
internal fun ColumnScope.OnboardingScreen(
    stage: Modifier,
    step: OnboardingStep,
    answers: OnboardingAnswers,
    today: LocalDate,
    editing: Boolean,
    plan: PlanUi?,
    setup: SetupUi,
    onAnswers: (OnboardingAnswers) -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onSkipAll: () -> Unit,
    onBuild: () -> Unit,
    onAdjust: () -> Unit,
    onFinish: () -> Unit,
    onClose: (() -> Unit)?,
) {
    val questionIndex = OnboardingStep.questions.indexOf(step)
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp).height(50.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            step == OnboardingStep.WELCOME && onClose != null -> RoundButton(RoundIcon.CLOSE, "Fechar sem mudar nada", onClose)
            step != OnboardingStep.WELCOME && step != OnboardingStep.WORK -> RoundButton(RoundIcon.BACK, "Voltar uma pergunta", onBack)
            else -> Spacer(Modifier.width(50.dp))
        }
        Spacer(Modifier.weight(1f))
        if (questionIndex >= 0) {
            val total = OnboardingStep.questions.size
            Text(
                "${questionIndex + 1} de $total",
                style = StigType.label,
                color = StigColors.ink,
                modifier = Modifier.clearAndSetSemantics { contentDescription = "Pergunta ${questionIndex + 1} de $total" },
            )
            Spacer(Modifier.width(6.dp))
            LinkButton("Pular", {
                onAnswers(answers.cleared(step))
                onNext()
            })
        }
    }

    val compact = step == OnboardingStep.MATH || step == OnboardingStep.WEIGHT || step == OnboardingStep.HEIGHT || step == OnboardingStep.BIRTH
    Spacer(stage.fillMaxWidth().height(if (step == OnboardingStep.MATH) 96.dp else if (compact) 132.dp else 190.dp))

    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val title = when {
            step == OnboardingStep.WORK && setup.state == SetupUi.State.DONE -> "Pronto!"
            step == OnboardingStep.WORK && setup.state == SetupUi.State.BLOCKED -> "Não fechou"
            step == OnboardingStep.WORK && setup.state == SetupUi.State.FAILED -> "Deu erro"
            else -> onboardingTitle(step, editing)
        }
        DisplayText(title, fontSize = if (compact) 34.sp else 42.sp, textAlign = TextAlign.Center)
    }

    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val small = StigType.body.copy(fontSize = 13.5.sp)
        when (step) {
            OnboardingStep.WELCOME -> {
                Text(
                    if (editing) {
                        "Mude o que quiser. No fim eu refaço a conta e monto o plano de novo."
                    } else {
                        "Eu monto seu cardápio, sua lista de compras e sua ficha de treino. São dez perguntas rápidas, e dá para pular qualquer uma."
                    },
                    style = StigType.body.copy(fontSize = 15.sp),
                    color = StigColors.ink,
                    textAlign = TextAlign.Center,
                )
                Note("Suas respostas ficam só neste aparelho. O app funciona sem internet e não tem cadastro.")
            }
            OnboardingStep.WEIGHT -> {
                NumberReadout(answers.weight.ifEmpty { "–" }, "kg")
                Text(hint(step), style = small, color = StigColors.ink, textAlign = TextAlign.Center)
                RangeWarning(rangeProblem(step, answers, today))
                NumberPad(answers.weight, { onAnswers(answers.copy(weight = it)) }, decimal = true, maxLength = 5)
            }
            OnboardingStep.HEIGHT -> {
                NumberReadout(answers.height.ifEmpty { "–" }, "cm")
                Text(hint(step), style = small, color = StigColors.ink, textAlign = TextAlign.Center)
                RangeWarning(rangeProblem(step, answers, today))
                NumberPad(answers.height, { onAnswers(answers.copy(height = it)) }, decimal = false, maxLength = 3)
            }
            OnboardingStep.BIRTH -> {
                NumberReadout(maskDate(answers.birth), "")
                Text(hint(step), style = small, color = StigColors.ink, textAlign = TextAlign.Center)
                RangeWarning(rangeProblem(step, answers, today))
                NumberPad(answers.birth, { onAnswers(answers.copy(birth = it)) }, decimal = false, maxLength = 8)
            }
            OnboardingStep.SEX -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    sexLabels.forEach { (key, label) ->
                        Chip(label, { onAnswers(answers.copy(sex = if (answers.sex == key) null else key)) }, Modifier.weight(1f), selected = answers.sex == key)
                    }
                }
                Text(hint(step), style = small, color = StigColors.ink, textAlign = TextAlign.Center)
            }
            OnboardingStep.GOAL -> {
                goalLabels.forEach { (key, label) ->
                    Chip(label, { onAnswers(answers.copy(goal = key)) }, Modifier.fillMaxWidth(), selected = answers.goal == key)
                }
                Text(hint(step), style = small, color = StigColors.ink, textAlign = TextAlign.Center)
            }
            OnboardingStep.DAYS -> {
                for (row in listOf(0..3, 4..7)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { n ->
                            Chip("$n", { onAnswers(answers.copy(trainingDays = n)) }, Modifier.weight(1f), selected = answers.trainingDays == n)
                        }
                    }
                }
                Text(hint(step), style = small, color = StigColors.ink, textAlign = TextAlign.Center)
            }
            OnboardingStep.ALLERGIES -> {
                Allergen.entries.chunked(2).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.forEach { a ->
                            val on = a in answers.allergens
                            Chip(shortLabel(a), { onAnswers(answers.copy(allergens = if (on) answers.allergens - a else answers.allergens + a)) }, Modifier.weight(1f), selected = on)
                        }
                        if (line.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Text(hint(step), style = small, color = StigColors.ink, textAlign = TextAlign.Center)
            }
            OnboardingStep.STYLE -> {
                val noMeat = answers.avoided.containsAll(meatGroups)
                styleOptions.forEach { (style, text) ->
                    val picked = (answers.style ?: MenuStyle.BALANCED.name) == style.name
                    Chip(style.label, { onAnswers(answers.copy(style = style.name)) }, Modifier.fillMaxWidth(), selected = picked)
                    if (picked) {
                        Text(
                            if (style == MenuStyle.MORE_MEAT && noMeat) "Você marcou que não come carne: o cardápio sai sem carne mesmo assim." else text,
                            style = small,
                            color = StigColors.ink,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Text(hint(step), style = small, color = StigColors.ink, textAlign = TextAlign.Center)
            }
            OnboardingStep.MEALS -> {
                MealPicker(answers.meals) { onAnswers(answers.copy(meals = it)) }
                Text(hint(step), style = small, color = StigColors.ink, textAlign = TextAlign.Center)
            }
            OnboardingStep.AVOID -> {
                val vegetarian = answers.avoided.containsAll(meatGroups)
                val vegan = vegetarian && FoodGroup.OVOS in answers.avoided && FoodGroup.LATICINIOS in answers.avoided
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(
                        "Vegetariano",
                        { onAnswers(answers.copy(avoided = if (vegetarian) answers.avoided - meatGroups else answers.avoided + meatGroups)) },
                        Modifier.weight(1f),
                        selected = vegetarian,
                    )
                    Chip(
                        "Vegano",
                        {
                            val all = meatGroups + FoodGroup.OVOS + FoodGroup.LATICINIOS
                            onAnswers(answers.copy(avoided = if (vegan) answers.avoided - all else answers.avoided + all))
                        },
                        Modifier.weight(1f),
                        selected = vegan,
                    )
                }
                avoidable.chunked(2).forEach { line ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.forEach { g ->
                            val on = g in answers.avoided
                            Chip(shortLabel(g), { onAnswers(answers.copy(avoided = if (on) answers.avoided - g else answers.avoided + g)) }, Modifier.weight(1f), selected = on)
                        }
                    }
                }
                Text(hint(step), style = small, color = StigColors.ink, textAlign = TextAlign.Center)
            }
            OnboardingStep.MATH -> if (plan == null) Text("Fazendo a conta…", style = StigType.body, color = StigColors.ink) else PlanDetails(plan)
            OnboardingStep.WORK -> WorkContent(setup)
            else -> Unit
        }
    }

    Column(
        Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (step) {
            OnboardingStep.WELCOME -> {
                BigButton(if (editing) "Rever as respostas" else "Começar", onClick = onNext)
                if (!editing) BigButton("Pular tudo e montar com o padrão", onClick = onSkipAll, style = BigButtonStyle.ALT)
            }
            OnboardingStep.MATH -> {
                BigButton("Montar meu plano", onClick = onBuild, enabled = plan != null)
                BigButton("Mudar respostas", onClick = onAdjust, style = BigButtonStyle.ALT)
            }
            OnboardingStep.WORK -> when (setup.state) {
                SetupUi.State.DONE -> BigButton("Ver meu dia", onClick = onFinish)
                SetupUi.State.BLOCKED, SetupUi.State.FAILED -> {
                    BigButton("Mudar respostas", onClick = onAdjust)
                    BigButton("Tentar de novo", onClick = onBuild, style = BigButtonStyle.ALT)
                    BigButton("Entrar assim mesmo", onClick = onFinish, style = BigButtonStyle.ALT)
                }
                else -> BigButton("Montando…", onClick = {}, enabled = false)
            }
            else -> {
                val ok = answers.answered(step, today)
                val optional = step == OnboardingStep.ALLERGIES || step == OnboardingStep.AVOID
                val empty = when (step) {
                    OnboardingStep.ALLERGIES -> answers.allergens.isEmpty()
                    OnboardingStep.AVOID -> answers.avoided.isEmpty()
                    else -> false
                }
                BigButton(
                    when {
                        optional && empty && step == OnboardingStep.ALLERGIES -> "Nenhuma"
                        optional && empty -> "Como de tudo"
                        else -> "Continuar"
                    },
                    onClick = onNext,
                    enabled = ok,
                )
            }
        }
    }
}

/** Rótulos que cabem em meia largura de tela. */
private fun shortLabel(a: Allergen): String = when (a) {
    Allergen.CRUSTACEOS -> "Frutos do mar"
    Allergen.CASTANHAS -> "Castanhas"
    else -> a.label
}

private fun shortLabel(g: FoodGroup): String = when (g) {
    FoodGroup.PEIXES -> "Peixes"
    FoodGroup.OLEAGINOSAS -> "Castanhas"
    FoodGroup.LATICINIOS -> "Leite e queijos"
    else -> g.label
}

private fun maskDate(digits: String): String {
    val d = digits.padEnd(8, '_')
    return "${d.substring(0, 2)}/${d.substring(2, 4)}/${d.substring(4, 8)}"
}

@Composable
private fun NumberReadout(value: String, unit: String) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        DisplayText(value, fontSize = 50.sp, color = StigColors.cream, maxLines = 1)
        if (unit.isNotEmpty()) Text(unit, style = StigType.label.copy(fontSize = 18.sp), color = StigColors.ink, modifier = Modifier.padding(bottom = 9.dp))
    }
}

/** Teclado próprio: teclas grandes e nada de teclado do sistema cobrindo o Stig. */
@Composable
internal fun NumberPad(value: String, onChange: (String) -> Unit, decimal: Boolean, maxLength: Int, keyColor: Color = StigColors.creamPill, decimals: Int = 1) {
    fun press(key: String) {
        when (key) {
            "apagar" -> onChange(value.dropLast(1))
            "," -> if (decimal && value.isNotEmpty() && ',' !in value && value.length < maxLength - 1) onChange("$value,")
            else -> {
                val afterComma = value.substringAfter(',', "")
                if (value.length < maxLength && afterComma.length < decimals || ',' !in value && value.length < maxLength) onChange(value + key)
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(if (decimal) "," else "", "0", "apagar")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key ->
                    if (key.isEmpty()) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        val description = if (key == "apagar") "Apagar" else if (key == ",") "Vírgula" else key
                        Box(
                            Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(26.dp))
                                .background(keyColor)
                                .clickable(role = Role.Button, onClickLabel = description) { press(key) }
                                .clearAndSetSemantics {
                                    contentDescription = description
                                    role = Role.Button
                                    onClick(label = description) {
                                        press(key)
                                        true
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (key == "apagar") "⌫" else key, style = StigType.button.copy(fontSize = 21.sp), color = StigColors.ink)
                        }
                    }
                }
            }
        }
    }
}

/** A conta das metas: avisos, cada etapa com a fórmula, e as metas do dia. */
@Composable
internal fun ColumnScope.PlanDetails(plan: PlanUi) {
    if (plan.usedDefaults) {
        Note("Faltou dado para a conta completa. O que faltou entrou com valor de referência para adulto, que não é calculado para você. Dá para completar depois em Ajustes.")
    }
    plan.notes.filter { it.limited }.forEach { Note("Limite seguro: ${it.text}") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        plan.lines.forEach { line ->
            Column {
                val bold = StigType.body.copy(fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.W900)
                // Resultado curto vai ao lado do título; texto longo vai embaixo, na largura toda.
                val short = line.result.length <= 14
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(line.title, style = StigType.label, color = StigColors.ink, modifier = Modifier.weight(1f))
                    if (short) Text(line.result, style = bold, color = StigColors.ink)
                }
                if (line.formula.isNotBlank()) Text(line.formula, style = StigType.body.copy(fontSize = 12.5.sp), color = StigColors.ink)
                if (!short) Text(line.result, style = bold.copy(fontSize = 14.sp), color = StigColors.ink)
            }
        }
    }
    DisplayText("Metas do dia", fontSize = 22.sp)
    plan.targets.chunked(2).forEach { line ->
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            line.forEachIndexed { i, (label, value) ->
                StatTile(value, label, StigColors.food(plan.targets.indexOf(line[i]) + 2), Modifier.weight(1f))
            }
            if (line.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    plan.notes.filter { !it.limited }.forEach {
        Text(it.text, style = StigType.body.copy(fontSize = 12.5.sp), color = StigColors.ink)
    }
}

@Composable
private fun WorkContent(setup: SetupUi) {
    when (setup.state) {
        SetupUi.State.DONE -> {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                StatTile("${setup.menuDays} dias", "de cardápio", StigColors.sun, Modifier.weight(1f))
                StatTile(setup.weekCost?.let { "R$ ${Math.round(it)}" } ?: "sem dado", "na semana, estimado", StigColors.food(5), Modifier.weight(1f))
                StatTile("${setup.workouts}", if (setup.workouts == 1) "treino" else "treinos", StigColors.food(6), Modifier.weight(1f))
            }
            Note("Os preços são estimados, só para dar uma noção. As metas e a ficha são gerais: não substituem nutricionista, médico ou professor.")
        }
        SetupUi.State.BLOCKED -> {
            Text(
                "Não existe cardápio que feche todas as metas com os alimentos que sobraram. Eu não afrouxo meta escondido. O que travou:",
                style = StigType.body,
                color = StigColors.ink,
            )
            setup.blocking.forEach { Note(it) }
            Text(
                "Liberar algum alimento que você cortou costuma resolver. A ficha de treino já está pronta.",
                style = StigType.body.copy(fontSize = 13.sp),
                color = StigColors.ink,
            )
        }
        SetupUi.State.FAILED -> Note(setup.message ?: "Não consegui montar o plano.")
        else -> {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SetupUi.stages.forEachIndexed { i, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(30.dp)) {
                            Text(if (i < setup.stageIndex) "✓" else if (i == setup.stageIndex) "→" else "·", style = StigType.label.copy(fontSize = 17.sp), color = StigColors.ink)
                        }
                        Text(
                            label,
                            style = StigType.body.copy(fontSize = 15.sp, fontWeight = if (i == setup.stageIndex) androidx.compose.ui.text.font.FontWeight.W900 else null),
                            color = StigColors.ink,
                        )
                    }
                }
            }
        }
    }
}
