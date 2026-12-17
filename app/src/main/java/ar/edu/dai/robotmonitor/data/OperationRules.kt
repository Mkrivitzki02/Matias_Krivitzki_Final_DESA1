package ar.edu.dai.robotmonitor.data

/**
 * Reglas del negocio, puras y testeables. Las usan tanto la UI (para habilitar el botón)
 * como el ViewModel al procesar la acción, así la regla no depende del botón.
 */
object OperationRules {
    const val BATERIA_MINIMA = 20
    const val ANTIGUEDAD_MAXIMA_MS = 30_000L
    const val IDLE = "IDLE"
    const val ERROR = "ERROR"

    /** Crítico: estado ERROR o batería estrictamente inferior al 20 %. */
    fun esCritico(robot: Robot): Boolean =
        robot.status == ERROR || robot.battery < BATERIA_MINIMA

    fun antiguedadMs(robot: Robot, ahora: Long): Long = ahora - robot.updatedAt

    /**
     * Devuelve por qué NO se puede solicitar una operación, o null si se cumplen las cuatro
     * condiciones: IDLE, batería >= 20 %, telemetría de 30 s o menos y nada en curso.
     */
    fun motivoBloqueo(robot: Robot, ahora: Long, solicitudEnCurso: Boolean): String? {
        val edadMs = antiguedadMs(robot, ahora)
        return when {
            solicitudEnCurso -> "Ya hay una solicitud en curso para ${robot.id}."
            robot.status != IDLE -> "Estado ${robot.status}: solo se puede solicitar en IDLE."
            robot.battery < BATERIA_MINIMA -> "Batería ${robot.battery} %: el mínimo es $BATERIA_MINIMA %."
            edadMs > ANTIGUEDAD_MAXIMA_MS ->
                "Telemetría de ${edadMs / 1000} s: el máximo es ${ANTIGUEDAD_MAXIMA_MS / 1000} s. Actualizá la flota."
            else -> null
        }
    }
}
