package team.bjtuss.bjtuselfservice.classroom

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import team.bjtuss.bjtuselfservice.viewmodel.ClassroomViewModel

@Composable
fun SchoolScheduleSyncEffect(model: ClassroomViewModel) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, model) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                model.refreshClassroomMap()
                delay(300_000)
            }
        }
    }
}
