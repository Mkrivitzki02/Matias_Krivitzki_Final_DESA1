package ar.edu.dai.robotmonitor.data

import ar.edu.dai.robotmonitor.local.RobotDao
import ar.edu.dai.robotmonitor.remote.RobotApi
import com.google.gson.JsonParseException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import retrofit2.HttpException
import java.io.IOException

/**
 * Implementación con Room + Retrofit. Única fuente de verdad de la flota: Room.
 * La red solo reemplaza la copia local
 * cuando devuelve una representación completa y válida.
 */
class RoomRobotRepository(
    private val api: RobotApi,
    private val dao: RobotDao,
    private val clock: () -> Long = { System.currentTimeMillis() }
) : RobotRepository {
    override val robots: Flow<List<Robot>> = dao.observarTodos().map { list -> list.map { it.toDomain() } }

    override val lastSuccessAt: Flow<Long?> = dao.observarSync().map { it?.lastSuccessAt }

    override suspend fun refresh(): RefreshResult {
        val dtos = try {
            api.obtenerRobots()
        } catch (e: HttpException) {
            return RefreshResult.Failed("El servidor respondió HTTP ${e.code()}.")
        } catch (e: IOException) {
            // Incluye timeout, red caída y mock_config.json inválido.
            return RefreshResult.Failed("Sin comunicación: ${e.message ?: "error de red"}.")
        } catch (e: JsonParseException) {
            return RefreshResult.Failed("Respuesta con formato inválido.")
        }
        if (dtos.map { it.id }.toSet().size != dtos.size) {
            return RefreshResult.Failed("Respuesta inválida: IDs repetidos.")
        }
        // Lista vacía válida = flota vacía confirmada: también se reemplaza.
        dao.reemplazarFlota(dtos.map { it.toEntity() }, clock())
        return RefreshResult.Ok
    }

    override suspend fun solicitarOperacion(id: String): OperationOutcome = try {
        val reply = api.solicitarOperacion(id)
        if (reply.accepted) OperationOutcome.Accepted(reply.detail)
        else OperationOutcome.Rejected(reply.detail)
    } catch (e: HttpException) {
        OperationOutcome.Unknown("HTTP ${e.code()}")
    } catch (e: IOException) {
        OperationOutcome.Unknown(e.message ?: "sin respuesta")
    } catch (e: JsonParseException) {
        OperationOutcome.Unknown("respuesta ilegible")
    }
}
