package ar.edu.dai.robotmonitor.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "robots")
data class RobotEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sector: String,
    val battery: Int,
    val status: String,
    val updatedAt: Long
)

/**
 * Fila única que recuerda cuándo hubo una consulta exitosa.
 * Permite distinguir "flota vacía confirmada" de "nunca se cargó nada",
 * incluso después de la muerte del proceso.
 */
@Entity(tableName = "sync_info")
data class SyncInfoEntity(
    @PrimaryKey val id: Int = 0,
    val lastSuccessAt: Long
)

@Dao
abstract class RobotDao {
    @Query("SELECT * FROM robots ORDER BY id")
    abstract fun observarTodos(): Flow<List<RobotEntity>>

    @Query("SELECT * FROM sync_info WHERE id = 0")
    abstract fun observarSync(): Flow<SyncInfoEntity?>

    @Query("DELETE FROM robots")
    protected abstract suspend fun eliminarTodos()

    // ABORT: un ID repetido hace fallar la transacción completa (no se pierde la flota anterior).
    @Insert(onConflict = OnConflictStrategy.ABORT)
    protected abstract suspend fun insertarTodos(robots: List<RobotEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun guardarSync(info: SyncInfoEntity)

    /**
     * Reemplazo atómico de la representación completa de la flota.
     * O se aplican los tres pasos o ninguno: Room nunca emite una flota a medio cargar.
     */
    @Transaction
    open suspend fun reemplazarFlota(robots: List<RobotEntity>, sincronizadoEn: Long) {
        eliminarTodos()
        insertarTodos(robots)
        guardarSync(SyncInfoEntity(lastSuccessAt = sincronizadoEn))
    }
}

// Versión 1: la app base nunca llegó a crear este archivo, así que no hace falta migración.
@Database(entities = [RobotEntity::class, SyncInfoEntity::class], version = 1, exportSchema = false)
abstract class RobotDatabase : RoomDatabase() {
    abstract fun robotDao(): RobotDao

    companion object {
        @Volatile private var instance: RobotDatabase? = null
        fun get(context: Context): RobotDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext,
                RobotDatabase::class.java, "robots.db").build().also { instance = it }
        }
    }
}
