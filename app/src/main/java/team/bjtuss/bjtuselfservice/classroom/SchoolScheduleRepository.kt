package team.bjtuss.bjtuselfservice.classroom

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import team.bjtuss.bjtuselfservice.MainApplication
import team.bjtuss.bjtuselfservice.repository.NetworkRepository

/** Cache lifetime is the calendar week; network refresh cadence is independent of that lifetime. */
class SchoolScheduleRepository(
    private val dao: SchoolWeekDao,
    private val fetch: suspend () -> SchoolWeek,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()
    private var lastAttemptAt: Long? = null
    private var lastAttemptWeek: String? = null
    private var lastSuccessAt: Long? = null
    private var lastSucceeded = false

    suspend fun cached(): SchoolWeek? =
        dao.read(schoolWeekStart(now()))?.takeIf { it.isCurrent(now()) }

    suspend fun refresh(force: Boolean = false): SchoolWeek? {
        val requestedAt = now()
        val coalesced = lock.isLocked
        return lock.withLock {
            val current = cached()
            val currentTime = now()
            val sameWeek = lastAttemptWeek == schoolWeekStart(currentTime)
            if (
                coalesced &&
                    current != null &&
                    sameWeek &&
                    lastSuccessAt?.let { it >= requestedAt } == true
            )
                return@withLock current
            val retryAfter = if (lastSucceeded) 300_000L else 60_000L
            if (
                !force &&
                    sameWeek &&
                    lastAttemptAt?.let { currentTime - it in 0 until retryAfter } == true
            )
                return@withLock current
            lastAttemptAt = currentTime
            lastAttemptWeek = schoolWeekStart(currentTime)
            lastSucceeded = false
            val week = fetch()
            require(week.isCurrent(now())) { "School week changed during refresh" }
            dao.replace(
                week
            ) // Replaces all seven days atomically; failures keep the previous snapshot.
            lastAttemptWeek = week.weekStart
            lastAttemptAt = now()
            lastSuccessAt = now()
            lastSucceeded = true
            week
        }
    }

    companion object {
        val instance: SchoolScheduleRepository by lazy {
            SchoolScheduleRepository(
                ClassroomDatabase.create(MainApplication.appContext).schoolWeeks(),
                { NetworkRepository.fetchClassroomWeek() },
            )
        }
    }
}
