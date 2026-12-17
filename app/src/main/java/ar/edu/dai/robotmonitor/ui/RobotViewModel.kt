package ar.edu.dai.robotmonitor.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ar.edu.dai.robotmonitor.App
import ar.edu.dai.robotmonitor.data.OperationOutcome
import ar.edu.dai.robotmonitor.data.OperationRules
import ar.edu.dai.robotmonitor.data.OperatorRepository
import ar.edu.dai.robotmonitor.data.OperatorResult
import ar.edu.dai.robotmonitor.data.RefreshResult
import ar.edu.dai.robotmonitor.data.Robot
import ar.edu.dai.robotmonitor.data.RobotRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class FleetFilter { TODOS, CRITICOS }

/** Los cuatro estados que pide la consigna para la flota. */
sealed interface FleetStatus {
    data object InitialLoading : FleetStatus
    data object EmptyConfirmed : FleetStatus
    data class ErrorNoData(val message: String) : FleetStatus
    data object WithData : FleetStatus
}

sealed interface OperationState {
    val at: Long
    data class Sending(override val at: Long) : OperationState
    data class Accepted(val detail: String, override val at: Long) : OperationState
    data class Rejected(val detail: String, override val at: Long) : OperationState
    data class Unknown(val reason: String, override val at: Long) : OperationState
}

data class RobotItem(
    val robot: Robot,
    val ageSeconds: Long,
    val critical: Boolean,
    val blockReason: String?,
    val operation: OperationState?
)

data class OperatorUi(val loading: Boolean = false, val text: String = "Sin consulta")

data class FleetUiState(
    val status: FleetStatus = FleetStatus.InitialLoading,
    val items: List<RobotItem> = emptyList(),
    val storedCount: Int = 0,
    val filter: FleetFilter = FleetFilter.TODOS,
    val refreshing: Boolean = false,
    val lastError: String? = null,
    val lastSuccessText: String? = null,
    val operator: OperatorUi = OperatorUi(),
    val notice: String? = null
)

/** Función pura: decide cuál de los cuatro estados mostrar. */
fun derivarEstado(roomCargado: Boolean, cantidad: Int, lastSuccessAt: Long?, error: String?): FleetStatus = when {
    !roomCargado -> FleetStatus.InitialLoading
    cantidad > 0 -> FleetStatus.WithData
    lastSuccessAt != null -> FleetStatus.EmptyConfirmed
    error != null -> FleetStatus.ErrorNoData(error)
    else -> FleetStatus.InitialLoading
}

/** Filtro + búsqueda. Crítico = ERROR o batería < 20 %. */
fun filtrar(robots: List<Robot>, filtro: FleetFilter, busqueda: String): List<Robot> {
    val q = busqueda.trim()
    return robots
        .filter { filtro == FleetFilter.TODOS || OperationRules.esCritico(it) }
        .filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) || it.id.contains(q, ignoreCase = true) }
}

// DateTimeFormatter es inmutable: se crea una sola vez (no en cada recomposición).
private val HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
fun formatearHora(epochMs: Long): String = HORA.format(Instant.ofEpochMilli(epochMs))

private const val KEY_FILTER = "filter"
private const val KEY_SEARCH = "search"

@OptIn(FlowPreview::class)
class RobotViewModel(
    private val repository: RobotRepository,
    private val operatorRepository: OperatorRepository,
    private val savedState: SavedStateHandle,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    // Filtro y búsqueda en SavedStateHandle: sobreviven a la rotación y a la muerte del proceso.
    private val filter: StateFlow<String> = savedState.getStateFlow(KEY_FILTER, FleetFilter.TODOS.name)
    val search: StateFlow<String> = savedState.getStateFlow(KEY_SEARCH, "")

    // null = Room todavía no emitió (primer instante de la apertura).
    private val storedRobots: StateFlow<List<Robot>?> =
        repository.robots.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val refreshing = MutableStateFlow(false)
    private val lastError = MutableStateFlow<String?>(null)
    private val operations = MutableStateFlow<Map<String, OperationState>>(emptyMap())
    private val operator = MutableStateFlow(OperatorUi())
    private val notice = MutableStateFlow<String?>(null)

    private var refreshJob: Job? = null
    private var operatorJob: Job? = null

    // Reloj para que la antigüedad (y el bloqueo de 30 s) avance sin recomponer a mano.
    private val ticker = flow { while (true) { emit(clock()); delay(1_000) } }

    // Debounce de 300 ms al escribir; borrar la búsqueda aplica en el acto.
    private val appliedSearch = search.debounce { if (it.isEmpty()) 0L else 300L }

    private data class DataIn(val robots: List<Robot>?, val lastSuccess: Long?, val filter: FleetFilter, val search: String)
    private data class UiIn(val refreshing: Boolean, val error: String?, val ops: Map<String, OperationState>,
                            val operator: OperatorUi, val notice: String?)

    val uiState: StateFlow<FleetUiState> = combine(
        combine(storedRobots, repository.lastSuccessAt, filter, appliedSearch) { r, s, f, q ->
            DataIn(r, s, FleetFilter.valueOf(f), q)
        },
        combine(refreshing, lastError, operations, operator, notice, ::UiIn),
        ticker
    ) { data, ui, now ->
        val stored = data.robots.orEmpty()
        FleetUiState(
            status = derivarEstado(data.robots != null, stored.size, data.lastSuccess, ui.error),
            items = filtrar(stored, data.filter, data.search).map { robot ->
                val op = ui.ops[robot.id]
                RobotItem(
                    robot = robot,
                    ageSeconds = (OperationRules.antiguedadMs(robot, now) / 1000).coerceAtLeast(0),
                    critical = OperationRules.esCritico(robot),
                    blockReason = OperationRules.motivoBloqueo(robot, now, op is OperationState.Sending),
                    operation = op
                )
            },
            storedCount = stored.size,
            filter = data.filter,
            refreshing = ui.refreshing,
            lastError = ui.error,
            lastSuccessText = data.lastSuccess?.let(::formatearHora),
            operator = ui.operator,
            notice = ui.notice
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FleetUiState())

    init {
        // Carga inicial: una vez por ViewModel, no por recomposición ni por rotación.
        refresh()
    }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            refreshing.value = true
            try {
                when (val result = repository.refresh()) {
                    RefreshResult.Ok -> lastError.value = null
                    is RefreshResult.Failed -> lastError.value = result.reason // Room queda intacto
                }
            } finally {
                refreshing.value = false
            }
        }
    }

    fun setFilter(value: FleetFilter) { savedState[KEY_FILTER] = value.name }

    fun setSearch(value: String) { savedState[KEY_SEARCH] = value }

    fun dismissNotice() { notice.value = null }

    /** Valida de nuevo aunque el botón ya lo haga: la regla no depende de la UI. */
    fun solicitar(id: String) {
        val robot = storedRobots.value?.firstOrNull { it.id == id }
        if (robot == null) {
            notice.value = "No se envió: $id ya no está en la flota."
            return
        }
        var motivo: String? = null
        // Chequear y marcar "en curso" en un solo paso atómico: dos toques no generan dos POST.
        operations.update { current ->
            motivo = OperationRules.motivoBloqueo(robot, clock(), current[id] is OperationState.Sending)
            if (motivo == null) current + (id to OperationState.Sending(clock())) else current
        }
        val bloqueo = motivo
        if (bloqueo != null) {
            notice.value = "No se envió la solicitud a $id. $bloqueo"
            return
        }
        notice.value = null
        viewModelScope.launch {
            val outcome = repository.solicitarOperacion(id)
            val now = clock()
            val state = when (outcome) {
                is OperationOutcome.Accepted -> OperationState.Accepted(outcome.detail, now)
                is OperationOutcome.Rejected -> OperationState.Rejected(outcome.detail, now)
                is OperationOutcome.Unknown -> OperationState.Unknown(outcome.reason, now)
            }
            // Nunca se reenvía sola: el resultado queda a la vista y decide el operador.
            operations.update { it + (id to state) }
        }
    }

    fun consultarOperador() {
        if (operatorJob?.isActive == true) return
        operatorJob = viewModelScope.launch {
            operator.value = OperatorUi(loading = true, text = "Consultando operador...")
            operator.value = when (val r = operatorRepository.consultar()) {
                is OperatorResult.Found -> OperatorUi(text = "${r.origen}: ${r.name} (${r.username})")
                is OperatorResult.Failed -> OperatorUi(text = r.reason)
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as App
                RobotViewModel(app.robotRepository, app.operatorRepository, createSavedStateHandle())
            }
        }
    }
}
