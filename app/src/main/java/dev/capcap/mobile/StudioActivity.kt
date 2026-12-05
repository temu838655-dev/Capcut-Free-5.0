package dev.capcap.mobile

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.capcap.mobile.core.ui.StudioTheme
import dev.capcap.mobile.feature.editor.EditorScreen
import dev.capcap.mobile.feature.projects.ProjectsScreen
import dev.capcap.mobile.feature.settings.SettingsScreen

class StudioActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            StudioTheme {
                Surface(Modifier.fillMaxSize()) { StudioNavigation(rememberNavController()) }
            }
        }
    }
}

@Composable
private fun StudioNavigation(navigation: NavHostController) {
    val settings = { navigation.navigate("settings") { launchSingleTop = true } }
    // A quick second tap must not pop the start screen and leave a blank window.
    val back: () -> Unit = { if (navigation.previousBackStackEntry != null) navigation.popBackStack() }
    NavHost(navigation, startDestination = "projects") {
        composable("projects") {
            ProjectsScreen(
                onOpen = { id -> navigation.navigate("editor/$id") { launchSingleTop = true } },
                onSettings = settings
            )
        }
        composable("editor/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            EditorScreen(onBack = back, onSettings = settings)
        }
        composable("settings") { SettingsScreen(onBack = back) }
    }
}
