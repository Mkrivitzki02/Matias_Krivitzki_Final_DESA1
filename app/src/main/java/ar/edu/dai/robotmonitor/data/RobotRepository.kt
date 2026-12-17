package ar.edu.dai.robotmonitor.data

import kotlinx.coroutines.flow.Flow

sealed interface RefreshResult {
    data object Ok : RefreshResult
    data class Failed(val reason: String) : RefreshResult
}

sealed interface OperationOutcome {
    data class Accepted(val detail: String) : OperationOutcome
    data class Rejected(val detail: String) : OperationOutcome
    /** No hubo respuesta válida: la operación pudo o no haberse registrado. */
    data class Unknown(val reason: String) : OperationOutcome
}

/**
 * Contrato de datos de la flota. El ViewModel depende de esta interfaz, no de Room ni de Retrofit:
 * se puede reemplazar por una implementación falsa en las pruebas.
 */
interface RobotRepository {
    /** Flota guardada localmente; emite de nuevo cada vez que cambia. */
    val robots: Flow<List<Robot>>

    /** Momento de la última consulta exitosa (null = nunca hubo una). */
    val lastSuccessAt: Flow<Long?>

    /** Consulta la flota completa y, si es válida, reemplaza la copia local. */
    suspend fun refresh(): RefreshResult

    /** Envía una solicitud de operación. No reintenta. */
    suspend fun solicitarOperacion(id: String): OperationOutcome
}
