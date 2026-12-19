package com.allformat.player

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.allformat.player.di.AppContainer
import com.allformat.player.ui.home.FolderVideosScreen
import com.allformat.player.ui.home.FoldersScreen
import com.allformat.player.ui.home.HomeViewModel
import com.allformat.player.ui.home.VideosScreen
import com.allformat.player.ui.player.PlayerActivity
import com.allformat.player.ui.settings.SettingsScreen
import com.allformat.player.ui.settings.SettingsViewModel
import com.allformat.player.ui.theme.XPlayerTheme
import com.allformat.player.ui.vault.VaultScreen
import com.allformat.player.ui.vault.VaultViewModel
import com.allformat.player.util.Permissions
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var container: AppContainer

    private val deleteLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            container.deleteRequestManager.onActivityResult(result)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        container = (application as XPlayerApp).container
        container.deleteRequestManager.register(deleteLauncher)

        val homeViewModel: HomeViewModel =
            ViewModelProvider(this, HomeViewModel.Factory)[HomeViewModel::class.java]
        val vaultViewModel: VaultViewModel =
            ViewModelProvider(this, VaultViewModel.Factory)[VaultViewModel::class.java]
        val settingsViewModel: SettingsViewModel =
            ViewModelProvider(this, SettingsViewModel.Factory)[SettingsViewModel::class.java]

        // Refresh lists when the user comes back from another screen.
        lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                if (Permissions.hasVideoAccess(this@MainActivity)) {
                    homeViewModel.refresh()
                    vaultViewModel.refresh()
                }
            }
        })

        setContent {
            val prefs by settingsViewModel.prefs.collectAsStateWithLifecycle()
            val darkTheme = when (prefs.themeMode) {
                com.allformat.player.domain.repository.ThemeMode.SYSTEM ->
                    androidx.compose.foundation.isSystemInDarkTheme()

                com.allformat.player.domain.repository.ThemeMode.LIGHT -> false
                com.allformat.player.domain.repository.ThemeMode.DARK -> true
            }

            XPlayerTheme(darkTheme = darkTheme) {
                val context = LocalContext.current
                var hasPermission by remember {
                    mutableStateOf(Permissions.hasVideoAccess(this))
                }
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    hasPermission = Permissions.hasVideoAccess(this)
                }

                LaunchedEffect(Unit) {
                    if (!hasPermission) {
                        permissionLauncher.launch(Permissions.requiredVideoPermissions())
                    }
                }

                if (!hasPermission) {
                    PermissionScreen(onRequest = {
                        permissionLauncher.launch(Permissions.requiredVideoPermissions())
                    })
                } else {
                    AppNav(
                        homeViewModel = homeViewModel,
                        vaultViewModel = vaultViewModel,
                        settingsViewModel = settingsViewModel,
                        onOpenPlayer = { videos, index ->
                            PlayerActivity.start(context, ArrayList(videos), index)
                        }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            container.deleteRequestManager.unregister()
        }
    }
}

private data class NavItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val navItems = listOf(
    NavItem("videos", "Videos", Icons.Default.VideoLibrary),
    NavItem("folders", "Folders", Icons.Default.Folder),
    NavItem("private", "Private", Icons.Default.Lock),
    NavItem("settings", "Settings", Icons.Default.Settings)
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AppNav(
    homeViewModel: HomeViewModel,
    vaultViewModel: VaultViewModel,
    settingsViewModel: SettingsViewModel,
    onOpenPlayer: (List<com.allformat.player.domain.model.VideoItem>, Int) -> Unit
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val app = LocalContext.current.applicationContext as XPlayerApp
    val scope = rememberCoroutineScope()

    Scaffold(
        bottomBar = {
            if (route in navItems.map { it.route }) {
                NavigationBar {
                    navItems.forEach { item ->
                        NavigationBarItem(
                            selected = route == item.route,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "videos",
            modifier = Modifier.padding(padding)
        ) {
            composable("videos") {
                VideosScreen(
                    viewModel = homeViewModel,
                    onOpenVideo = onOpenPlayer
                )
            }
            composable("folders") {
                FoldersScreen(
                    viewModel = homeViewModel,
                    onOpenFolder = { key ->
                        navController.navigate("folder/${Uri.encode(key)}")
                    }
                )
            }
            composable("folder/{key}") { entry ->
                val key = Uri.decode(entry.arguments?.getString("key") ?: "")
                FolderVideosScreen(
                    viewModel = homeViewModel,
                    folderKey = key,
                    onBack = { navController.popBackStack() },
                    onOpenVideo = onOpenPlayer
                )
            }
            composable("private") {
                VaultScreen(
                    viewModel = vaultViewModel,
                    onOpenVideo = onOpenPlayer
                )
            }
            composable("settings") {
                SettingsScreen(viewModel = settingsViewModel)
            }
        }

        // "Now playing" shortcut while background playback is alive.
        val lastPlaylist = app.container.lastPlaylist
        val isPlaying by app.container.isPlaying.collectAsStateWithLifecycle()
        if (lastPlaylist != null && isPlaying && route == "videos") {
            Box(Modifier.fillMaxSize()) {
                androidx.compose.material3.Surface(
                    onClick = { onOpenPlayer(lastPlaylist, app.container.lastIndex) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 84.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.padding(start = 4.dp))
                        Text(
                            "Now playing",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Default.VideoLibrary,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "Allow access to your videos",
            style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "This app needs permission to scan and play the video files stored on your device.",
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRequest) { Text("Grant permission") }
    }
}
