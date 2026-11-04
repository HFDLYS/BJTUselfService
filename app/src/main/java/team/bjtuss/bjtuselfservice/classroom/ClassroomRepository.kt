package team.bjtuss.bjtuselfservice.classroom

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import team.bjtuss.bjtuselfservice.BuildConfig
import team.bjtuss.bjtuselfservice.MainApplication

class ClassroomRepository(val api: FreecClient, private val dao: ClassroomDao) {
    private val refreshLock = Mutex()
    var capabilities: Set<String> = emptySet()
        private set

    var capabilitiesCheckedAt: Long = 0
        private set

    suspend fun cachedBuildings() = dao.buildings()

    suspend fun cachedRooms(id: Int) = dao.rooms(id)

    suspend fun refreshCapabilities(force: Boolean = false) {
        if (force || System.currentTimeMillis() - capabilitiesCheckedAt > 300_000) {
            val result = api.capabilities()
            capabilities = result.capabilities.toSet()
            capabilitiesCheckedAt = System.currentTimeMillis()
        }
    }

    suspend fun buildings(): List<Building> =
        refreshLock.withLock {
            refreshCapabilities()
            api.buildings().also { rows ->
                dao.replaceBuildings(
                    rows.map {
                        CachedBuilding(it.id, it.name, it.roomCount, System.currentTimeMillis())
                    }
                )
            }
        }

    suspend fun rooms(id: Int): List<Classroom> =
        refreshLock.withLock {
            refreshCapabilities()
            api.rooms(id).also { rows ->
                dao.replaceRooms(id, rows.map { CachedRoom.from(it, System.currentTimeMillis()) })
            }
        }

    companion object {
        val instance: ClassroomRepository by lazy {
            ClassroomRepository(
                FreecClient(BuildConfig.FREEC_API_BASE_URL, BuildConfig.FREEC_APP_TOKEN),
                ClassroomDatabase.create(MainApplication.appContext).dao(),
            )
        }
    }
}

fun Throwable.displayMessage(): String =
    when (this) {
        is CancellationException -> throw this
        is FreecException -> message.orEmpty() + (requestId?.let { "\n请求编号：$it" } ?: "")
        else -> "无法获取教室数据，请检查网络后重试"
    }
