package team.bjtuss.bjtuselfservice.classroom

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClassroomStorageTest {
    @Test
    fun refreshedCatalogRemovesRetiredRoomsAndKeepsRealZero() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, ClassroomDatabase::class.java).build()
        try {
            val first =
                Classroom(
                    1,
                    "8103",
                    8,
                    capacity = 60,
                    floor = 1,
                    scheduleAliases = listOf("八教8103"),
                    occupancy =
                        Occupancy(count = 0, capacity = 60, stale = false, quality = "valid"),
                )
            val retired = first.copy(id = 2, name = "retired")
            database.dao().replaceRooms(8, listOf(first, retired).map { CachedRoom.from(it, 1L) })
            database.dao().replaceRooms(8, listOf(CachedRoom.from(first, 2L)))
            val cached = database.dao().rooms(8).single().room()
            assertEquals(1, cached.floor)
            assertEquals(0, cached.occupancy?.count)
            assertNull(cached.streams)
            assertEquals(listOf("八教8103"), cached.scheduleAliases)
        } finally {
            database.close()
        }
    }
}
