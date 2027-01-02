package com.mkx.hrttracker.ui.navigation

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mkx.hrttracker.model.medication.MedicineStockState
import com.mkx.hrttracker.model.medication.testMedicine
import com.mkx.hrttracker.reminder.PostLogStockWarning
import com.mkx.hrttracker.ui.catalog.MedicineDetailViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** View on a low-stock snackbar, tapped on whatever page is open by then. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenPostLogStockWarningTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** Reads its medication once, as MedicineDetailViewModel does. */
    class DetailViewModel(handle: SavedStateHandle) : ViewModel() {
        val medicineId: String = checkNotNull(handle[MedicineDetailViewModel.MEDICINE_ID_ARG])
    }

    private lateinit var navController: NavHostController

    private fun showNavHost() = composeRule.setContent {
        navController = rememberNavController()
        NavHost(navController, startDestination = Screen.Main.route) {
            composable(Screen.Main.route) {}
            composable(Screen.MedicineDetail.route) { Text(viewModel<DetailViewModel>().medicineId) }
            composable(Screen.Medicines.route) { Text(it.arguments?.getString("slotResultKey") ?: "Manager") }
        }
    }

    @Test
    fun overAnotherMedication_opensItsOwn_andBackReturns() {
        val low = testMedicine()
        val open = testMedicine()
        val warning = PostLogStockWarning.Single(low, MedicineStockState.USER_LOW)
        showNavHost()
        composeRule.runOnIdle { navController.navigate(Screen.MedicineDetail.createRoute(open.uuid.toString())) }
        composeRule.onNodeWithText(open.uuid.toString()).assertExists()

        composeRule.runOnIdle { navController.openPostLogStockWarning(warning, Screen.Plan.route) }
        composeRule.onNodeWithText(low.uuid.toString()).assertExists()

        // Already there: nothing opens on top.
        val entry = composeRule.runOnIdle { navController.currentBackStackEntry }
        composeRule.runOnIdle { navController.openPostLogStockWarning(warning, Screen.Plan.route) }
        composeRule.runOnIdle { assertSame(entry, navController.currentBackStackEntry) }

        composeRule.runOnIdle { navController.popBackStack() }
        composeRule.onNodeWithText(open.uuid.toString()).assertExists()
    }

    @Test
    fun overThePicker_opensTheManager_andBackReturnsToThePick() {
        showNavHost()
        composeRule.runOnIdle { navController.navigate(Screen.Medicines.createRoute(slotResultKey = "slot")) }
        composeRule.onNodeWithText("slot").assertExists()

        composeRule.runOnIdle { navController.openPostLogStockWarning(PostLogStockWarning.Many(2), Screen.Plan.route) }
        composeRule.onNodeWithText("Manager").assertExists()
        composeRule.runOnIdle { navController.popBackStack() }
        composeRule.onNodeWithText("slot").assertExists()
        composeRule.runOnIdle { assertEquals(Screen.Medicines.route, navController.currentDestination?.route) }
    }
}
