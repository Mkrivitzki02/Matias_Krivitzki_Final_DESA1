# Gson utiliza reflexión para estos DTO de contrato HTTP.
-keep class ar.edu.dai.robotmonitor.remote.RobotDto { *; }
-keep class ar.edu.dai.robotmonitor.remote.OperationReply { *; }
-keep class ar.edu.dai.robotmonitor.remote.OperatorDto { *; }

# Lifecycle 2.8.3 + Compose UI 1.6 (BOM 2024.06): collectAsStateWithLifecycle busca por reflexión
# el LocalLifecycleOwner de Compose UI. Sin esta regla, R8 lo renombra y Release falla al abrir.
-keep class androidx.compose.ui.platform.AndroidCompositionLocals_androidKt { *; }
