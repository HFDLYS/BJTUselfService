package team.bjtuss.bjtuselfservice.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import team.bjtuss.bjtuselfservice.classroom.SchoolScheduleRepository
import team.bjtuss.bjtuselfservice.classroom.SchoolWeek

class ClassroomViewModel(
    private val repository: SchoolScheduleRepository = SchoolScheduleRepository.instance,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val _classroomMap = MutableStateFlow<MutableMap<String, List<Int>>>(mutableMapOf())
    val classroomMap: StateFlow<MutableMap<String, List<Int>>> = _classroomMap.asStateFlow()
    private val _schoolUpdatedAt = MutableStateFlow<Long?>(null)
    val schoolUpdatedAt = _schoolUpdatedAt.asStateFlow()
    private val _schoolFailed = MutableStateFlow(true)
    val schoolFailed = _schoolFailed.asStateFlow()
    private val _schoolSyncing = MutableStateFlow(false)
    val schoolSyncing = _schoolSyncing.asStateFlow()
    private var snapshot: SchoolWeek? = null
    private var syncJob: Job? = null

    init {
        viewModelScope.launch {
            loadCache()
            while (true) {
                delay(30_000)
                publish() // Changes day locally, without needing another upstream response.
            }
        }
    }

    private fun publish() {
        val current = snapshot?.takeIf { it.isCurrent(now()) }
        _classroomMap.value = current?.forToday(now()) ?: mutableMapOf()
        _schoolUpdatedAt.value = current?.fetchedAt
        _schoolFailed.value = current == null
    }

    private suspend fun loadCache() {
        try {
            repository.cached()?.let { cached ->
                if (
                    snapshot?.isCurrent(now()) != true ||
                        cached.fetchedAt >= (snapshot?.fetchedAt ?: 0L)
                )
                    snapshot = cached
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            /* A cache read failure must not prevent a network refresh. */
        }
        publish()
    }

    fun refreshClassroomMap(force: Boolean = false) {
        viewModelScope.launch {
            loadCache() // Publish before starting or waiting for login/network work.
            if (syncJob?.isActive == true) return@launch
            syncJob =
                viewModelScope.launch {
                    _schoolSyncing.value = true
                    try {
                        repository.refresh(force)?.let { snapshot = it }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        /* Keep a valid current-week snapshot on upstream failure. */
                    } finally {
                        _schoolSyncing.value = false
                        publish()
                    }
                }
        }
    }
}
