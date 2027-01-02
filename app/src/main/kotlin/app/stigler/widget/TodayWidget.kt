package app.stigler.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import app.stigler.MainActivity
import app.stigler.StiglerApp
import app.stigler.core.today.TodaySummary
import kotlinx.coroutines.flow.map

/**
 * Widget "Hoje": uma imagem só, desenhada pelo [TodayWidgetArt] no tamanho exato do widget. As
 * regras do dia ficam no módulo core ([TodaySummary]); a aparência é escolhida por widget na
 * [TodayWidgetConfigActivity].
 */
class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = (context.applicationContext as StiglerApp).repository
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val initial = repository.todaySummary()
        val initialLook = WidgetLookStore.read(context, widgetId)
        provideContent {
            // Enquanto a sessão do widget está viva, a atualização não repete provideGlance:
            // os dados e a aparência precisam chegar por aqui.
            val changes = remember { repository.dataChanges.map { repository.todaySummary() } }
            val summary by changes.collectAsState(initial)
            val looks = remember { WidgetLookStore.changes(context, widgetId) }
            val look by looks.collectAsState(initialLook)
            Content(summary, look)
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        WidgetLookStore.delete(context, appWidgetIds)
    }
}

@Composable
private fun Content(summary: TodaySummary, look: WidgetLook) {
    val context = LocalContext.current
    val size = LocalSize.current
    val model = remember(summary) { TodayWidgetModel.of(context, summary) }
    val art = remember(model, look, size) { TodayWidgetArt.render(context, model, look, size).asAndroidBitmap() }
    Image(
        provider = ImageProvider(art),
        // O desenho não tem texto de verdade: o leitor de tela recebe tudo por aqui.
        contentDescription = model.description,
        // Sem appWidgetBackground(): o lançador recortaria a imagem no contorno arredondado do
        // sistema e cortaria o Stig, que sai do cartão. Os cantos do cartão são desenhados no bitmap.
        modifier = GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()),
        contentScale = ContentScale.FillBounds,
    )
}
