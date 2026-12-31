package app.stigler.widget

import android.content.Context
import app.stigler.R
import app.stigler.core.model.Nutrients
import app.stigler.core.today.NextMeal
import app.stigler.core.today.ProteinToday
import app.stigler.core.today.TodaySummary
import app.stigler.ui.app.grams
import app.stigler.ui.app.num
import app.stigler.ui.app.toUi
import app.stigler.ui.stig.RayUi

/** A proteína em texto: [amount] em destaque, [rest] mais apagado ("82" e " / 164 g"). */
internal data class ProteinText(val label: String, val amount: String, val rest: String = "")

/** O arco da proteína em volta do Stig. */
internal sealed interface ProteinArc {
    /** Sem arco: não há meta, ou ainda não há dia para mostrar. */
    data object None : ProteinArc

    /** Sem dado: contorno tracejado, nunca um arco vazio (que pareceria zero). */
    data object NoData : ProteinArc

    /** [closed]: meta fechada, o arco fica amarelo como um raio fechado. */
    data class Progress(val fraction: Float, val closed: Boolean) : ProteinArc
}

/**
 * Tudo o que o desenho do widget mostra, já em texto. As regras do dia ficam no módulo core
 * ([TodaySummary]); aqui só se escolhem as palavras.
 *
 * @property title título em caixa alta; "\n" separa as duas linhas da versão empilhada.
 * @property detail texto de apoio: os alimentos da refeição (cada um num bloco que não quebra) ou uma dica.
 * @property footer linha de baixo (treino de hoje); [streak] vai na mesma linha, à direita.
 * @property description o mesmo conteúdo em frases, para o leitor de tela.
 */
internal data class TodayWidgetModel(
    val title: String,
    val detail: String?,
    val protein: ProteinText?,
    val footer: String?,
    val streak: String?,
    val rays: List<RayUi>,
    val arc: ProteinArc,
    val happy: Boolean,
    val full: Boolean,
    val description: String,
) {
    companion object {
        /** Espaço que não quebra: mantém "Frango 150 g" inteiro na mesma linha. */
        private const val NBSP = '\u00A0'

        fun of(context: Context, summary: TodaySummary): TodayWidgetModel = when (summary) {
            TodaySummary.NotReady -> notReady(context)
            is TodaySummary.Ready -> ready(context, summary)
        }

        private fun String.oneLine() = replace('\n', ' ')

        private fun notReady(context: Context): TodayWidgetModel {
            val title = context.getString(R.string.widget_comecar)
            val hint = context.getString(R.string.widget_abrir)
            return TodayWidgetModel(
                title = title,
                detail = hint,
                protein = null,
                footer = context.getString(R.string.widget_tocar),
                streak = null,
                rays = emptyList(),
                arc = ProteinArc.None,
                happy = false,
                full = false,
                description = "${context.getString(R.string.app_name)}. ${title.oneLine()}. $hint",
            )
        }

        private fun ready(context: Context, s: TodaySummary.Ready): TodayWidgetModel {
            val res = context.resources
            val rays = s.rays.map { it.toUi() }
            val spoken = ArrayList<String>()
            val title: String
            val detail: String?
            when (val next = s.next) {
                NextMeal.NoMenu -> {
                    title = context.getString(R.string.widget_sem_cardapio)
                    detail = context.getString(R.string.widget_sem_cardapio_dica)
                    spoken += "${title.oneLine()}. $detail"
                }
                NextMeal.AllLogged -> {
                    title = context.getString(R.string.widget_dia_registrado)
                    // As mesmas palavras do título do início do app.
                    val missing = rays.count { it.pending }
                    detail = when {
                        s.full -> context.getString(R.string.widget_sol_inteiro)
                        missing > 0 -> res.getQuantityString(R.plurals.widget_faltam_raios, missing, missing)
                        else -> null
                    }
                    spoken += listOfNotNull("${title.oneLine()}.", detail).joinToString(" ")
                }
                is NextMeal.Pending -> {
                    // "Lanche da manhã" e parecidos podem quebrar em duas linhas no desenho.
                    title = next.meal.label.replaceFirst(" da ", "\nda ")
                    val foods = next.foods.map { "${it.name} ${grams(it.grams)}" }
                    val dish = next.dish
                    // O nome do prato, como na tela da refeição; sem receita, os alimentos.
                    detail = dish ?: (
                        foods.joinToString(", ") { it.replace(' ', NBSP) } +
                            if (next.more > 0) " " + context.getString(R.string.widget_mais, next.more) else ""
                        )
                    // Para o leitor de tela vai tudo: o prato e do que ele é feito.
                    spoken += context.getString(R.string.widget_fala_proxima, title.oneLine()) + " " + (if (dish != null) "$dish: " else "") +
                        (foods + listOfNotNull(if (next.more > 0) context.getString(R.string.widget_fala_mais, next.more) else null))
                            .joinToString(", ") + "."
                }
            }
            spoken += proteinSpoken(context, s.protein)
            val workout = s.workout
            val footer = when {
                workout == null -> context.getString(R.string.widget_descanso)
                workout.done -> context.getString(R.string.widget_treino_feito, workout.name)
                else -> context.getString(R.string.widget_treino_por_fazer, workout.name)
            }
            spoken += when {
                workout == null -> context.getString(R.string.widget_fala_descanso)
                workout.done -> context.getString(R.string.widget_fala_treino_feito, workout.name)
                else -> context.getString(R.string.widget_fala_treino_por_fazer, workout.name)
            }
            if (s.streakWeeks > 0) spoken += res.getQuantityString(R.plurals.widget_fala_sequencia, s.streakWeeks, s.streakWeeks)
            val fraction = s.protein.fraction
            return TodayWidgetModel(
                title = title,
                detail = detail,
                protein = proteinText(context, s.protein),
                footer = footer,
                streak = if (s.streakWeeks > 0) context.getString(R.string.widget_sequencia, s.streakWeeks) else null,
                rays = rays,
                arc = when {
                    fraction != null -> ProteinArc.Progress(fraction.coerceIn(0f, 1f), closed = fraction >= 1f)
                    // Há cardápio e nenhum dado de proteína no que foi comido: tracejado.
                    s.protein.amount == null && rays.isNotEmpty() -> ProteinArc.NoData
                    else -> ProteinArc.None
                },
                // A festa do início do app quando o dia fecha, parada.
                happy = s.next == NextMeal.AllLogged,
                full = s.full,
                description = "${context.getString(R.string.app_name)}, ${context.getString(R.string.widget_nome).lowercase()}. " +
                    spoken.joinToString(" "),
            )
        }

        private fun proteinText(context: Context, protein: ProteinToday): ProteinText {
            val amount = protein.amount
            val min = protein.min
            // Com dado faltando em algum alimento, a soma é só um piso.
            val label = context.getString(if (amount != null && protein.incomplete) R.string.widget_proteina_rotulo_piso else R.string.widget_proteina_rotulo)
            return when {
                amount == null -> ProteinText(label, context.getString(R.string.widget_sem_dado))
                min == null -> ProteinText(label, num(amount), context.getString(R.string.widget_proteina_g))
                else -> ProteinText(label, num(amount), context.getString(R.string.widget_proteina_de, num(min)))
            }
        }

        private fun proteinSpoken(context: Context, protein: ProteinToday): String {
            val amount = protein.amount
            val min = protein.min
            return when {
                amount == null -> context.getString(R.string.widget_fala_proteina_sem_dado)
                min == null && protein.incomplete -> context.getString(R.string.widget_fala_proteina_sem_meta_piso, num(amount))
                min == null -> context.getString(R.string.widget_fala_proteina_sem_meta, num(amount))
                protein.incomplete -> context.getString(R.string.widget_fala_proteina_piso, num(amount), num(min))
                else -> context.getString(R.string.widget_fala_proteina, num(amount), num(min))
            }
        }

        /**
         * Conteúdo da prévia no seletor de widgets: só texto genérico, sem nenhum valor que
         * pareça um dado de verdade.
         */
        fun sample(context: Context): TodayWidgetModel {
            fun ray(fraction: Float) = RayUi("", fraction, lit = fraction >= 1f)
            return TodayWidgetModel(
                title = context.getString(R.string.widget_previa_refeicao),
                detail = context.getString(R.string.widget_previa_alimentos),
                protein = ProteinText(context.getString(R.string.widget_proteina_rotulo), context.getString(R.string.widget_previa_proteina)),
                footer = context.getString(R.string.widget_previa_treino),
                streak = null,
                // Tantas hastes quantas são as metas do app, com um desenho que não imita dado nenhum.
                rays = List(Nutrients.all.size) { i -> ray(listOf(0.6f, 0.5f, 0.7f, 1f, 0.45f, 1f, 0.65f, 1f, 0.55f, 0.75f, 0.5f)[i % 11]) },
                arc = ProteinArc.Progress(0.5f, closed = false),
                happy = false,
                full = false,
                description = context.getString(R.string.widget_descricao),
            )
        }
    }
}
