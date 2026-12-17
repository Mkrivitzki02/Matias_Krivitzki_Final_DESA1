package ar.edu.dai.robotmonitor

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import ar.edu.dai.robotmonitor.data.RefreshResult
import ar.edu.dai.robotmonitor.data.RoomRobotRepository
import ar.edu.dai.robotmonitor.local.RobotDatabase
import ar.edu.dai.robotmonitor.local.RobotEntity
import ar.edu.dai.robotmonitor.remote.OperationReply
import ar.edu.dai.robotmonitor.remote.RobotApi
import ar.edu.dai.robotmonitor.remote.RobotDto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType
import okhttp3.ResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.HttpException
import retrofit2.Response
import java.net.SocketTimeoutException

@RunWith(AndroidJUnit4::class)
class RepositoryRoomTest {
    private lateinit var db: RobotDatabase
    private val api = FakeApi()

    class FakeApi : RobotApi {
        var next: () -> List<RobotDto> = { emptyList() }
        override suspend fun obtenerRobots() = next()
        override suspend fun solicitarOperacion(id: String) = OperationReply(true, "ok")
    }

    private fun dto(id: String) = RobotDto(id, "N$id", "S", 50, "IDLE", 1L)

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), RobotDatabase::class.java).build()
    }
    @After fun tearDown() = db.close()

    private fun repo() = RoomRobotRepository(api, db.robotDao(), clock = { 42L })

    @Test fun exitoReemplazaYGuardaHora() = runBlocking {
        api.next = { listOf(dto("R01"), dto("R02")) }
        assertEquals(RefreshResult.Ok, repo().refresh())
        assertEquals(listOf("R01", "R02"), repo().robots.first().map { it.id })
        assertEquals(42L, repo().lastSuccessAt.first())
    }

    @Test fun listaVaciaValidaVaciaLaFlota() = runBlocking {
        api.next = { listOf(dto("R01")) }; repo().refresh()
        api.next = { emptyList() }
        assertEquals(RefreshResult.Ok, repo().refresh())
        assertTrue(repo().robots.first().isEmpty())
        assertNotNull(repo().lastSuccessAt.first())
    }

    @Test fun timeoutY503NoBorranDatos() = runBlocking {
        api.next = { listOf(dto("R01")) }; repo().refresh()
        api.next = { throw SocketTimeoutException("timeout") }
        assertTrue(repo().refresh() is RefreshResult.Failed)
        api.next = { throw HttpException(Response.error<Any>(503,
            ResponseBody.create(MediaType.parse("application/json"), "{}"))) }
        val r = repo().refresh()
        assertTrue(r is RefreshResult.Failed && r.reason.contains("503"))
        assertEquals(listOf("R01"), repo().robots.first().map { it.id })
    }

    @Test fun idsRepetidosNoTocanRoom() = runBlocking {
        api.next = { listOf(dto("R01")) }; repo().refresh()
        api.next = { listOf(dto("R09"), dto("R09")) }
        assertTrue(repo().refresh() is RefreshResult.Failed)
        assertEquals(listOf("R01"), repo().robots.first().map { it.id })
    }

    @Test fun reemplazoEsAtomico() = runBlocking {
        val dao = db.robotDao()
        dao.reemplazarFlota(listOf(RobotEntity("R01", "A", "S", 50, "IDLE", 1)), 10L)
        // Si el insert falla a mitad, el DELETE también se deshace.
        try {
            dao.reemplazarFlota(listOf(RobotEntity("R02", "B", "S", 50, "IDLE", 1),
                RobotEntity("R02", "B", "S", 50, "IDLE", 1)), 20L)
            fail("Debía fallar")
        } catch (e: SQLiteConstraintException) { }
        assertEquals(listOf("R01"), dao.observarTodos().first().map { it.id })
        assertEquals(10L, dao.observarSync().first()?.lastSuccessAt)
    }
}
