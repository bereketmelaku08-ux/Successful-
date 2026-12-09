package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.player.VideoPlayerScreen
import com.example.ui.theme.VideoVaultTheme
import com.example.ui.vault.VaultScreen
import com.example.ui.vault.VaultViewModel

object VaultRoutes {
    const val ROUTE_VAULT = "vault"
    const val ROUTE_PLAYER = "player/{videoId}"

    fun playerRoute(videoId: Long): String = "player/$videoId"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VideoVaultTheme {
                VideoVaultApp()
            }
        }
    }
}

@Composable
fun VideoVaultApp(vaultViewModel: VaultViewModel = viewModel()) {
    val navController = rememberNavController()
    val uiState by vaultViewModel.uiState.collectAsStateWithLifecycle()

    NavHost(
        navController = navController,
        startDestination = VaultRoutes.ROUTE_VAULT
    ) {
        composable(route = VaultRoutes.ROUTE_VAULT) {
            VaultScreen(
                viewModel = vaultViewModel,
                onOpenVideo = { videoId ->
                    navController.navigate(VaultRoutes.playerRoute(videoId))
                }
            )
        }

        composable(
            route = VaultRoutes.ROUTE_PLAYER,
            arguments = listOf(navArgument("videoId") { type = NavType.LongType })
        ) { backStackEntry ->
            val videoId = backStackEntry.arguments?.getLong("videoId") ?: -1L
            VideoPlayerScreen(
                videos = uiState.allVideos,
                initialVideoId = videoId,
                onToggleFavorite = vaultViewModel::toggleFavorite,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
