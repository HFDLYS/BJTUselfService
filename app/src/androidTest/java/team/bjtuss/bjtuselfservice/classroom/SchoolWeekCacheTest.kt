package team.bjtuss.bjtuselfservice.classroom

import android.database.sqlite.SQLiteDatabase
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import team.bjtuss.bjtuselfservice.viewmodel.ClassroomViewModel

@RunWith(AndroidJUnit4::class)
class SchoolWeekCacheTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val monday = Instant.parse("2026-11-02T00:00:00Z").toEpochMilli()

    private fun snapshot(at: Long = monday, value: Int = 0) =
        SchoolWeek(
            schoolWeekStart(at),
            9,
            at,
            mapOf("SX101" to List(49) { if (it == 48) -1 else value }),
        )

    private fun database() =
        Room.inMemoryDatabaseBuilder(context, ClassroomDatabase::class.java).build()

    @Test
    fun savedWeekSurvivesRepositoryRecreationAndConcurrentRefreshesCoalesce() = runBlocking {
        val db = database()
        try {
            val calls = AtomicInteger(0)
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<Unit>()
            val repo =
                SchoolScheduleRepository(
                    db.schoolWeeks(),
                    {
                        calls.incrementAndGet()
                        started.complete(Unit)
                        finish.await()
                        snapshot()
                    },
                    { monday },
                )
            val first = async { repo.refresh() }
            started.await()
            val second = async { repo.refresh() }
            yield()
            finish.complete(Unit)
            first.await()
            second.await()
            assertEquals(1, calls.get())
            repo.refresh()
            assertEquals(1, calls.get())
            val cold =
                SchoolScheduleRepository(
                    db.schoolWeeks(),
                    { throw IOException("offline") },
                    { monday + 6 * 86_400_000L },
                )
            assertEquals(snapshot(), cold.cached())
            assertEquals(-1, cold.cached()!!.forToday(monday + 6 * 86_400_000L)["SX101"]!![6])
        } finally {
            db.close()
        }
    }

    @Test
    fun currentWeekAppearsBeforeNetworkCompletesAndSurvivesRefreshFailure() = runBlocking {
        val db = database()
        val store = ViewModelStore()
        try {
            db.schoolWeeks().replace(snapshot())
            val started = CompletableDeferred<Unit>()
            val finish = CompletableDeferred<SchoolWeek>()
            val repo =
                SchoolScheduleRepository(
                    db.schoolWeeks(),
                    {
                        started.complete(Unit)
                        finish.await()
                    },
                    { monday },
                )
            val model = ClassroomViewModel(repo, { monday })
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                store.put("school", model)
            }
            withTimeout(5_000) { model.classroomMap.first { it["SX101"]?.firstOrNull() == 0 } }
            model.refreshClassroomMap(force = true)
            withTimeout(5_000) { started.await() }
            assertEquals(0, model.classroomMap.value["SX101"]!![0])
            assertFalse(model.schoolFailed.value)
            finish.completeExceptionally(IOException("offline"))
            withTimeout(5_000) { model.schoolSyncing.first { !it } }
            assertEquals(0, model.classroomMap.value["SX101"]!![0])
            assertFalse(model.schoolFailed.value)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { store.clear() }
            db.close()
        }
    }

    @Test
    fun newWeekCannotReusePreviousSnapshotEvenWhenAcademicWeekNumberRepeats() = runBlocking {
        val db = database()
        try {
            var now = monday
            var payload = snapshot()
            val repo = SchoolScheduleRepository(db.schoolWeeks(), { payload }, { now })
            repo.refresh()
            now += 7 * 86_400_000L
            assertNull(repo.cached())
            try {
                repo.refresh(force = true)
                fail("old-week response accepted")
            } catch (_: IllegalArgumentException) {}
            assertNull(db.schoolWeeks().metadata(schoolWeekStart(now)))
            payload = snapshot(now, 1)
            repo.refresh(force = true)
            assertEquals(1, repo.cached()!!.forToday(now)["SX101"]!![0])
            assertNull(db.schoolWeeks().metadata(schoolWeekStart(monday)))
        } finally {
            db.close()
        }
    }

    @Test
    fun failedAtomicReplacementDoesNotErasePreviousWeekData() = runBlocking {
        val db = database()
        try {
            val previous = snapshot()
            db.schoolWeeks().replace(previous)
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_school_insert BEFORE INSERT ON school_slots WHEN NEW.status=5 BEGIN SELECT RAISE(ABORT, 'fixture write failure'); END"
            )
            try {
                db.schoolWeeks().replace(snapshot(monday + 60_000, 5))
                fail()
            } catch (_: android.database.SQLException) {}
            assertEquals(previous, db.schoolWeeks().read(previous.weekStart))
        } finally {
            db.close()
        }
    }

    @Test
    fun versionOneUpgradePreservesRoomCountsAndAddsWeeklyTables() = runBlocking {
        val name = "school-week-migration-test.db"
        context.deleteDatabase(name)
        val path = context.getDatabasePath(name)
        path.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path, null).use { old ->
            old.execSQL(
                "CREATE TABLE buildings (id INTEGER NOT NULL PRIMARY KEY, name TEXT NOT NULL, roomCount INTEGER NOT NULL, savedAt INTEGER NOT NULL)"
            )
            old.execSQL(
                "CREATE TABLE rooms (id INTEGER NOT NULL PRIMARY KEY, buildingId INTEGER NOT NULL, buildingName TEXT NOT NULL, name TEXT NOT NULL, capacity INTEGER NOT NULL, floor INTEGER, aliases TEXT NOT NULL, count INTEGER, ratio REAL, quality TEXT NOT NULL, stale INTEGER NOT NULL, observedAt TEXT, attemptedAt TEXT, errorCode TEXT NOT NULL, latestAttemptStatus TEXT, savedAt INTEGER NOT NULL)"
            )
            old.execSQL("CREATE INDEX index_rooms_buildingId ON rooms(buildingId)")
            old.execSQL("INSERT INTO buildings VALUES (1,'building',1,1)")
            old.execSQL(
                "INSERT INTO rooms VALUES (1,1,'building','8103',60,1,'[]',0,0.0,'valid',0,NULL,NULL,'',NULL,1)"
            )
            old.version = 1
        }
        val upgraded =
            Room.databaseBuilder(context, ClassroomDatabase::class.java, name)
                .addMigrations(ClassroomDatabase.MIGRATION_1_2)
                .build()
        try {
            assertEquals(0, upgraded.dao().rooms(1).single().count)
            assertEquals(1, upgraded.dao().rooms(1).single().floor)
            upgraded.schoolWeeks().replace(snapshot())
            assertEquals(49, upgraded.schoolWeeks().slots(snapshot().weekStart).size)
        } finally {
            upgraded.close()
            context.deleteDatabase(name)
        }
    }
}
