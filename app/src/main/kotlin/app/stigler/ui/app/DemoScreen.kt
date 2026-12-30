package app.stigler.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.core.demo.DemoExercise
import app.stigler.core.demo.DemoRenderer
import app.stigler.ui.demo.ExerciseDemo
import app.stigler.ui.stig.Chip
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.stig.Pill
import app.stigler.ui.stig.RoundButton
import app.stigler.ui.stig.RoundIcon
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType

/** Demonstração em tela cheia: dicas, régua, arraste e o modo "Junto comigo". */
@Composable
internal fun DemoScreen(demo: DemoExercise, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = remember { Haptics(context) }
    var playing by remember(demo) { mutableStateOf(true) }
    var scrub by remember(demo) { mutableStateOf<Float?>(null) }
    var fraction by remember(demo) { mutableFloatStateOf(0f) }
    var caption by remember(demo) { mutableStateOf("") }
    var rep by remember(demo) { mutableIntStateOf(1) }
    var together by remember(demo) { mutableStateOf(false) }

    Column(modifier.fillMaxSize().background(Color(DemoRenderer.background(demo)))) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                DisplayText(demo.name, fontSize = 26.sp)
                Text("Músculo aceso: ${demo.muscle.lowercase()}", style = StigType.body.copy(fontSize = 13.5.sp), color = StigColors.ink, modifier = Modifier.padding(top = 4.dp))
            }
            RoundButton(RoundIcon.CLOSE, "Fechar a demonstração", onClose)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            ExerciseDemo(
                exercise = demo,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 40.dp)
                    .pointerInput(demo) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                playing = false
                                scrub = scrub ?: fraction
                            },
                        ) { change, dx ->
                            change.consume()
                            val w = size.width.coerceAtLeast(1)
                            val v = (scrub ?: fraction) + dx / w
                            scrub = v - kotlin.math.floor(v)
                        }
                    }
                    .semantics { contentDescription = "${demo.name}. Arraste para os lados para ver o movimento quadro a quadro." },
                playing = playing,
                scrub = scrub,
                margin = 0.dp,
                maxScale = 2.3f,
                onFrame = { text, r, f ->
                    if (playing) {
                        if (text != caption) caption = text
                        fraction = f
                    }
                    if (r != rep) rep = r
                },
                onBeat = { if (together && playing) haptics.beat(it) },
            )
            Row(Modifier.padding(start = 14.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(if (playing) caption else "pausado")
                if (!demo.isometric) Pill("rep $rep")
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .background(StigColors.bgPaper, RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(
                    if (playing) "Pausar" else "Tocar",
                    onClick = {
                        playing = !playing
                        if (playing) scrub = null
                    },
                    selected = true,
                )
                Slider(
                    value = scrub ?: fraction,
                    onValueChange = {
                        playing = false
                        scrub = it.coerceIn(0f, 0.999f)
                    },
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Ponto do movimento" },
                    colors = SliderDefaults.colors(thumbColor = StigColors.ink, activeTrackColor = StigColors.ink, inactiveTrackColor = StigColors.veil),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Junto comigo", style = StigType.button.copy(fontSize = 16.sp), color = StigColors.ink)
                    Text(
                        when {
                            !haptics.available -> "Este aparelho não vibra: siga o texto"
                            together -> "Vibrando no ritmo"
                            else -> "Ele vibra na descida e na subida"
                        },
                        style = StigType.body.copy(fontSize = 12.5.sp),
                        color = StigColors.ink,
                    )
                }
                Chip(
                    if (together) "Ligado" else "Ligar",
                    onClick = {
                        together = !together
                        if (together) {
                            scrub = null
                            playing = true
                            haptics.tap()
                        }
                    },
                    selected = together,
                )
            }
            demo.tips.forEach { tip ->
                Text("•  $tip", style = StigType.body.copy(fontSize = 14.5.sp), color = StigColors.ink)
            }
            Text("Evite: ${demo.avoid}", style = StigType.body.copy(fontSize = 14.5.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.W800), color = StigColors.ink)
        }
    }
}
