package ar.edu.dai.robotmonitor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.edu.dai.robotmonitor.ui.FleetFilter
import ar.edu.dai.robotmonitor.ui.FleetStatus
import ar.edu.dai.robotmonitor.ui.FleetUiState
import ar.edu.dai.robotmonitor.ui.OperationState
import ar.edu.dai.robotmonitor.ui.RobotItem
import ar.edu.dai.robotmonitor.ui.RobotViewModel
import ar.edu.dai.robotmonitor.ui.formatearHora

private val Critico = Color(0xFFB3261E)
private val Ok = Color(0xFF1B6E3A)

class MainActivity : ComponentActivity() {
    private val viewModel: RobotViewModel by viewModels { RobotViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF174C72))) {
                // Recolección consciente del ciclo de vida: se pausa en segundo plano.
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val search by viewModel.search.collectAsStateWithLifecycle()
                RobotScreen(
                    state = state,
                    search = search,
                    onSearch = viewModel::setSearch,
                    onFilter = viewModel::setFilter,
                    onRefresh = viewModel::refresh,
                    onOperation = viewModel::solicitar,
                    onOperator = viewModel::consultarOperador,
                    onDismissNotice = viewModel::dismissNotice
                )
            }
        }
    }
}

/** Pantalla sin lógica de datos: dibuja el estado y avisa acciones. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RobotScreen(
    state: FleetUiState,
    search: String,
    onSearch: (String) -> Unit,
    onFilter: (FleetFilter) -> Unit,
    onRefresh: () -> Unit,
    onOperation: (String) -> Unit,
    onOperator: () -> Unit,
    onDismissNotice: () -> Unit
) {
    Scaffold { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("Robot Operations Monitor", style = MaterialTheme.typography.headlineSmall)
                Text("DAI · MVVM + Room", style = MaterialTheme.typography.labelMedium)
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("Operador", style = MaterialTheme.typography.titleSmall)
                        OutlinedButton(onClick = onOperator, enabled = !state.operator.loading) {
                            Text("Consultar operador")
                        }
                        if (state.operator.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(state.operator.text, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                OutlinedTextField(value = search, onValueChange = onSearch,
                    label = { Text("Buscar por nombre o ID") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = state.filter == FleetFilter.TODOS,
                        onClick = { onFilter(FleetFilter.TODOS) }, label = { Text("Todos") })
                    FilterChip(selected = state.filter == FleetFilter.CRITICOS,
                        onClick = { onFilter(FleetFilter.CRITICOS) },
                        label = { Text("Críticos (ERROR o < 20 %)") })
                }
            }
            item {
                Button(onClick = onRefresh, enabled = !state.refreshing,
                    modifier = Modifier.fillMaxWidth()) { Text("Actualizar") }
                if (state.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
                StatusBlock(state)
                state.notice?.let { msg ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF4E5)),
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        Row(Modifier.padding(10.dp)) {
                            Text(msg, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = onDismissNotice) { Text("OK") }
                        }
                    }
                }
            }
            if (state.status == FleetStatus.WithData) {
                item {
                    Text("Robots: ${state.items.size} de ${state.storedCount}",
                        style = MaterialTheme.typography.titleMedium)
                    if (state.items.isEmpty()) Text("Ningún robot coincide con el filtro o la búsqueda.")
                }
                items(state.items, key = { it.robot.id }) { item ->
                    RobotCard(item, onOperation = { onOperation(item.robot.id) })
                }
            }
        }
    }
}

@Composable
private fun StatusBlock(state: FleetUiState) {
    val style = MaterialTheme.typography.bodyMedium
    when (val s = state.status) {
        FleetStatus.InitialLoading -> Text("Carga inicial: consultando la flota...", style = style)
        FleetStatus.EmptyConfirmed ->
            Text("Flota vacía confirmada (consulta exitosa de las ${state.lastSuccessText}).", style = style)
        is FleetStatus.ErrorNoData ->
            Text("Error sin datos guardados: ${s.message}", style = style, color = Critico)
        FleetStatus.WithData ->
            Text("Datos de la consulta exitosa de las ${state.lastSuccessText}.", style = style)
    }
    // Error con datos almacenados (incluye una flota vacía ya confirmada).
    if (state.lastError != null && state.status !is FleetStatus.ErrorNoData) {
        Text("Error al actualizar: ${state.lastError} Se muestran los últimos datos válidos.",
            style = style, color = Critico)
    }
}

@Composable
private fun RobotCard(item: RobotItem, onOperation: () -> Unit) {
    val robot = item.robot
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("${robot.id} · ${robot.name}", style = MaterialTheme.typography.titleMedium)
            Text("Sector: ${robot.sector}")
            Text("Batería: ${robot.battery} % · Estado: ${robot.status}",
                color = if (item.critical) Critico else Color.Unspecified)
            if (item.critical) Text("CRÍTICO", color = Critico, style = MaterialTheme.typography.labelLarge)
            LinearProgressIndicator(progress = { (robot.battery / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth())
            Text("Telemetría: hace ${item.ageSeconds} s", style = MaterialTheme.typography.bodySmall)
            Button(onClick = onOperation, enabled = item.blockReason == null,
                modifier = Modifier.fillMaxWidth()) { Text("Solicitar operación") }
            item.blockReason?.let {
                Text("No disponible: $it", style = MaterialTheme.typography.bodySmall)
            }
            OperationText(item.operation)
        }
    }
}

@Composable
private fun OperationText(op: OperationState?) {
    if (op == null) return
    val style = MaterialTheme.typography.bodyMedium
    when (op) {
        is OperationState.Sending -> {
            Text("Solicitud en curso (enviada ${formatearHora(op.at)})...", style = style)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        is OperationState.Accepted -> Text(
            "Aceptada por el gateway a las ${formatearHora(op.at)}. " +
                "No confirma que el robot la haya ejecutado.", style = style, color = Ok)
        is OperationState.Rejected -> Text(
            "Rechazada explícitamente a las ${formatearHora(op.at)}: ${op.detail}", style = style, color = Critico)
        is OperationState.Unknown -> Text(
            "Resultado desconocido (${op.reason}) a las ${formatearHora(op.at)}. " +
                "La solicitud pudo haberse registrado: verificá antes de volver a solicitar. " +
                "No se reenvía automáticamente.", style = style, color = Color(0xFF8A5A00))
    }
}
