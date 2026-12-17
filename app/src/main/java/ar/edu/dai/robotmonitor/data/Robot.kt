package ar.edu.dai.robotmonitor.data

import ar.edu.dai.robotmonitor.local.RobotEntity
import ar.edu.dai.robotmonitor.remote.RobotDto

/** Modelo que usa la UI: no depende de Retrofit ni de Room. */
data class Robot(
    val id: String,
    val name: String,
    val sector: String,
    val battery: Int,
    val status: String,
    val updatedAt: Long // epoch ms de la muestra de telemetría
)

internal fun RobotEntity.toDomain() = Robot(id, name, sector, battery, status, updatedAt)

internal fun RobotDto.toEntity() = RobotEntity(id, name, sector, battery, status, updatedAt)
