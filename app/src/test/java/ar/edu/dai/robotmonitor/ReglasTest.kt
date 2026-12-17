package ar.edu.dai.robotmonitor

import ar.edu.dai.robotmonitor.data.OperationRules
import ar.edu.dai.robotmonitor.data.Robot
import ar.edu.dai.robotmonitor.ui.FleetFilter
import ar.edu.dai.robotmonitor.ui.FleetStatus
import ar.edu.dai.robotmonitor.ui.derivarEstado
import ar.edu.dai.robotmonitor.ui.filtrar
import org.junit.Assert.*
import org.junit.Test

class ReglasTest {
    private val ahora = 1_000_000_000L
    private fun robot(id: String = "R01", battery: Int = 65, status: String = "IDLE", edadMs: Long = 2_000) =
        Robot(id, "N$id", "S", battery, status, ahora - edadMs)

    @Test fun habilitadoCuandoSeCumplenLasCuatro() =
        assertNull(OperationRules.motivoBloqueo(robot(), ahora, solicitudEnCurso = false))

    @Test fun bateria20PermiteY19Bloquea() {
        assertNull(OperationRules.motivoBloqueo(robot(battery = 20), ahora, false))
        assertNotNull(OperationRules.motivoBloqueo(robot(battery = 19), ahora, false))
    }

    @Test fun antiguedad30sPermiteY30_001Bloquea() {
        assertNull(OperationRules.motivoBloqueo(robot(edadMs = 30_000), ahora, false))
        assertNotNull(OperationRules.motivoBloqueo(robot(edadMs = 30_001), ahora, false))
    }

    @Test fun soloIdle() {
        assertNotNull(OperationRules.motivoBloqueo(robot(status = "WORKING"), ahora, false))
        assertNotNull(OperationRules.motivoBloqueo(robot(status = "ERROR"), ahora, false))
    }

    @Test fun enCursoBloquea() =
        assertNotNull(OperationRules.motivoBloqueo(robot(), ahora, solicitudEnCurso = true))

    @Test fun criticoEsErrorOBateriaEstrictamenteMenorA20() {
        assertTrue(OperationRules.esCritico(robot(status = "ERROR", battery = 80)))
        assertTrue(OperationRules.esCritico(robot(battery = 19)))
        assertFalse(OperationRules.esCritico(robot(battery = 20)))
        assertFalse(OperationRules.esCritico(robot(status = "WORKING", battery = 65)))
    }

    @Test fun filtroCriticosConFlotaNormal() {
        // Escenario NORMAL: R01 65 IDLE, R02 15 IDLE, R03 80 ERROR -> críticos R02 y R03.
        val flota = listOf(robot("R01", 65), robot("R02", 15), robot("R03", 80, "ERROR"))
        assertEquals(listOf("R02", "R03"), filtrar(flota, FleetFilter.CRITICOS, "").map { it.id })
        assertEquals(3, filtrar(flota, FleetFilter.TODOS, "").size)
        assertEquals(listOf("R03"), filtrar(flota, FleetFilter.CRITICOS, "r03").map { it.id })
    }

    @Test fun losCuatroEstados() {
        assertEquals(FleetStatus.InitialLoading, derivarEstado(false, 0, null, null))
        assertEquals(FleetStatus.InitialLoading, derivarEstado(true, 0, null, null))
        assertEquals(FleetStatus.EmptyConfirmed, derivarEstado(true, 0, 123L, null))
        assertEquals(FleetStatus.EmptyConfirmed, derivarEstado(true, 0, 123L, "falló"))
        assertEquals(FleetStatus.ErrorNoData("falló"), derivarEstado(true, 0, null, "falló"))
        assertEquals(FleetStatus.WithData, derivarEstado(true, 3, 123L, "falló"))
    }
}
