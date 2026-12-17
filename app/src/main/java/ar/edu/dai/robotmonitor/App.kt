package ar.edu.dai.robotmonitor

import android.app.Application
import ar.edu.dai.robotmonitor.data.ApiOperatorRepository
import ar.edu.dai.robotmonitor.data.OperatorRepository
import ar.edu.dai.robotmonitor.data.RobotRepository
import ar.edu.dai.robotmonitor.data.RoomRobotRepository
import ar.edu.dai.robotmonitor.local.RobotDatabase
import ar.edu.dai.robotmonitor.mock.MockSettings
import ar.edu.dai.robotmonitor.remote.ApiClient

/**
 * Contenedor de dependencias: una sola instancia por proceso (sobrevive a la rotación).
 * Acá se eligen las implementaciones; el resto de la app solo conoce las interfaces.
 */
class App : Application() {
    private val client by lazy { ApiClient(MockSettings(this)) }
    val robotRepository: RobotRepository by lazy { RoomRobotRepository(client.api, RobotDatabase.get(this).robotDao()) }
    val operatorRepository: OperatorRepository by lazy { ApiOperatorRepository(client) }
}
