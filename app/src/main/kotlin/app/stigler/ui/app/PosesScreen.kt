package app.stigler.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stigler.core.demo.DemoExercise
import app.stigler.core.demo.DemoLibrary
import app.stigler.core.demo.DemoRenderer
import app.stigler.ui.demo.ExercisePose
import app.stigler.ui.stig.DisplayText
import app.stigler.ui.stig.RoundButton
import app.stigler.ui.stig.RoundIcon
import app.stigler.ui.theme.StigColors
import app.stigler.ui.theme.StigType

/** Folha de poses: início e fim de cada exercício da biblioteca, para revisão. */
@Composable
internal fun ColumnScope.PosesScreen(onBack: () -> Unit, onOpen: (DemoExercise) -> Unit) {
    val all = remember { DemoLibrary.all.values.toList() }
    Row(
        Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundButton(RoundIcon.BACK, "Voltar", onBack)
        Column {
            DisplayText("Exercícios")
            Text("${all.size} exercícios · toque para ver o movimento", style = StigType.body.copy(fontSize = 13.5.sp), color = StigColors.ink)
        }
    }
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(all, key = { it.id }) { ex ->
            Column(
                Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Ver o movimento") { onOpen(ex) },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DisplayText(ex.name, fontSize = 19.sp)
                Text(ex.muscle, style = StigType.body.copy(fontSize = 12.5.sp), color = StigColors.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ex.poses.indices.forEach { i ->
                        ExercisePose(
                            ex,
                            i,
                            Modifier
                                .weight(1f)
                                .aspectRatio(if (ex.poses.size > 2) 0.82f else 1.08f)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(DemoRenderer.background(ex))),
                            margin = 6.dp,
                        )
                    }
                }
            }
        }
    }
}
