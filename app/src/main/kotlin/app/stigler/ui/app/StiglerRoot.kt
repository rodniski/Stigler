package app.stigler.ui.app

import app.stigler.ui.stig.LinkButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.ColumnScope
import app.stigler.core.price.PriceMath
import app.stigler.core.model.Food
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.glance.appwidget.updateAll
import app.stigler.StiglerApp
import app.stigler.core.demo.DemoExercise
import app.stigler.core.demo.DemoRenderer
import app.stigler.core.model.Meal
import app.stigler.data.BanUndo
import app.stigler.data.StiglerRepository
import app.stigler.ui.MenuLine
import app.stigler.ui.StiglerViewModel
import app.stigler.ui.UiEvent
import app.stigler.ui.solver.SolverRoute
import app.stigler.ui.stig.BigButton
import app.stigler.ui.stig.BigButtonStyle
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.stig.Flash
import app.stigler.ui.stig.FoodBlobUi
import app.stigler.ui.stig.RoundButton
import app.stigler.ui.stig.RoundIcon
import app.stigler.ui.stig.StigController
import app.stigler.ui.stig.StigMode
import app.stigler.ui.stig.StigScene
import app.stigler.ui.stig.StigScreenLayout
import app.stigler.widget.TodayWidget
import app.stigler.ui.stig.StigSheet
import app.stigler.ui.stig.StigToast
import app.stigler.ui.stig.stigBackground
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Screen { HOME, MEAL, GYM, WEEK, DATA, POSES, DIAGNOSTICS }

private const val PREFS = "stigler"
private const val KEY_TOLERANCE = "tolerancia_pct"
private const val MAX_IMPORT_CHARS = 8_000_000
private val BACKUP_FORMAT = Regex("\"formato\"\\s*:\\s*\"stigler\\.backup\"")

private suspend fun readText(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            val out = StringBuilder()
            val buffer = CharArray(16_384)
            while (true) {
                val n = reader.read(buffer)
                if (n < 0) break
                out.appendRange(buffer, 0, n)
                if (out.length > MAX_IMPORT_CHARS) return@use null
            }
            out.toString()
        }
    }.getOrNull()
}

private suspend fun writeText(context: Context, uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(text) } != null
    }.getOrDefault(false)
}

/**
 * Raiz do app: uma cena do Stig por trás e a tela da vez por cima.
 *
 * @param repository só para testes; por padrão usa o do aplicativo.
 */
@Composable
fun StiglerRoot(repository: StiglerRepository? = null) {
    val context = LocalContext.current
    val vm: StiglerViewModel = viewModel(
        factory = StiglerViewModel.factory(
            repository ?: (context.applicationContext as StiglerApp).repository,
            onDataChanged = context.applicationContext.let { app -> { TodayWidget().updateAll(app) } },
        ),
    )
    val ui by vm.ui.collectAsStateWithLifecycle()
    val gym by vm.gym.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val controller = remember { StigController() }
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var mealName by rememberSaveable { mutableStateOf(Meal.ALMOCO.name) }
    var selectedRay by remember { mutableStateOf<Int?>(null) }
    var tolerance by remember { mutableIntStateOf(prefs.getInt(KEY_TOLERANCE, 3)) }
    var flashXp by remember { mutableIntStateOf(0) }
    var flashCaption by remember { mutableStateOf("") }
    var flash by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }
    var toastUndo by remember { mutableStateOf<BanUndo?>(null) }
    var toastKey by remember { mutableIntStateOf(0) }
    var sheetFood by remember { mutableStateOf<MenuLine?>(null) }
    var shopping by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }
    var pendingBackup by remember { mutableStateOf<String?>(null) }
    var demoOpen by remember { mutableStateOf<DemoExercise?>(null) }
    // Onboarding: `null` = fechado. Abre sozinho no primeiro uso e por Ajustes para rever.
    var onboarding by rememberSaveable { mutableStateOf<OnboardingStep?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val answers by vm.answers.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    val setup by vm.setup.collectAsStateWithLifecycle()
    var mathOpen by remember { mutableStateOf(false) }

    fun say(text: String, undo: BanUndo? = null) {
        toast = text
        toastUndo = undo
        toastKey++
    }

    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val text = readText(context, uri)
                when {
                    text == null -> say("Não consegui ler esse arquivo.")
                    BACKUP_FORMAT.containsMatchIn(text) && ui.hasFoods -> pendingRestore = text
                    else -> vm.import(text)
                }
            }
        }
    }
    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val json = pendingBackup
        pendingBackup = null
        if (uri != null && json != null) {
            scope.launch { say(if (writeText(context, uri, json)) "Backup salvo." else "Não consegui salvar o backup.") }
        }
    }
    val pickFile = { openDocument.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }

    LaunchedEffect(Unit) { vm.setTolerance(tolerance) }
    LifecycleResumeEffect(Unit) {
        vm.refreshDate()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is UiEvent.Xp -> {
                    flashXp = e.events.sumOf { it.reason.points }
                    flashCaption = e.events.joinToString(" · ") { it.reason.label }
                    flash = true
                    controller.celebrate()
                    launch {
                        delay(2400)
                        flash = false
                    }
                }
                is UiEvent.Message -> say(e.text)
                is UiEvent.Banned -> say("Banido: ${e.foodName}", e.undo)
                is UiEvent.Backup -> {
                    pendingBackup = e.json
                    createDocument.launch(e.fileName)
                }
            }
        }
    }
    LaunchedEffect(toastKey) {
        if (toast != null) {
            delay(if (toastUndo != null) 6000 else 3200)
            toast = null
        }
    }
    // Se o processo voltou direto na tela de treino, reabre o treino do dia.
    LaunchedEffect(screen, gym, ui.todayWorkout) {
        if (screen == Screen.GYM && gym == null) {
            val w = ui.todayWorkout
            if (w != null) vm.openWorkout(w) else if (ui.loaded) screen = Screen.HOME
        }
    }

    LaunchedEffect(ui.loaded, ui.profileDone) {
        if (ui.loaded && !ui.profileDone && onboarding == null) {
            editing = false
            vm.startOnboarding()
            onboarding = OnboardingStep.WELCOME
        }
    }
    // Se o processo voltou no meio da montagem, a conta e a montagem recomeçam do que foi gravado.
    LaunchedEffect(onboarding) {
        if (onboarding == OnboardingStep.MATH && vm.plan.value == null) vm.computePlan()
        if (onboarding == OnboardingStep.WORK && vm.setup.value.state == SetupUi.State.IDLE) onboarding = OnboardingStep.MATH
    }
    LaunchedEffect(onboarding, setup.state) {
        if (onboarding != OnboardingStep.WORK) return@LaunchedEffect
        when (setup.state) {
            SetupUi.State.RUNNING -> while (true) {
                controller.lift()
                delay(1400)
                controller.sweat()
                delay(900)
            }
            SetupUi.State.DONE -> {
                controller.celebrate()
                controller.confetti()
            }
            else -> Unit
        }
    }
    fun onboardingNext() {
        val step = onboarding ?: return
        controller.poke()
        if (step == OnboardingStep.questions.last()) vm.computePlan()
        onboarding = OnboardingStep.entries[(step.ordinal + 1).coerceAtMost(OnboardingStep.MATH.ordinal)]
    }
    fun onboardingBack() {
        val step = onboarding ?: return
        when {
            step == OnboardingStep.WORK -> if (setup.state != SetupUi.State.RUNNING) onboarding = OnboardingStep.MATH
            step == OnboardingStep.WELCOME -> if (editing) onboarding = null
            else -> onboarding = OnboardingStep.entries[step.ordinal - 1]
        }
    }

    fun home() {
        selectedRay = null
        if (screen == Screen.GYM) vm.closeWorkout()
        screen = Screen.HOME
    }
    BackHandler(enabled = demoOpen != null) { demoOpen = null }
    BackHandler(enabled = demoOpen == null && onboarding != null && (editing || onboarding != OnboardingStep.WELCOME)) { onboardingBack() }
    BackHandler(enabled = demoOpen == null && onboarding == null && screen != Screen.HOME) {
        if (screen == Screen.POSES || screen == Screen.DIAGNOSTICS) screen = Screen.DATA else home()
    }

    val day = ui.day
    val meal = day?.meals?.firstOrNull { it.meal.name == mealName }
    val rays = remember(ui.rays) { ui.rays.map { it.toUi() } }
    val g = gym
    val gymDemo = remember(g?.plan?.id, g?.usingAlternative) { g?.let { demoFor(it.plan, it.usingAlternative) } }
    val step = onboarding
    val mode = when {
        step != null -> StigMode.HOME
        screen == Screen.HOME -> StigMode.HOME
        screen == Screen.MEAL -> StigMode.MEAL
        else -> StigMode.HIDDEN
    }
    val full = step == null && ui.full && screen == Screen.HOME
    val background = when {
        step != null -> when {
            step == OnboardingStep.WORK && setup.state == SetupUi.State.DONE -> StigColors.bgFull
            step == OnboardingStep.WORK || step == OnboardingStep.MATH -> StigColors.bgMint
            step.ordinal % 2 == 0 -> StigColors.bgPink
            else -> StigColors.bgLilac
        }
        screen == Screen.HOME || screen == Screen.MEAL -> stigBackground(mode, full)
        screen == Screen.GYM -> gymDemo?.let { Color(DemoRenderer.background(it)) } ?: StigColors.bgLilac
        else -> StigColors.bgPaper
    }
    val blobs = remember(meal) {
        meal?.lines.orEmpty().filter { !it.eaten || meal?.eaten == true }.map {
            FoodBlobUi(it.itemId.toString(), it.shortName, it.grams, colorIndex(it.foodId), shapeIndex(it.foodId), asleep = meal?.eaten == true, locked = it.locked)
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (step == null && screen == Screen.DIAGNOSTICS) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) { SolverRoute() }
            }
        } else {
            StigScreenLayout(
                controller = controller,
                modifier = Modifier.fillMaxSize(),
                scene = { bounds ->
                    StigScene(
                        mode = mode,
                        rays = if (step == null && ui.hasMenuToday) rays else emptyList(),
                        selectedRay = if (step == null) selectedRay else null,
                        onRayTap = { if (step == null) selectedRay = it },
                        stageBounds = bounds,
                        modifier = Modifier.fillMaxSize(),
                        blobs = if (step == null && mode == StigMode.MEAL) blobs else emptyList(),
                        onBlobTap = { id -> sheetFood = meal?.lines?.firstOrNull { it.itemId.toString() == id } },
                        onBlobEaten = { id -> id.toLongOrNull()?.let(vm::eat) },
                        happy = flash || (step == OnboardingStep.WORK && setup.state == SetupUi.State.DONE),
                        full = full,
                        background = background,
                        controller = controller,
                    )
                },
            ) { stage ->
                Column(Modifier.weight(1f)) {
                    if (step != null) {
                        OnboardingScreen(
                            stage = stage,
                            step = step,
                            answers = answers,
                            today = ui.today,
                            editing = editing,
                            plan = plan,
                            setup = setup,
                            onAnswers = vm::setAnswers,
                            onNext = ::onboardingNext,
                            onBack = ::onboardingBack,
                            onSkipAll = {
                                onboarding = OnboardingStep.WORK
                                vm.skipAll()
                            },
                            onBuild = {
                                onboarding = OnboardingStep.WORK
                                vm.buildPlan()
                            },
                            onAdjust = { onboarding = OnboardingStep.WEIGHT },
                            onFinish = {
                                onboarding = null
                                selectedRay = null
                                screen = Screen.HOME
                            },
                            onClose = if (editing) ({ onboarding = null }) else null,
                        )
                    } else when (screen) {
                        Screen.HOME -> HomeScreen(
                            stage = stage,
                            ui = ui,
                            rays = if (ui.hasMenuToday) rays else emptyList(),
                            selectedRay = selectedRay,
                            hideHeadline = flash,
                            busy = busy,
                            onMeal = {
                                selectedRay = null
                                mealName = it.name
                                screen = Screen.MEAL
                            },
                            onGym = {
                                ui.todayWorkout?.let { w ->
                                    vm.openWorkout(w)
                                    screen = Screen.GYM
                                }
                            },
                            onWeek = { screen = Screen.WEEK },
                            onData = { screen = Screen.DATA },
                            onGenerate = vm::generate,
                            onSetup = {
                                editing = ui.profileDone
                                vm.startOnboarding()
                                onboarding = OnboardingStep.WELCOME
                            },
                            onPoke = { controller.poke() },
                        )
                        Screen.MEAL -> if (meal != null) {
                            MealScreen(
                                stage = stage,
                                meal = meal,
                                busy = busy,
                                onBack = ::home,
                                onEatAll = { controller.eatAll() },
                                onUndo = { vm.uneatMeal(meal.meal) },
                            )
                        } else {
                            LaunchedEffect(Unit) { screen = Screen.HOME }
                        }
                        Screen.GYM -> if (g != null) {
                            GymScreen(
                                stage = stage,
                                gym = g,
                                demo = gymDemo,
                                loadStep = ui.routine?.loadStepKg ?: 2.0,
                                busy = busy,
                                onBack = ::home,
                                onExercise = vm::goToExercise,
                                onToggleAlternative = vm::toggleAlternative,
                                onLoad = vm::setLoad,
                                onReps = vm::setReps,
                                onRir = { vm.setRir(it) },
                                onSet = {
                                    vm.logSet()
                                    controller.lift()
                                },
                                onUndoSet = vm::undoLastSet,
                                onFinish = vm::finishWorkout,
                                onOpenDemo = { demoOpen = gymDemo },
                            )
                        }
                        Screen.WEEK -> WeekScreen(
                            ui = ui,
                            busy = busy,
                            onBack = ::home,
                            onFood = { sheetFood = it },
                            onGenerate = vm::generate,
                            onShopping = { shopping = true },
                            onUnban = vm::unban,
                            onWorkout = { w ->
                                vm.openWorkout(w)
                                screen = Screen.GYM
                            },
                        )
                        Screen.DATA -> SettingsScreen(
                            ui = ui,
                            busy = busy,
                            tolerance = tolerance,
                            onProfile = {
                                editing = true
                                vm.startOnboarding()
                                onboarding = OnboardingStep.WELCOME
                            },
                            onMath = { mathOpen = true },
                            onMeals = vm::setMeals,
                            onGenerate = vm::generate,
                            version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "" },
                            onBack = ::home,
                            onImport = pickFile,
                            onBackup = vm::exportBackup,
                            onExample = vm::loadExample,
                            onTolerance = {
                                tolerance = it.coerceIn(0, 20)
                                prefs.edit().putInt(KEY_TOLERANCE, tolerance).apply()
                                vm.setTolerance(tolerance)
                            },
                            onWeight = vm::logWeight,
                            onDeleteWeight = vm::deleteWeight,
                            onDiagnostics = { screen = Screen.DIAGNOSTICS },
                            onPoses = { screen = Screen.POSES },
                        )
                        Screen.POSES -> PosesScreen(onBack = { screen = Screen.DATA }, onOpen = { demoOpen = it })
                        Screen.DIAGNOSTICS -> Unit
                    }
                }
            }
        }

        Flash(xp = flashXp, caption = flashCaption, visible = flash, modifier = Modifier.padding(top = 140.dp))

        val food = sheetFood
        StigSheet(visible = food != null, title = food?.shortName ?: "", onClose = { sheetFood = null }) {
            if (food != null) {
                val locked = ui.locks.containsKey(food.foodId)
                var pricing by remember(food.itemId) { mutableStateOf(false) }
                Text(food.name, style = StigType.body, color = StigColors.ink)
                if (pricing) {
                    // Com o teclado aberto, a folha mostra só o preço: o botão de salvar fica à vista.
                    PriceEditor(
                        food = ui.foods[food.foodId],
                        open = true,
                        onOpen = {},
                        onSave = { price ->
                            vm.setKgPrice(food.foodId, price)
                            sheetFood = null
                        },
                    )
                    return@StigSheet
                }
                DisplayText("${food.grams} g", fontSize = 54.sp, color = StigColors.stig)
                Text(money(food.cost), style = StigType.label, color = StigColors.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(
                        if (locked) "Destravar" else "Travar",
                        onClick = {
                            vm.toggleLock(food.foodId)
                            say(if (locked) "Destravado: ${food.shortName}" else "Travado: ${food.shortName}")
                            sheetFood = null
                        },
                        modifier = Modifier.weight(1f),
                        style = BigButtonStyle.CREAM,
                    )
                    BigButton(
                        "Banir",
                        onClick = {
                            vm.ban(food.foodId)
                            sheetFood = null
                        },
                        modifier = Modifier.weight(1f),
                        style = BigButtonStyle.RUBI,
                    )
                }
                Text(
                    "Travado fica no cardápio mesmo quando eu montar de novo. Banido sai de todos os dias que você ainda não registrou, e dá para desfazer.",
                    style = StigType.body.copy(fontSize = 12.5.sp),
                    color = StigColors.ink,
                )
                PriceEditor(food = ui.foods[food.foodId], open = false, onOpen = { pricing = true }, onSave = {})
            }
        }

        StigSheet(visible = shopping, title = "Lista de compras", onClose = { shopping = false }) {
            Text("Soma do que ainda falta comer no cardápio. O peso é o do alimento como está lá: se é cozido, é peso cozido.", style = StigType.body.copy(fontSize = 12.5.sp), color = StigColors.ink)
            ui.shopping.take(40).forEach { line ->
                Row(Modifier.fillMaxWidth()) {
                    Text(line.name, style = StigType.body, color = StigColors.ink, modifier = Modifier.weight(1f))
                    Text("${grams(line.grams)}  ·  ${money(line.cost)}", style = StigType.label, color = StigColors.ink)
                }
            }
            DisplayText(money(ui.shopping.sumOf { it.cost }), fontSize = 30.sp, color = StigColors.stig)
        }

        StigSheet(visible = mathOpen, title = "A conta das metas", onClose = { mathOpen = false }) {
            if (mathOpen) PlanDetails(remember(ui.profile) { vm.savedPlan(ui.profile) })
        }

        val restore = pendingRestore
        StigSheet(visible = restore != null, title = "Restaurar backup?", onClose = { pendingRestore = null }) {
            Text(
                "Isso substitui tudo o que está no app: alimentos, ficha, cardápio, treinos, peso e XP. Se quiser guardar o que tem agora, salve um backup antes.",
                style = StigType.body,
                color = StigColors.ink,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Cancelar", onClick = { pendingRestore = null }, modifier = Modifier.weight(1f), style = BigButtonStyle.CREAM)
                BigButton(
                    "Restaurar",
                    onClick = {
                        restore?.let(vm::import)
                        pendingRestore = null
                    },
                    modifier = Modifier.weight(1f),
                    style = BigButtonStyle.RUBI,
                )
            }
        }

        val demo = demoOpen
        if (demo != null) DemoScreen(demo, onClose = { demoOpen = null })

        if (step == null && screen == Screen.DIAGNOSTICS) {
            RoundButton(RoundIcon.CLOSE, "Fechar o diagnóstico", { screen = Screen.DATA }, Modifier.padding(start = 12.dp, top = 44.dp))
        }

        StigToast(
            toast ?: "",
            visible = toast != null,
            onUndo = toastUndo?.let { undo ->
                {
                    vm.undoBan(undo)
                    toast = null
                }
            },
        )
    }
}

/**
 * Preço do alimento dentro da folha: mostra o preço por kg como se compra, diz se é estimativa e
 * deixa digitar o preço que a pessoa paga. É também o que a leitura de nota vai preencher.
 */
@Composable
private fun ColumnScope.PriceEditor(food: Food?, open: Boolean, onOpen: () -> Unit, onSave: (Double) -> Unit) {
    if (food == null) return
    var typed by remember(food.id) { mutableStateOf("") }
    val current = PriceMath.pricePerKgBought(food)
    Text(
        when {
            current == null -> "Sem preço: este alimento não entra no cardápio."
            food.priceEstimated -> "Preço estimado: ${money(current)} por kg, como você compra. Não é o preço do seu mercado."
            else -> "Seu preço: ${money(current)} por kg, como você compra."
        },
        style = StigType.label,
        color = StigColors.ink,
    )
    if (!open) {
        LinkButton(if (food.priceEstimated || current == null) "Informar o preço que eu pago" else "Mudar o preço", onOpen)
        return
    }
    val value = typed.replace(',', '.').toDoubleOrNull()
    val valid = value != null && value in PriceMath.KG_PRICE_RANGE
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("R$", style = StigType.label.copy(fontSize = 18.sp), color = StigColors.ink, modifier = Modifier.padding(bottom = 6.dp))
        DisplayText(typed.ifEmpty { "0" }, fontSize = 40.sp, color = StigColors.stig, maxLines = 1)
        Text("por kg, como você compra", style = StigType.label, color = StigColors.ink, modifier = Modifier.padding(bottom = 6.dp))
    }
    NumberPad(typed, { typed = it }, decimal = true, maxLength = 7, keyColor = StigColors.veil, decimals = 2)
    BigButton("Salvar preço", onClick = { value?.let(onSave) }, enabled = valid)
}
