package ar.edu.dai.robotmonitor.data

import ar.edu.dai.robotmonitor.mock.OperatorSource
import ar.edu.dai.robotmonitor.remote.ApiClient
import com.google.gson.JsonParseException
import retrofit2.HttpException
import java.io.IOException

sealed interface OperatorResult {
    data class Found(val origen: String, val name: String, val username: String) : OperatorResult
    data class Failed(val reason: String) : OperatorResult
}

/** Consulta auxiliar al directorio ficticio. No autentica ni autoriza operaciones. */
interface OperatorRepository {
    suspend fun consultar(): OperatorResult
}

/** Implementación que elige el GET público o el mock según mock_config.json (sin fallback automático). */
class ApiOperatorRepository(private val client: ApiClient) : OperatorRepository {
    override suspend fun consultar(): OperatorResult = try {
        val publico = client.operatorSource() == OperatorSource.PUBLIC
        val origen = if (publico) "HTTPS público" else "Mock local"
        val api = if (publico) client.publicOperator else client.mockOperator
        val ficha = api.consultarOperador()
        OperatorResult.Found(origen, ficha.name, ficha.username)
    } catch (e: HttpException) {
        OperatorResult.Failed("No se pudo consultar el operador (HTTP ${e.code()}).")
    } catch (e: IOException) {
        OperatorResult.Failed("No se pudo consultar el operador: sin conexión.")
    } catch (e: JsonParseException) {
        OperatorResult.Failed("No se pudo consultar el operador: respuesta inválida.")
    }
}
