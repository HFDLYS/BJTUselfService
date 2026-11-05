package team.bjtuss.bjtuselfservice.classroom

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Requests belong to this screen, not Compose callbacks; switching cancels stale work. */
data class SpaceState(
    val buildings: List<Building> = emptyList(),
    val rooms: List<Classroom> = emptyList(),
    val buildingId: Int? = null,
    val loading: Boolean = false,
    val offline: Boolean = false,
    val savedAt: Long? = null,
    val error: String? = null,
    val capabilities: Set<String> = emptySet(),
)

class SpaceViewModel(private val repository: ClassroomRepository = ClassroomRepository.instance) :
    ViewModel() {
    private val mutable = MutableStateFlow(SpaceState())
    val state: StateFlow<SpaceState> = mutable.asStateFlow()
    private var request: Job? = null
    private var requestedBuildingName: String? = null

    fun loadBuildings() {
        if (request?.isActive == true) return
        request =
            viewModelScope.launch {
                mutable.value = mutable.value.copy(loading = true, error = null)
                val cached = repository.cachedBuildings()
                if (cached.isNotEmpty())
                    mutable.value =
                        mutable.value.copy(
                            buildings = cached.map { Building(it.id, it.name, it.roomCount) },
                            offline = true,
                            savedAt = cached.minOf { it.savedAt },
                        )
                try {
                    val rows = repository.buildings()
                    mutable.value =
                        mutable.value.copy(
                            buildings = rows,
                            offline = false,
                            savedAt = System.currentTimeMillis(),
                            capabilities = repository.capabilities,
                        )
                } catch (e: Exception) {
                    mutable.value =
                        mutable.value.copy(
                            error = e.displayMessage(),
                            offline = cached.isNotEmpty(),
                        )
                } finally {
                    mutable.value = mutable.value.copy(loading = false)
                }
            }
    }

    fun selectBuilding(name: String) {
        if (requestedBuildingName == name && mutable.value.buildingId != null) {
            refresh()
            return
        }
        requestedBuildingName = name
        request?.cancel()
        mutable.value =
            mutable.value.copy(buildingId = null, rooms = emptyList(), loading = true, error = null)
        request =
            viewModelScope.launch {
                try {
                    val cached = repository.cachedBuildings().firstOrNull { it.name == name }
                    val id =
                        cached?.id
                            ?: repository.buildings().firstOrNull { it.name == name }?.id
                            ?: throw IllegalArgumentException("Building unavailable")
                    mutable.value = mutable.value.copy(buildingId = id)
                    refreshRooms(id)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    mutable.value = mutable.value.copy(error = e.displayMessage(), loading = false)
                }
            }
    }

    fun selectBuilding(id: Int) {
        if (mutable.value.buildingId == id) {
            refresh()
            return
        }
        request?.cancel()
        mutable.value = mutable.value.copy(buildingId = id, rooms = emptyList(), error = null)
        refresh()
    }

    fun refresh() {
        if (request?.isActive == true) return
        val id =
            mutable.value.buildingId
                ?: return requestedBuildingName?.let { selectBuilding(it) } ?: loadBuildings()
        request = viewModelScope.launch { refreshRooms(id) }
    }

    private suspend fun refreshRooms(id: Int) {

        mutable.value = mutable.value.copy(loading = true, error = null)
        try {
            if (mutable.value.rooms.isEmpty()) {
                val cached = repository.cachedRooms(id)
                if (cached.isNotEmpty())
                    mutable.value =
                        mutable.value.copy(
                            rooms = cached.map { it.room() },
                            offline = true,
                            savedAt = cached.minOf { it.savedAt },
                        )
            }
            val rows = repository.rooms(id)
            mutable.value =
                mutable.value.copy(
                    rooms = rows,
                    offline = false,
                    savedAt = System.currentTimeMillis(),
                    capabilities = repository.capabilities,
                )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            mutable.value =
                mutable.value.copy(
                    error = e.displayMessage(),
                    offline = mutable.value.rooms.isNotEmpty(),
                    capabilities =
                        if (e is FreecException && e.status == 401) emptySet()
                        else mutable.value.capabilities,
                )
        } finally {
            if (mutable.value.buildingId == id) mutable.value = mutable.value.copy(loading = false)
        }
    }

    fun pause() {
        request?.cancel()
        request = null
    }
}
