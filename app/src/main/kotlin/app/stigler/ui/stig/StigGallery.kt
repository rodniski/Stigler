package app.stigler.ui.stig

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType
import app.stigler.ui.theme.StiglerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Abas da galeria de demonstração. */
enum class StigGalleryTab(internal val title: String) {
    INICIO("Início"),
    PRATO("Prato"),
    TREINO("Treino"),
    PECAS("Peças"),
}

private data class DemoFood(val id: String, val label: String, val full: String, val grams: Int, val color: Int, val shape: Int)

private val DemoRays = listOf(
    RayUi("Sód", 1f, true, "Sódio: 1,9 de no máximo 2,3 g, dentro do limite"),
    RayUi("Cálc", 0.72f, false, "Cálcio: 720 de 1.000 mg, em andamento"),
    RayUi("Ferro", 1f, true, "Ferro: 9 de 8 mg, meta fechada"),
    RayUi("Zinco", 0.6f, false, "Zinco: 6,6 de 11 mg, em andamento"),
    RayUi("Fibra", 1f, true, "Fibra: 31 de 30 g, meta fechada"),
    RayUi("Prot", 0.66f, false, "Proteína: 126 de 190 g, em andamento, vale XP"),
    RayUi("kcal", 0.62f, false, "Energia: 1.500 de 2.426 kcal, em andamento"),
    RayUi("Carb", 0.7f, false, "Carboidrato: 190 de 270 g, em andamento"),
    RayUi("Gord", 0.74f, false, "Gordura: 52 de 70 g, em andamento"),
    RayUi("Vit C", 1f, true, "Vitamina C: 140 de 90 mg, meta fechada"),
    RayUi("Vit K", null, false, "Vitamina K"),
)

private val DemoRayNames = listOf("Sódio", "Cálcio", "Ferro", "Zinco", "Fibra", "Proteína", "Energia", "Carboidrato", "Gordura", "Vitamina C", "Vitamina K")

private val DemoFoods = listOf(
    DemoFood("frango", "Frango", "Peito de frango grelhado", 275, 4, 3),
    DemoFood("azeite", "Azeite", "Azeite de oliva", 15, 4, 2),
    DemoFood("oleo", "Óleo", "Óleo de soja", 10, 4, 0),
    DemoFood("couve", "Couve", "Couve refogada", 100, 1, 3),
    DemoFood("repolho", "Repolho", "Repolho branco cozido", 150, 6, 2),
    DemoFood("laranja", "Laranja", "Laranja com bagaço", 260, 1, 3),
)

/**
 * Galeria de demonstração do kit do Stig, para revisão visual no aparelho: cada modo da cena
 * (início, prato, treino) montado como no protótipo, com dados de exemplo, mais uma aba com todas
 * as peças soltas. Não guarda nada e não toca em dado real.
 *
 * @param initialTab aba aberta de início.
 * @param showTabs mostra a fileira de abas no rodapé (desligue para capturas fiéis ao protótipo).
 * @param reducedMotion força o modo sem animação; por padrão segue o sistema.
 */
@Composable
fun StigGalleryScreen(
    modifier: Modifier = Modifier,
    initialTab: StigGalleryTab = StigGalleryTab.INICIO,
    showTabs: Boolean = true,
    reducedMotion: Boolean = rememberReducedMotion(),
) {
    val controller = remember { StigController() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var tab by remember { mutableStateOf(initialTab) }
    var selectedRay by remember { mutableStateOf<Int?>(null) }
    var dinnerDone by remember { mutableStateOf(false) }
    var eaten by remember { mutableStateOf(emptySet<String>()) }
    var banned by remember { mutableStateOf(emptySet<String>()) }
    var locked by remember { mutableStateOf(emptySet<String>()) }
    var xp by remember { mutableIntStateOf(340) }
    var xpShown by remember { mutableIntStateOf(340) }
    var flash by remember { mutableStateOf(false) }
    var happy by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }
    var toastUndo by remember { mutableStateOf<(() -> Unit)?>(null) }
    var foodSheet by remember { mutableStateOf<DemoFood?>(null) }
    var kg by remember { mutableIntStateOf(16) }
    var reps by remember { mutableIntStateOf(10) }
    var rir by remember { mutableIntStateOf(2) }
    var setsDone by remember { mutableIntStateOf(1) }
    var bodyweight by remember { mutableStateOf(false) }
    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var xpTarget by remember { mutableStateOf(Offset.Zero) }

    val rays = remember(dinnerDone) {
        if (dinnerDone) DemoRays.map { if (it.fraction == null) it else it.copy(fraction = 1f, lit = true) } else DemoRays
    }
    val full = dinnerDone
    val foods = DemoFoods.filter { it.id !in banned }
    val blobs = remember(foods, eaten, locked, dinnerDone) {
        foods.filter { it.id !in eaten || dinnerDone }.map {
            FoodBlobUi(it.id, it.label, it.grams, it.color, it.shape, asleep = dinnerDone, locked = it.id in locked)
        }
    }
    val mode = when (tab) {
        StigGalleryTab.INICIO -> StigMode.HOME
        StigGalleryTab.PRATO -> StigMode.MEAL
        StigGalleryTab.TREINO -> StigMode.GYM
        StigGalleryTab.PECAS -> StigMode.HIDDEN
    }

    fun party(amount: Int) {
        xp += amount
        flash = true
        controller.celebrate()
        controller.flyXp(xpTarget) { xpShown = xp }
        scope.launch {
            delay(2200)
            flash = false
        }
    }

    // Fim do jantar: volta para o início e faz a festa.
    LaunchedEffect(eaten, foods.size) {
        if (!dinnerDone && foods.isNotEmpty() && foods.all { it.id in eaten }) {
            delay(520)
            dinnerDone = true
            tab = StigGalleryTab.INICIO
            delay(520)
            party(50)
        }
    }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(if (toastUndo != null) 5000 else 2400)
            toast = null
        }
    }

    Box(modifier.fillMaxSize().onGloballyPositioned { root = it }) {
        StigScreenLayout(
            controller = controller,
            modifier = Modifier.fillMaxSize(),
            scene = { bounds ->
                StigScene(
                    mode = mode,
                    rays = rays,
                    selectedRay = selectedRay,
                    onRayTap = { selectedRay = it },
                    stageBounds = bounds,
                    modifier = Modifier.fillMaxSize(),
                    blobs = if (mode == StigMode.MEAL) blobs else emptyList(),
                    onBlobTap = { id -> foodSheet = DemoFoods.firstOrNull { it.id == id } },
                    onBlobEaten = { id -> eaten = eaten + id },
                    loadKg = if (bodyweight) null else kg.toFloat(),
                    happy = happy,
                    full = full,
                    controller = controller,
                    reducedMotion = reducedMotion,
                )
            },
        ) { stage ->
            Column(Modifier.weight(1f)) {
                when (tab) {
                    StigGalleryTab.INICIO -> HomeDemo(
                        stage = stage,
                        rays = rays,
                        selectedRay = selectedRay,
                        full = full,
                        xp = xpShown,
                        hideHeadline = flash,
                        onXp = { party(50) },
                        onXpPlaced = { coords ->
                            val r = root
                            if (r != null && r.isAttached && coords.isAttached) {
                                xpTarget = r.localPositionOf(coords, Offset.Zero) + with(density) { Offset(60.dp.toPx(), 16.dp.toPx()) }
                            }
                        },
                        onGo = {
                            selectedRay = null
                            tab = it
                        },
                        onArrive = { controller.arrive() },
                    )
                    StigGalleryTab.PRATO -> MealDemo(
                        stage = stage,
                        foods = foods,
                        eatenCount = foods.count { it.id in eaten },
                        registered = dinnerDone,
                        onBack = { tab = StigGalleryTab.INICIO },
                        onEatAll = { controller.eatAll() },
                    )
                    StigGalleryTab.TREINO -> GymDemo(
                        stage = stage,
                        kg = kg,
                        reps = reps,
                        rir = rir,
                        setsDone = setsDone,
                        bodyweight = bodyweight,
                        onKg = { kg = (kg + it).coerceIn(1, 60) },
                        onReps = { reps = (reps + it).coerceIn(1, 30) },
                        onRir = { rir = it },
                        onSet = {
                            controller.lift()
                            setsDone = if (setsDone >= 3) 0 else setsDone + 1
                        },
                        onSwap = { bodyweight = !bodyweight },
                        onSweat = { controller.sweat() },
                        onBack = { tab = StigGalleryTab.INICIO },
                    )
                    StigGalleryTab.PECAS -> PartsDemo(
                        onBack = { tab = StigGalleryTab.INICIO },
                        onToast = {
                            toastUndo = { toast = null }
                            toast = "Banido: Moela"
                        },
                        onSheet = { foodSheet = DemoFoods[0] },
                        onHappy = { happy = !happy },
                    )
                }
            }
            if (showTabs) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (tab == StigGalleryTab.PECAS) StigColors.bgPaper else StigColors.stig)
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StigGalleryTab.entries.forEach { t ->
                        Chip(t.title, onClick = {
                            selectedRay = null
                            tab = t
                        }, modifier = Modifier.weight(1f), selected = t == tab)
                    }
                }
            }
        }
        Flash(xp = 50, caption = if (dinnerDone) "Proteína batida · dia registrado" else "Treino A feito", visible = flash, modifier = Modifier.padding(top = 140.dp))
        StigToast(toast ?: "", visible = toast != null, onUndo = toastUndo?.let { undo -> { undo(); toast = null } })
        val food = foodSheet
        StigSheet(visible = food != null, title = food?.label ?: "", onClose = { foodSheet = null }) {
            if (food != null) {
                Text(food.full, style = StigType.body, color = StigColors.ink)
                DisplayText("${food.grams} g", fontSize = 54.sp, color = StigColors.stig)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(
                        if (food.id in locked) "Soltar" else "Travar",
                        onClick = {
                            locked = if (food.id in locked) locked - food.id else locked + food.id
                            toastUndo = null
                            toast = if (food.id in locked) "Travado neste dia" else "Solto"
                            foodSheet = null
                        },
                        modifier = Modifier.weight(1f),
                        style = BigButtonStyle.CREAM,
                    )
                    BigButton(
                        "Banir",
                        onClick = {
                            banned = banned + food.id
                            toastUndo = { banned = banned - food.id }
                            toast = "Banido: ${food.label}"
                            foodSheet = null
                        },
                        modifier = Modifier.weight(1f),
                        style = BigButtonStyle.RUBI,
                    )
                }
                Text(
                    "Travado fica neste dia mesmo se o cardápio for gerado de novo. Banido sai de todos os dias, e dá para desfazer.",
                    style = StigType.body.copy(fontSize = 12.5.sp),
                    color = StigColors.ink,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.HomeDemo(
    stage: Modifier,
    rays: List<RayUi>,
    selectedRay: Int?,
    full: Boolean,
    xp: Int,
    hideHeadline: Boolean,
    onXp: () -> Unit,
    onXpPlaced: (LayoutCoordinates) -> Unit,
    onGo: (StigGalleryTab) -> Unit,
    onArrive: () -> Unit,
) {
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        XpPill(level = 4, xp = xp, xpForNext = 500, onClick = onXp, modifier = Modifier.onGloballyPositioned(onXpPlaced))
        Spacer(Modifier.weight(1f))
        Pill("2 sem", contentDescription = "Sequência de 2 semanas", onClick = onArrive)
        Pill("R$ 27,86", contentDescription = "Custo do cardápio de hoje: R$ 27,86")
    }
    Column(Modifier.weight(1f).fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp), verticalArrangement = Arrangement.Center) {
        if (!hideHeadline) {
            val missing = rays.count { it.fraction != null && !it.lit }
            val title = when {
                selectedRay != null -> DemoRayNames.getOrElse(selectedRay) { rays[selectedRay].label }
                missing > 0 -> "Faltam\n$missing raios"
                else -> "Sol\ninteiro!"
            }
            val sub = when {
                selectedRay != null && rays[selectedRay].fraction == null -> "Sem dado na tabela. O raio fica tracejado e não conta como zero."
                selectedRay != null -> rays[selectedRay].description.substringAfter(": ")
                full -> "Proteína batida e dia registrado. Falta o Treino A."
                else -> "Segunda, dia de Treino A. Toque num raio para ver o nutriente."
            }
            DisplayText(title, fontSize = 56.sp)
            Text(sub, style = StigType.body.copy(fontSize = 14.5.sp), color = StigColors.ink, modifier = Modifier.padding(top = 8.dp).fillMaxWidth(0.86f))
        }
    }
    Spacer(stage.fillMaxWidth().height(232.dp))
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MomentChip("Almoço", MomentState.DONE, { onGo(StigGalleryTab.PRATO) }, Modifier.weight(1f))
            MomentChip("Lanche", MomentState.DONE, { onGo(StigGalleryTab.PRATO) }, Modifier.weight(1f))
            MomentChip("Treino A", MomentState.NOW, { onGo(StigGalleryTab.TREINO) }, Modifier.weight(1f))
            MomentChip("Jantar", if (full) MomentState.DONE else MomentState.LATER, { onGo(StigGalleryTab.PRATO) }, Modifier.weight(1f))
        }
        BigButton("Treinar A", onClick = { onGo(StigGalleryTab.TREINO) }, badge = "+50 XP")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Semana", onClick = { onGo(StigGalleryTab.PECAS) }, modifier = Modifier.weight(1f), style = BigButtonStyle.ALT)
            BigButton("Compras", onClick = { onGo(StigGalleryTab.PECAS) }, modifier = Modifier.weight(1f), style = BigButtonStyle.ALT)
        }
    }
}

@Composable
private fun ColumnScope.MealDemo(
    stage: Modifier,
    foods: List<DemoFood>,
    eatenCount: Int,
    registered: Boolean,
    onBack: () -> Unit,
    onEatAll: () -> Unit,
) {
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(RoundIcon.BACK, "Voltar para o Stig", onBack)
        Column {
            DisplayText("Jantar")
            Text(
                when {
                    foods.isEmpty() -> "tudo banido neste prato"
                    registered -> "já registrado hoje"
                    else -> "arraste ou arremesse cada um até a boca"
                },
                style = StigType.body.copy(fontSize = 13.5.sp),
                color = StigColors.ink,
            )
        }
    }
    Spacer(stage.fillMaxWidth().weight(1f))
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DisplayText(
                when {
                    foods.isEmpty() -> "Prato vazio"
                    registered -> "Registrado"
                    eatenCount > 0 -> "$eatenCount de ${foods.size}"
                    else -> "Tá na mesa"
                },
                modifier = Modifier.weight(1f),
                color = StigColors.cream,
            )
            if (foods.isNotEmpty()) LinkButton("Receita", onClick = {})
        }
        Text(
            if (foods.isEmpty()) {
                "Você baniu tudo o que estava aqui. No app, o solver refaz o prato sem esses alimentos. Nada foi registrado."
            } else {
                foods.joinToString(" · ") { "${it.label} ${it.grams} g" }
            },
            style = StigType.body.copy(fontSize = 13.sp),
            color = StigColors.ink,
            modifier = Modifier.heightIn(min = 36.dp),
        )
        Spacer(Modifier.height(4.dp))
        if (registered || foods.isEmpty()) {
            BigButton("Voltar para o Stig", onClick = onBack, style = BigButtonStyle.ALT)
        } else {
            BigButton("Comer tudo", onClick = onEatAll, badge = "+30 e +20 XP", enabled = eatenCount < foods.size)
        }
    }
}

@Composable
private fun ColumnScope.GymDemo(
    stage: Modifier,
    kg: Int,
    reps: Int,
    rir: Int,
    setsDone: Int,
    bodyweight: Boolean,
    onKg: (Int) -> Unit,
    onReps: (Int) -> Unit,
    onRir: (Int) -> Unit,
    onSet: () -> Unit,
    onSwap: () -> Unit,
    onSweat: () -> Unit,
    onBack: () -> Unit,
) {
    val current = setsDone.coerceAtMost(2)
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(RoundIcon.BACK, "Voltar para o Stig", onBack)
        Column(Modifier.weight(1f)) {
            DisplayText("Treino A")
            Text(if (bodyweight) "Flexão de braço" else "Supino com halteres", style = StigType.body.copy(fontSize = 13.5.sp), color = StigColors.ink)
        }
        ProgressDots(total = 6, current = 1)
    }
    DisplayText(
        if (setsDone >= 3) (if (bodyweight) "Flexão fechada" else "Supino fechado") else "Série ${current + 1} de 3",
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 4.dp),
        fontSize = 40.sp,
    )
    Spacer(stage.fillMaxWidth().weight(1f))
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SetChips(
            List(3) { i ->
                SetChipUi(
                    title = if (bodyweight) "× ${if (i == 2) reps - 1 else reps}" else "$kg kg × ${if (i == 2) reps - 1 else reps}",
                    caption = "série ${i + 1}",
                    state = when {
                        i < setsDone -> MomentState.DONE
                        i == setsDone -> MomentState.NOW
                        else -> MomentState.LATER
                    },
                )
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (bodyweight) {
                Column(Modifier.weight(1f)) {
                    Text("Carga", style = StigType.label, color = StigColors.ink)
                    Box(Modifier.heightIn(min = 51.dp), contentAlignment = Alignment.CenterStart) {
                        DisplayText("peso do corpo", fontSize = 21.sp, color = StigColors.cream)
                    }
                }
            } else {
                Stepper("Carga, kg por halter", "$kg", { onKg(-1) }, { onKg(1) }, Modifier.weight(1f))
            }
            Stepper("Repetições", "$reps", { onReps(-1) }, { onReps(1) }, Modifier.weight(1f))
        }
        RirChips(selected = rir, onSelect = onRir)
        BigButton(if (setsDone >= 3) "Recomeçar as séries" else "Série ${current + 1} feita", onClick = onSet)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LinkButton(if (bodyweight) "Supino" else "Trocar", onSwap)
            LinkButton("Suar", onSweat)
        }
    }
}

@Composable
private fun ColumnScope.PartsDemo(
    onBack: () -> Unit,
    onToast: () -> Unit,
    onSheet: () -> Unit,
    onHappy: () -> Unit,
) {
    val days = listOf("Hoje" to "R$ 27,86", "Ter" to "R$ 27,18", "Qua" to "R$ 32,10", "Qui" to "R$ 31,56", "Sex" to "R$ 25,94", "Sáb" to "R$ 25,58", "Dom" to "R$ 26,76")
    var day by remember { mutableIntStateOf(0) }
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(RoundIcon.BACK, "Voltar para o Stig", onBack)
        Column {
            DisplayText("Semana")
            Text("toque num dia para ver o cardápio", style = StigType.body.copy(fontSize = 13.5.sp), color = StigColors.ink)
        }
    }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            for (row in 0 until 2) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    for (col in 0 until 4) {
                        val i = row * 4 + col
                        if (i < days.size) {
                            DayTile(days[i].first, days[i].second, i, awake = i == 0, selected = i == day, onClick = { day = i }, modifier = Modifier.weight(1f))
                        } else {
                            Column(
                                Modifier.weight(1f).aspectRatio(1f / 1.12f).background(StigColors.ink, RoundedCornerShape(22.dp)).padding(4.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                DisplayText("7 dias", fontSize = 20.sp, color = StigColors.cream)
                                Text("média de\nR$ 28,14", style = StigType.label.copy(fontSize = 11.5.sp, lineHeight = 13.sp), color = StigColors.cream, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            StatTile(days[day].second, "custo do dia", StigColors.sun, Modifier.weight(1.25f), large = true)
            StatTile("216 g", "proteína", StigColors.food(6), Modifier.weight(1f))
            StatTile("2.426", "kcal", StigColors.food(5), Modifier.weight(1f))
        }
        NoDataLegend("Sem dado na tabela: vitamina K, iodo e ômega-3. Não entram como zero.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            DisplayText("Jantar", Modifier.weight(1f), fontSize = 24.sp)
            LinkButton("Receita", onClick = {})
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DemoFoods.chunked(4).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    line.forEach { f ->
                        FoodSticker(f.label, f.grams, f.color, f.shape, onClick = onSheet, modifier = Modifier.weight(1f), locked = f.id == "couve")
                    }
                    repeat(4 - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        DisplayText("Banidos", fontSize = 24.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("voltar", onClick = onToast, strikethrough = "Moela")
            Chip("Feliz", onClick = onHappy)
        }
        Note("Neste protótipo o cardápio não muda. No app, o solver refaz a semana. Se não houver solução, ele avisa em vez de afrouxar a meta.")
        BigButton("Gerar de novo", onClick = onToast)
        BigButton("Lista de compras", onClick = onSheet, style = BigButtonStyle.CREAM)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Travar", onClick = onSheet, modifier = Modifier.weight(1f), style = BigButtonStyle.ALT)
            BigButton("Banir", onClick = onToast, modifier = Modifier.weight(1f), style = BigButtonStyle.RUBI)
        }
        StigBar(0.68f, height = 14.dp, color = StigColors.stig)
        Text(
            "Toque numa comida para travar ou banir. Pesos da comida pronta.",
            style = StigType.body.copy(fontSize = 12.5.sp, fontWeight = FontWeight.W600),
            color = StigColors.ink,
        )
    }
}

@Preview(name = "Stig · início", widthDp = 360, heightDp = 780)
@Composable
private fun StigGalleryHomePreview() {
    StiglerTheme { StigGalleryScreen(initialTab = StigGalleryTab.INICIO, reducedMotion = true) }
}

@Preview(name = "Stig · prato", widthDp = 360, heightDp = 780)
@Composable
private fun StigGalleryMealPreview() {
    StiglerTheme { StigGalleryScreen(initialTab = StigGalleryTab.PRATO, reducedMotion = true) }
}

@Preview(name = "Stig · treino", widthDp = 360, heightDp = 780)
@Composable
private fun StigGalleryGymPreview() {
    StiglerTheme { StigGalleryScreen(initialTab = StigGalleryTab.TREINO, reducedMotion = true) }
}

@Preview(name = "Stig · peças", widthDp = 360, heightDp = 780)
@Composable
private fun StigGalleryPartsPreview() {
    StiglerTheme { StigGalleryScreen(initialTab = StigGalleryTab.PECAS, reducedMotion = true) }
}
