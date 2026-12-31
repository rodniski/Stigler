package app.stigler.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import app.stigler.MainActivity
import app.stigler.R
import app.stigler.StiglerApp
import app.stigler.core.today.NextMeal
import app.stigler.core.today.ProteinToday
import app.stigler.core.today.TodaySummary
import app.stigler.core.today.WorkoutToday
import app.stigler.ui.app.grams
import app.stigler.ui.app.num
import app.stigler.ui.theme.StigColors
import kotlinx.coroutines.flow.map

/** Widget "Hoje": só desenha o [TodaySummary]; as regras ficam no módulo core. */
class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = (context.applicationContext as StiglerApp).repository
        val initial = repository.todaySummary()
        provideContent {
            // Enquanto a sessão do widget está viva, a atualização não repete provideGlance:
            // os dados precisam chegar por aqui.
            val changes = remember { repository.dataChanges.map { repository.todaySummary() } }
            val summary by changes.collectAsState(initial)
            Content(summary)
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

private val ink = ColorProvider(StigColors.ink)
private val accent = ColorProvider(StigColors.stig)
private val track = ColorProvider(StigColors.veil)

private val strong = TextStyle(color = ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
private val plain = TextStyle(color = ink, fontSize = 13.sp)

@Composable
private fun Content(summary: TodaySummary) {
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(ImageProvider(R.drawable.widget_background))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (summary) {
            TodaySummary.NotReady -> Text(LocalContext.current.getString(R.string.widget_abrir), style = strong)
            is TodaySummary.Ready -> Today(summary)
        }
    }
}

@Composable
private fun Today(summary: TodaySummary.Ready) {
    val context = LocalContext.current
    val size = LocalSize.current
    // Pequeno (2x2) mostra menos: um alimento só, sem sequência e sem treino se faltar altura.
    val wide = size.width >= 220.dp
    val tall = size.height >= 150.dp

    Meal(summary.next, wide, tall)
    Spacer(GlanceModifier.height(6.dp))
    Protein(summary.protein)
    if (wide || tall) {
        Spacer(GlanceModifier.height(6.dp))
        Row(GlanceModifier.fillMaxWidth()) {
            Text(workoutText(context, summary.workout), GlanceModifier.defaultWeight(), style = plain, maxLines = 1)
            if (wide && summary.streakWeeks > 0) {
                Spacer(GlanceModifier.width(8.dp))
                Text(context.getString(R.string.widget_sequencia, summary.streakWeeks), style = plain, maxLines = 1)
            }
        }
    }
}

@Composable
private fun Meal(next: NextMeal, wide: Boolean, tall: Boolean) {
    val context = LocalContext.current
    when (next) {
        NextMeal.NoMenu -> Text(context.getString(R.string.widget_sem_cardapio), style = strong, maxLines = 2)
        NextMeal.AllLogged -> Text(context.getString(R.string.widget_dia_registrado), style = strong, maxLines = 2)
        is NextMeal.Pending -> {
            val shown = if (wide || tall) next.foods else next.foods.take(1)
            val hidden = next.more + next.foods.size - shown.size
            val foods = shown.joinToString(", ") { "${it.name} ${grams(it.grams)}" } +
                if (hidden > 0) " +$hidden" else ""
            Text(next.meal.label, style = strong, maxLines = 1)
            Text(foods, style = plain, maxLines = if (tall) 3 else if (wide) 2 else 1)
        }
    }
}

@Composable
private fun Protein(protein: ProteinToday) {
    val context = LocalContext.current
    val amount = protein.amount
    val min = protein.min
    val text = when {
        amount == null -> context.getString(R.string.widget_proteina_sem_dado)
        min == null -> context.getString(R.string.widget_proteina_sem_meta, num(amount))
        // Com dado faltando em algum alimento, a soma é só um piso.
        protein.incomplete -> context.getString(R.string.widget_proteina_piso, num(amount), num(min))
        else -> context.getString(R.string.widget_proteina, num(amount), num(min))
    }
    Text(text, style = plain, maxLines = 1)
    protein.fraction?.let {
        Spacer(GlanceModifier.height(3.dp))
        LinearProgressIndicator(it, GlanceModifier.fillMaxWidth().height(6.dp), color = accent, backgroundColor = track)
    }
}

private fun workoutText(context: Context, workout: WorkoutToday?): String = when {
    workout == null -> context.getString(R.string.widget_descanso)
    workout.done -> context.getString(R.string.widget_treino_feito, workout.name)
    else -> context.getString(R.string.widget_treino_por_fazer, workout.name)
}
