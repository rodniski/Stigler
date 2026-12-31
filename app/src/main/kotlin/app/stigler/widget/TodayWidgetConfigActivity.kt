package app.stigler.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import app.stigler.StiglerApp
import app.stigler.ui.stig.BigButton
import app.stigler.ui.stig.BigButtonStyle
import app.stigler.ui.stig.Chip
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType
import app.stigler.ui.theme.StiglerTheme
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Configuração do widget "Hoje": o fundo e a opacidade, por widget. O lançador abre esta tela
 * pelo menu do widget (o `android:configure` do provedor, com `reconfigurable`); ao colocar o
 * widget ela não é obrigatória (`configuration_optional`), porque o padrão já serve.
 */
class TodayWidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Sair sem salvar não muda nada.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val repository = (application as StiglerApp).repository
        val initial = WidgetLookStore.read(this, widgetId)
        val size = widgetSize(widgetId)
        setContent {
            StiglerTheme {
                val context = LocalContext.current
                // A prévia mostra o dia de verdade; enquanto ele carrega, o texto genérico.
                val model by produceState(TodayWidgetModel.sample(context)) {
                    runCatching { repository.todaySummary() }.getOrNull()?.let { value = TodayWidgetModel.of(context, it) }
                }
                WidgetConfigScreen(initial = initial, model = model, widgetSize = size, onSave = { save(widgetId, it) }, onCancel = ::finish)
            }
        }
    }

    /** O tamanho do widget em retrato, como o lançador informa; sem informação, o 4x2 padrão. */
    private fun widgetSize(widgetId: Int): DpSize {
        val options = AppWidgetManager.getInstance(this).getAppWidgetOptions(widgetId)
        val w = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) ?: 0
        val h = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) ?: 0
        return if (w > 0 && h > 0) DpSize(w.dp, h.dp) else DefaultWidgetSize
    }

    private fun save(widgetId: Int, look: WidgetLook) {
        WidgetLookStore.save(this, widgetId, look)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        lifecycleScope.launch {
            // Uma sessão viva do widget já ouve a gravação; esta chamada cobre o widget parado.
            runCatching { TodayWidget().update(this@TodayWidgetConfigActivity, GlanceAppWidgetManager(this@TodayWidgetConfigActivity).getGlanceIdBy(widgetId)) }
            finish()
        }
    }
}

/** O 4x2 padrão do widget, para quando o lançador não informa o tamanho. */
internal val DefaultWidgetSize = DpSize(328.dp, 160.dp)

/** A tela de configuração: prévia ao vivo, os três fundos e a opacidade. */
@Composable
internal fun WidgetConfigScreen(
    initial: WidgetLook,
    model: TodayWidgetModel,
    widgetSize: DpSize,
    onSave: (WidgetLook) -> Unit,
    onCancel: () -> Unit,
) {
    var background by rememberSaveable { mutableStateOf(initial.background) }
    var opacity by rememberSaveable { mutableFloatStateOf(initial.opacity) }
    val look = WidgetLook(background, opacity)
    val painted = background != WidgetBackground.NONE
    Column(
        Modifier
            .fillMaxSize()
            .background(StigColors.bgLilac)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        DisplayText("Aparência\ndo widget", fontSize = 46.sp)
        Text(
            "Vale só para este widget. Para mudar depois, segure o dedo nele e abra as configurações.",
            style = StigType.body.copy(fontSize = 14.5.sp),
            color = StigColors.ink,
            modifier = Modifier.padding(top = 8.dp).fillMaxWidth(0.92f),
        )
        Spacer(Modifier.height(18.dp))
        WidgetPreview(model, look, widgetSize)
        Spacer(Modifier.height(20.dp))
        Text("Fundo", style = StigType.label.copy(fontSize = 13.sp), color = StigColors.ink)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WidgetBackground.entries.forEach {
                Chip(it.label, onClick = { background = it }, modifier = Modifier.weight(1f), selected = background == it)
            }
        }
        Spacer(Modifier.height(18.dp))
        val percent = (opacity * 100f).roundToInt()
        Column(Modifier.graphicsLayer { alpha = if (painted) 1f else 0.4f }) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Opacidade do fundo", style = StigType.label.copy(fontSize = 13.sp), color = StigColors.ink, modifier = Modifier.weight(1f))
                DisplayText(if (painted) "$percent %" else "—", fontSize = 26.sp)
            }
            Slider(
                value = opacity,
                onValueChange = { opacity = it },
                enabled = painted,
                modifier = Modifier.semantics {
                    contentDescription = "Opacidade do fundo"
                    stateDescription = "$percent por cento"
                },
                colors = SliderDefaults.colors(
                    thumbColor = StigColors.ink,
                    activeTrackColor = StigColors.ink,
                    inactiveTrackColor = StigColors.veil,
                    disabledThumbColor = StigColors.ink,
                    disabledActiveTrackColor = StigColors.veil,
                    disabledInactiveTrackColor = StigColors.veil,
                ),
            )
        }
        Spacer(Modifier.height(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("Salvar", onClick = { onSave(look) })
            BigButton("Cancelar", onClick = onCancel, style = BigButtonStyle.ALT)
        }
    }
}

/**
 * O bitmap do widget, igual ao da tela inicial, sobre um papel de parede de mentira (escuro com
 * uma mancha laranja), para dar para julgar a transparência.
 */
@Composable
private fun WidgetPreview(model: TodayWidgetModel, look: WidgetLook, widgetSize: DpSize) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val art = remember(model, look, widgetSize, density) { TodayWidgetArt.render(context, model, look, widgetSize, density) }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Color(0xFFD9541E), radius = size.height * 0.9f, center = Offset(size.width * 0.86f, size.height * 1.05f))
            drawCircle(Color(0xFF8E2F12), radius = size.height * 0.45f, center = Offset(size.width * 0.1f, -size.height * 0.05f))
        }
        // No tamanho real do widget; só encolhe se não couber na tela.
        val fit = minOf(1f, (maxWidth - 28.dp) / widgetSize.width, 300.dp / widgetSize.height)
        Image(
            bitmap = art,
            contentDescription = "Prévia: ${model.description}",
            modifier = Modifier
                .padding(vertical = 22.dp)
                .width(widgetSize.width * fit)
                .aspectRatio(widgetSize.width / widgetSize.height),
            contentScale = ContentScale.FillBounds,
        )
    }
}
