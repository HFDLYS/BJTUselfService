package team.bjtuss.bjtuselfservice.classroom

import androidx.room.*

@Entity(tableName = "school_weeks")
data class CachedSchoolWeek(
    @PrimaryKey val weekStart: String,
    val academicWeek: Int,
    val fetchedAt: Long,
)

@Entity(tableName = "school_slots", primaryKeys = ["weekStart", "roomName", "day", "slot"])
data class CachedSchoolSlot(
    val weekStart: String,
    val roomName: String,
    val day: Int,
    val slot: Int,
    val status: Int,
)

@Dao
abstract class SchoolWeekDao {
    @Query("SELECT * FROM school_weeks WHERE weekStart=:start")
    abstract suspend fun metadata(start: String): CachedSchoolWeek?

    @Query("SELECT * FROM school_slots WHERE weekStart=:start ORDER BY roomName,day,slot")
    abstract suspend fun slots(start: String): List<CachedSchoolSlot>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putMetadata(row: CachedSchoolWeek)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun putSlots(rows: List<CachedSchoolSlot>)

    @Query("DELETE FROM school_slots WHERE weekStart=:start")
    abstract suspend fun clearSlots(start: String)

    @Query("DELETE FROM school_slots WHERE weekStart<>:start")
    abstract suspend fun pruneSlots(start: String)

    @Query("DELETE FROM school_weeks WHERE weekStart<>:start")
    abstract suspend fun pruneWeeks(start: String)

    @Transaction
    open suspend fun read(start: String): SchoolWeek? {
        val meta = metadata(start) ?: return null
        val cells = slots(start)
        if (cells.isEmpty()) return null
        val rooms =
            cells
                .groupBy { it.roomName }
                .mapValues { (_, rows) ->
                    MutableList(49) { -1 }
                        .also { values ->
                            rows
                                .filter { it.day in 0..6 && it.slot in 0..6 }
                                .forEach {
                                    values[it.day * 7 + it.slot] =
                                        it.status.takeIf { code -> code in -1..5 } ?: -1
                                }
                        }
                        .toList()
                }
        return SchoolWeek(meta.weekStart, meta.academicWeek, meta.fetchedAt, rooms)
    }

    @Transaction
    open suspend fun replace(week: SchoolWeek) {
        clearSlots(week.weekStart)
        putMetadata(CachedSchoolWeek(week.weekStart, week.academicWeek, week.fetchedAt))
        putSlots(
            week.rooms.flatMap { (name, values) ->
                values.mapIndexed { index, status ->
                    CachedSchoolSlot(week.weekStart, name, index / 7, index % 7, status)
                }
            }
        )
        pruneSlots(week.weekStart)
        pruneWeeks(week.weekStart)
    }
}
