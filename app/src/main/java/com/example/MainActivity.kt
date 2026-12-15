package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.AudioControlScreen
import com.example.ui.screens.ConnectionPairingScreen
import com.example.ui.screens.CustomizeScreen
import com.example.ui.screens.DeckHomeScreen
import com.example.ui.screens.ProfilesScreen
import com.example.ui.theme.DeckCanvasBackground
import com.example.ui.theme.PocketDeckTheme
import com.example.viewmodel.PocketDeckViewModel

private enum class PocketDeckRoute(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DECK("deck_home", R.string.nav_deck, Icons.Rounded.GridView, Icons.Outlined.GridView),
    AUDIO("audio_control", R.string.nav_audio, Icons.Rounded.Tune, Icons.Outlined.Tune),
    PROFILES("profiles", R.string.nav_profiles, Icons.Rounded.ViewCarousel, Icons.Outlined.ViewCarousel),
    CUSTOMIZE("customize", R.string.nav_customize, Icons.Rounded.Palette, Icons.Outlined.Palette),
    CONNECTION("connection", R.string.nav_connection, Icons.Rounded.Link, Icons.Outlined.Link)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: PocketDeckViewModel = viewModel()
            PocketDeckApp(viewModel = viewModel)
        }
    }
}

@Composable
fun PocketDeckApp(viewModel: PocketDeckViewModel) {
    val themeUpdates = remember(viewModel) {
        viewModel.uiState.map { it.themeSettings }.distinctUntilChanged()
    }
    val themeSettings by themeUpdates.collectAsStateWithLifecycle(viewModel.uiState.value.themeSettings)
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: PocketDeckRoute.DECK.route

    val navigateTo: (PocketDeckRoute) -> Unit = { dest ->
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    PocketDeckTheme(settings = themeSettings) {
        DeckCanvasBackground(settings = themeSettings) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavigationRail = maxWidth >= 600.dp

                Scaffold(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (!useNavigationRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                PocketDeckRoute.entries.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTo(dest) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(dest.labelRes)) },
                                        modifier = Modifier.testTag("nav_${dest.route}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useNavigationRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                            ) {
                                PocketDeckRoute.entries.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateTo(dest) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(dest.labelRes)) },
                                        modifier = Modifier.testTag("nav_${dest.route}")
                                    )
                                }
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = PocketDeckRoute.DECK.route,
                            modifier = Modifier.weight(1f),
                            enterTransition = { EnterTransition.None },
                            exitTransition = { ExitTransition.None },
                            popEnterTransition = { EnterTransition.None },
                            popExitTransition = { ExitTransition.None }
                        ) {
                            composable(PocketDeckRoute.DECK.route) {
                                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                                DeckHomeScreen(
                                    uiState = uiState,
                                    onNavigateToPairing = { navigateTo(PocketDeckRoute.CONNECTION) },
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onNextTrack = viewModel::nextTrack,
                                    onPreviousTrack = viewModel::previousTrack,
                                    onSelectMediaSession = viewModel::selectMediaSession,
                                    onMasterVolumeChange = viewModel::setMasterVolume,
                                    onSonarChannelChange = viewModel::setSonarChannel,
                                    onMasterVolumeStep = viewModel::stepMasterVolume,
                                    onToggleMute = viewModel::toggleMasterMute,
                                    onSwitchOutput = viewModel::switchAudioOutput,
                                    onExecuteButton = viewModel::executeDeckButton,
                                    onSaveButton = viewModel::saveDeckButton,
                                    onDeleteButton = viewModel::deleteDeckButton,
                                    onMoveButton = viewModel::moveDeckButton,
                                    onToggleEditMode = viewModel::toggleEditMode,
                                    onDismissBanner = viewModel::dismissBanner,
                                    onRunWindowsPad = viewModel::executeWindowsDeckPad,
                                    loadWindowsPadIcon = viewModel::loadWindowsDeckIcon
                                )
                            }

                            composable(PocketDeckRoute.AUDIO.route) {
                                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                                val remoteMediaActive by viewModel.remoteMediaActive.collectAsStateWithLifecycle()
                                AudioControlScreen(
                                    uiState = uiState,
                                    onSwitchOutput = viewModel::switchAudioOutput,
                                    onSetFavoriteA = viewModel::setFavoriteOutputA,
                                    onSetFavoriteB = viewModel::setFavoriteOutputB,
                                    onSetFavoriteC = viewModel::setFavoriteOutputC,
                                    onResetFavorite = viewModel::resetFavoriteOutput,
                                    onAppVolumeChange = viewModel::setAppVolume,
                                    remoteMediaActive = remoteMediaActive,
                                    onSonarRoute = viewModel::setSonarRoute,
                                    onRemoteMediaChange = viewModel::setRemoteMediaEnabled
                                )
                            }

                            composable(PocketDeckRoute.PROFILES.route) {
                                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                                ProfilesScreen(
                                    uiState = uiState,
                                    onApplyProfile = viewModel::applyProfile,
                                    onSaveProfile = viewModel::saveProfile,
                                    onDeleteProfile = viewModel::deleteProfile
                                )
                            }

                            composable(PocketDeckRoute.CUSTOMIZE.route) {
                                CustomizeScreen(
                                    settings = themeSettings,
                                    onSelectPreset = viewModel::setThemePreset,
                                    onSelectCustomAccent = viewModel::setCustomAccent,
                                    onSelectBackgroundStyle = viewModel::setBackgroundStyle,
                                    onSelectTextTone = viewModel::setTextTone,
                                    onSelectHeadingColor = viewModel::setHeadingColor,
                                    onSelectDeckColumns = viewModel::setDeckColumns
                                )
                            }

                            composable(PocketDeckRoute.CONNECTION.route) {
                                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                                ConnectionPairingScreen(
                                    uiState = uiState,
                                    onPairFromQr = viewModel::pairFromQrContent,
                                    onReconnectPc = viewModel::reconnectToPairedPc,
                                    onForgetPc = viewModel::forgetPairedPc,
                                    onEnablePreviewMode = viewModel::enableSimulatedPreviewMode,
                                    onSimulateWindowsUpdate = viewModel::triggerSimulatedWindowsExternalUpdate,
                                    onToggleSimulateOutputFailure = { viewModel.toggleSimulatedOutputFailure() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
