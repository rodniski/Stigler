package app.stigler.ui.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import app.stigler.core.demo.DemoBeat
import app.stigler.core.demo.DemoExercise
import app.stigler.core.demo.DemoLibrary
import app.stigler.core.menu.Ray
import app.stigler.core.menu.RayState
import app.stigler.core.model.Nutrients
import app.stigler.core.workout.ExercisePlan
import app.stigler.core.workout.ProgressionReason
import app.stigler.core.workout.Suggestion
import app.stigler.ui.stig.RayUi
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

private val PT_BR = Locale.forLanguageTag("pt-BR")

/** "R$ 27,86", com espaço que não quebra a linha. */
internal fun money(value: Double): String = "R$\u00A0" + String.format(PT_BR, "%.2f", value)

/** Número curto: sem casas a partir de 100, uma casa abaixo disso, sem zero sobrando. */
internal fun num(value: Double): String = when {
    value >= 100 || value % 1.0 == 0.0 -> String.format(PT_BR, "%,.0f", value)
    else -> String.format(PT_BR, "%.1f", value)
}

internal fun kg(value: Double): String = if (value % 1.0 == 0.0) value.toInt().toString() else String.format(PT_BR, "%.1f", value)

internal fun grams(value: Int): String = if (value >= 1000) String.format(PT_BR, "%.1f kg", value / 1000.0) else "$value g"

internal fun weekdayShort(date: LocalDate): String = when (date.dayOfWeek) {
    DayOfWeek.MONDAY -> "Seg"
    DayOfWeek.TUESDAY -> "Ter"
    DayOfWeek.WEDNESDAY -> "Qua"
    DayOfWeek.THURSDAY -> "Qui"
    DayOfWeek.FRIDAY -> "Sex"
    DayOfWeek.SATURDAY -> "Sáb"
    else -> "Dom"
}

internal fun weekdayLong(date: LocalDate): String = when (date.dayOfWeek) {
    DayOfWeek.MONDAY -> "Segunda"
    DayOfWeek.TUESDAY -> "Terça"
    DayOfWeek.WEDNESDAY -> "Quarta"
    DayOfWeek.THURSDAY -> "Quinta"
    DayOfWeek.FRIDAY -> "Sexta"
    DayOfWeek.SATURDAY -> "Sábado"
    else -> "Domingo"
}

/** Nome de nutriente no meio de uma frase: só a inicial desce ("vitamina B12", "tiamina (B1)"). */
internal fun inSentence(name: String): String = name.replaceFirstChar { it.lowercase(PT_BR) }

/** "a, b e c"; passando de [limit] itens, "a, b, c e mais 2". */
internal fun listInSentence(items: List<String>, limit: Int): String = when {
    items.size > limit -> items.take(limit).joinToString(", ") + " e mais ${items.size - limit}"
    items.size > 1 -> items.dropLast(1).joinToString(", ") + " e " + items.last()
    else -> items.joinToString()
}

private val SHORT = mapOf(
    Nutrients.ENERGY.id to "kcal",
    Nutrients.PROTEIN.id to "Prot",
    Nutrients.CARBS.id to "Carb",
    Nutrients.FAT.id to "Gord",
    Nutrients.FIBER.id to "Fibra",
    Nutrients.VITAMIN_A.id to "Vit A",
    Nutrients.RETINOL.id to "Retinol",
    Nutrients.THIAMIN.id to "B1",
    Nutrients.RIBOFLAVIN.id to "B2",
    Nutrients.NIACIN.id to "B3",
    Nutrients.VITAMIN_B6.id to "B6",
    Nutrients.FOLATE.id to "Folato",
    Nutrients.VITAMIN_B12.id to "B12",
    Nutrients.VITAMIN_C.id to "Vit C",
    Nutrients.VITAMIN_D.id to "Vit D",
    Nutrients.VITAMIN_E.id to "Vit E",
    Nutrients.VITAMIN_K.id to "Vit K",
    Nutrients.CALCIUM.id to "Cálc",
    Nutrients.IRON.id to "Ferro",
    Nutrients.MAGNESIUM.id to "Magn",
    Nutrients.PHOSPHORUS.id to "Fósf",
    Nutrients.POTASSIUM.id to "Potás",
    Nutrients.ZINC.id to "Zinco",
    Nutrients.COPPER.id to "Cobre",
    Nutrients.MANGANESE.id to "Mang",
    Nutrients.SELENIUM.id to "Selên",
    Nutrients.SODIUM.id to "Sód",
)

/** Meta do dia para a cena. Sem dado continua sem dado: a fração fica nula, nunca zero. */
internal fun Ray.toUi(): RayUi {
    val unit = nutrient.unit
    val target = when {
        min != null && max != null -> "para a meta de ${num(min!!)} a ${num(max!!)} $unit"
        min != null -> "de ${num(min!!)} $unit"
        max != null -> "de no máximo ${num(max!!)} $unit"
        else -> unit
    }
    val text = if (state == RayState.NO_DATA || amount == null) {
        "${nutrient.name}: sem dado na tabela. Não conta como zero."
    } else {
        val status = when (state) {
            RayState.CLOSED -> "meta fechada"
            RayState.OVER -> "acima do limite"
            // Meta só acompanhada: o cardápio não promete fechar, e a tela não cobra.
            else -> if (tracked) "só para acompanhar: o cardápio não exige esse mínimo" else "ainda não fechou"
        }
        "${nutrient.name}: ${num(amount!!)} $target, $status" +
            if (incomplete) ". Algum alimento não tem esse dado, então é pelo menos isso." else ""
    }
    return RayUi(
        label = SHORT[nutrient.id] ?: nutrient.name.take(5),
        fraction = if (state == RayState.NO_DATA) null else fraction,
        lit = state == RayState.CLOSED,
        description = text,
        pending = pending || state == RayState.OVER,
        group = Nutrients.family(nutrient.id)?.label.orEmpty(),
    )
}

internal fun prescription(plan: ExercisePlan): String = buildString {
    append("${plan.sets} × ")
    append(if (plan.repMin == plan.repMax) "${plan.repMin}" else "${plan.repMin} a ${plan.repMax}")
    if (plan.timed) append(" s")
    if (plan.perSide) append(" por lado")
    val a = plan.rirMin
    val b = plan.rirMax
    if (a != null && b != null) append(" · sobrando ${if (a == b) "$a" else "$a a $b"}")
}

internal fun suggestionText(plan: ExercisePlan, s: Suggestion?, bodyweight: Boolean = false): String = when (s?.reason) {
    null -> ""
    ProgressionReason.FIRST_TIME ->
        if (bodyweight) "Primeira vez: pare com repetições sobrando." else "Primeira vez: pegue uma carga que deixe repetições sobrando."
    ProgressionReason.KEEP_LOAD_ADD_REPS -> "Mesma carga da última vez. Tente chegar a ${plan.repMax} em todas as séries."
    ProgressionReason.ALL_SETS_AT_TOP_RAISE_LOAD -> "Bateu ${plan.repMax} em todas as séries: a carga subiu."
    ProgressionReason.MISSED_BOTTOM_KEEP_OR_LOWER -> "Ficou abaixo de ${plan.repMin} na última vez: mantenha a carga, ou baixe se precisar."
}

/** Demonstração do exercício da ficha, ou da alternativa quando ela está em uso. */
internal fun demoFor(plan: ExercisePlan, alternative: Boolean): DemoExercise? =
    if (alternative) plan.alternative?.let { DemoLibrary.findAll(it).firstOrNull() } else DemoLibrary.find(plan.id, plan.name)

/** Índices estáveis de cor e forma para o bichinho de um alimento. */
internal fun colorIndex(foodId: String): Int = Math.floorMod(foodId.hashCode(), 7)

internal fun shapeIndex(foodId: String): Int = Math.floorMod(foodId.hashCode() / 7, 5)

/** Vibração do modo "Junto comigo". */
internal class Haptics(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }

    val available: Boolean get() = vibrator?.hasVibrator() == true

    private fun pulse(ms: Long) {
        runCatching { vibrator?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    fun beat(beat: DemoBeat) {
        when (beat) {
            DemoBeat.STRONG_DOWN -> pulse(90)
            DemoBeat.DOUBLE_UP -> runCatching { vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 45, 70, 45), -1)) }
            DemoBeat.TICK -> pulse(14)
            DemoBeat.HOLD -> pulse(40)
        }
    }

    fun tap() = pulse(25)
}
