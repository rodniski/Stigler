package app.stigler.ui.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.ui.AppUi
import app.stigler.ui.stig.BigButton
import app.stigler.ui.stig.BigButtonStyle
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.stig.LinkButton
import app.stigler.ui.stig.Note
import app.stigler.ui.stig.RoundButton
import app.stigler.ui.stig.RoundIcon
import app.stigler.ui.stig.Stepper
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType
import java.time.LocalDate

/** Dados: importar, backup, peso e ajustes do solver. */
@Composable
internal fun ColumnScope.DataScreen(
    ui: AppUi,
    busy: Boolean,
    tolerance: Int,
    version: String,
    onBack: () -> Unit,
    onImport: () -> Unit,
    onBackup: () -> Unit,
    onExample: () -> Unit,
    onTolerance: (Int) -> Unit,
    onWeight: (Double) -> Unit,
    onDeleteWeight: (String) -> Unit,
    onDiagnostics: () -> Unit,
    onPoses: () -> Unit,
) {
    var weight by rememberSaveable { mutableStateOf("") }
    val small = StigType.body.copy(fontSize = 13.sp)
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(RoundIcon.BACK, "Voltar para o Stig", onBack)
        Column {
            DisplayText("Dados")
            Text("tudo fica só neste aparelho", style = StigType.body.copy(fontSize = 13.5.sp), color = StigColors.ink)
        }
    }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (ui.exampleData) Note("Você está usando dados de exemplo, que são fictícios. Importe os seus arquivos para substituir.")
        DisplayText("Arquivos", fontSize = 24.sp)
        Text(
            "Importe em JSON os alimentos com preços e metas, a ficha de treino ou um backup. O formato de cada arquivo está em docs/formatos.md no repositório.",
            style = small,
            color = StigColors.ink,
        )
        BigButton("Importar arquivo", onClick = onImport, enabled = !busy)
        BigButton("Salvar backup", onClick = onBackup, style = BigButtonStyle.CREAM, enabled = !busy && ui.hasFoods)
        Text(
            "O backup leva alimentos, metas, ficha, cardápio, treinos, peso e XP. Ele fica onde você salvar; o app não envia nada. Restaurar um backup substitui o que está no app.",
            style = small,
            color = StigColors.ink,
        )
        if (!ui.hasFoods || ui.exampleData) {
            BigButton("Carregar dados de exemplo", onClick = onExample, style = BigButtonStyle.ALT, enabled = !busy)
        }

        DisplayText("Peso", fontSize = 24.sp)
        Text("É só registro, para você acompanhar. Peso nunca vale XP.", style = small, color = StigColors.ink)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = weight,
                onValueChange = { v -> weight = v.filter { it.isDigit() || it == ',' || it == '.' }.take(6) },
                label = { Text("kg de hoje") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            BigButton(
                "Registrar",
                onClick = {
                    weight.replace(',', '.').toDoubleOrNull()?.let(onWeight)
                    weight = ""
                },
                modifier = Modifier.weight(1f),
                style = BigButtonStyle.ALT,
                enabled = weight.replace(',', '.').toDoubleOrNull() != null,
            )
        }
        ui.weights.take(5).forEach { w ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val date = runCatching { LocalDate.parse(w.date) }.getOrNull()
                Text(
                    (date?.let { "%02d/%02d".format(it.dayOfMonth, it.monthValue) } ?: w.date) + "  ·  ${kg(w.kg)} kg",
                    style = StigType.body,
                    color = StigColors.ink,
                    modifier = Modifier.weight(1f),
                )
                LinkButton("apagar", onClick = { onDeleteWeight(w.date) })
            }
        }

        DisplayText("Solver", fontSize = 24.sp)
        Stepper("Tolerância de otimalidade, %", "$tolerance", { onTolerance(tolerance - 1) }, { onTolerance(tolerance + 1) }, valueColor = StigColors.ink)
        Text(
            "O cardápio pode custar até $tolerance% a mais que o mínimo possível. Tolerância maior responde mais rápido; zero procura o mínimo exato. As metas nunca são afrouxadas.",
            style = small,
            color = StigColors.ink,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LinkButton("Diagnóstico do solver", onDiagnostics)
            LinkButton("Folha de poses", onPoses)
        }
        Text("Stigler $version · código aberto, licença MIT", style = small, color = StigColors.ink)
    }
}
