package team.bjtuss.bjtuselfservice.classroom

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "buildings")
data class CachedBuilding(
    @PrimaryKey val id: Int,
    val name: String,
    val roomCount: Int,
    val savedAt: Long,
)

@Entity(tableName = "rooms", indices = [Index("buildingId")])
data class CachedRoom(
    @PrimaryKey val id: Int,
    val buildingId: Int,
    val buildingName: String,
    val name: String,
    val capacity: Int,
    val floor: Int?,
    val aliases: String,
    val count: Int?,
    val ratio: Double?,
    val quality: String,
    val stale: Boolean,
    val observedAt: String?,
    val attemptedAt: String?,
    val errorCode: String,
    val latestAttemptStatus: String?,
    val savedAt: Long,
) {
    fun room() =
        Classroom(
            id,
            name,
            buildingId,
            buildingName,
            capacity,
            floor,
            Json.decodeFromString(aliases),
            Occupancy(
                count,
                capacity,
                ratio,
                quality,
                stale,
                observedAt,
                attemptedAt,
                latestAttemptStatus,
                errorCode,
            ),
        )

    companion object {
        fun from(room: Classroom, now: Long) =
            CachedRoom(
                room.id,
                room.buildingId,
                room.buildingName,
                room.name,
                room.capacity,
                room.floor,
                Json.encodeToString(room.scheduleAliases),
                room.occupancy?.count,
                room.occupancy?.occupancy,
                room.occupancy?.quality ?: "no_data",
                room.occupancy?.stale ?: true,
                room.occupancy?.observedAt,
                room.occupancy?.attemptedAt,
                room.occupancy?.errorCode ?: "",
                room.occupancy?.latestAttemptStatus,
                now,
            )
    }
}

@Dao
abstract class ClassroomDao {
    @Query("SELECT * FROM buildings ORDER BY id")
    abstract suspend fun buildings(): List<CachedBuilding>

    @Query("SELECT * FROM rooms WHERE buildingId=:id ORDER BY name")
    abstract suspend fun rooms(id: Int): List<CachedRoom>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putBuildings(rows: List<CachedBuilding>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putRooms(rows: List<CachedRoom>)

    @Query("DELETE FROM buildings") abstract suspend fun clearBuildings()

    @Query("DELETE FROM rooms WHERE buildingId=:id") abstract suspend fun clearRooms(id: Int)

    @Transaction
    open suspend fun replaceBuildings(rows: List<CachedBuilding>) {
        clearBuildings()
        putBuildings(rows)
    }

    @Transaction
    open suspend fun replaceRooms(id: Int, rows: List<CachedRoom>) {
        clearRooms(id)
        putRooms(rows)
    }
}

@Database(
    entities =
        [
            CachedBuilding::class,
            CachedRoom::class,
            CachedSchoolWeek::class,
            CachedSchoolSlot::class,
        ],
    version = 2,
    exportSchema = false,
)
abstract class ClassroomDatabase : RoomDatabase() {
    abstract fun dao(): ClassroomDao

    abstract fun schoolWeeks(): SchoolWeekDao

    companion object {
        @Volatile private var instance: ClassroomDatabase? = null
        val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `school_weeks` (`weekStart` TEXT NOT NULL, `academicWeek` INTEGER NOT NULL, `fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`weekStart`))"
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `school_slots` (`weekStart` TEXT NOT NULL, `roomName` TEXT NOT NULL, `day` INTEGER NOT NULL, `slot` INTEGER NOT NULL, `status` INTEGER NOT NULL, PRIMARY KEY(`weekStart`, `roomName`, `day`, `slot`))"
                    )
                }
            }

        fun create(context: Context): ClassroomDatabase =
            instance
                ?: synchronized(this) {
                    instance
                        ?: Room.databaseBuilder(
                                context.applicationContext,
                                ClassroomDatabase::class.java,
                                "classroom_service.db",
                            )
                            .addMigrations(MIGRATION_1_2)
                            .build()
                            .also { instance = it }
                }
    }
}

private val Context.classroomPreferences by preferencesDataStore(name = "classroom_preferences")

class ClassroomPreferences(context: Context) {
    private val store = context.applicationContext.classroomPreferences
    private val buildingOrderKey = stringPreferencesKey("building_order")
    val buildingOrder =
        store.data.map { resolveBuildingOrder(it[buildingOrderKey]?.split('\n').orEmpty()) }

    suspend fun saveBuildingOrder(order: List<String>) {
        store.edit { it[buildingOrderKey] = resolveBuildingOrder(order).joinToString("\n") }
    }

    private val unlockedKey = booleanPreferencesKey("live_unlocked")
    private val favoritesKey = stringSetPreferencesKey("favorite_rooms")
    private val buildingKey = stringPreferencesKey("last_building")
    private val favoriteBuildingsKey = stringSetPreferencesKey("favorite_buildings")
    val unlocked = store.data.map { it[unlockedKey] ?: false }
    val favorites =
        store.data.map { prefs ->
            (prefs[favoritesKey] ?: emptySet()).mapNotNull { it.toIntOrNull() }.toSet()
        }
    val favoriteBuildings =
        store.data.map { prefs ->
            (prefs[favoriteBuildingsKey] ?: emptySet()).mapNotNull { it.toIntOrNull() }.toSet()
        }

    suspend fun favoriteBuilding(id: Int) {
        store.edit { prefs ->
            val values = (prefs[favoriteBuildingsKey] ?: emptySet()).toMutableSet()
            if (!values.add(id.toString())) values.remove(id.toString())
            prefs[favoriteBuildingsKey] = values
        }
    }

    val lastBuilding = store.data.map { it[buildingKey]?.toIntOrNull() }

    suspend fun unlock(value: Boolean) {
        store.edit { it[unlockedKey] = value }
    }

    suspend fun favorite(id: Int) {
        store.edit { prefs ->
            val values = (prefs[favoritesKey] ?: emptySet()).toMutableSet()
            if (!values.add(id.toString())) values.remove(id.toString())
            prefs[favoritesKey] = values
        }
    }

    suspend fun visited(id: Int) {
        store.edit { it[buildingKey] = id.toString() }
    }
}
