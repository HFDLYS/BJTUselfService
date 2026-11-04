package team.bjtuss.bjtuselfservice.screen

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import team.bjtuss.bjtuselfservice.classroom.SpaceBuildingScreen
import team.bjtuss.bjtuselfservice.classroom.SpaceRoomsScreen
import team.bjtuss.bjtuselfservice.classroom.currentSchoolSlot
import team.bjtuss.bjtuselfservice.viewmodel.MainViewModel

@Composable
fun BuildingScreen(navController: NavController) = SpaceBuildingScreen {
    navController.navigate("ClassroomDetection/$it")
}

@Composable
fun ClassroomScreen(buildingName: String, mainViewModel: MainViewModel) =
    SpaceRoomsScreen(
        buildingId = buildingName.toIntOrNull() ?: -1,
        schoolViewModel = mainViewModel.classroomViewModel,
    )

fun getCurrentClassIndex(): Int = currentSchoolSlot()
