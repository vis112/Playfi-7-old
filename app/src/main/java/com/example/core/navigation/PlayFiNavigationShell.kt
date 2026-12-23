package com.example.core.navigation

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Rational
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.core.data.DeviceMediaRepository
import com.example.core.model.AudioMediaItem
import com.example.core.permission.MediaPermissions
import com.example.core.playback.PlayFiPlaybackService
import com.example.core.ui.components.DeviceMediaThumbnail
import com.example.core.ui.components.PlayFiFloatingBackground
import com.example.core.ui.components.PlayFiTransportPlayButton
import com.example.feature.audiofx.AudioFxActions
import com.example.feature.audiofx.AudioFxScreen
import com.example.feature.home.PlayFiDrawerContent
import com.example.feature.home.PlayFiHomeScreen
import com.example.feature.home.PlayFiLibraryViewModel
import com.example.feature.home.PlayFiStartupScreen
import com.example.feature.library.AudioLibraryScreen
import com.example.feature.library.VideoLibraryScreen
import com.example.feature.player.AudioPlayerScreen
import com.example.feature.settings.AboutPlayFiScreen
import com.example.feature.settings.PlayFiSettingsScreen
import com.example.feature.settings.PrivacyPolicyScreen
import com.example.feature.videoplayer.PlayFiVideoPlaybackDialog
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiElevatedSurface
import com.example.ui.theme.PlayFiMonoTextStyle
import com.example.ui.theme.PlayFiMutedText
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiSecondaryBlack
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiWhite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PlayFiNavigationShell(
    modifier: Modifier = Modifier,
    libraryViewModel: PlayFiLibraryViewModel = viewModel(),
    isInPictureInPictureMode: Boolean = false,
    supportsPip: Boolean = false,
    pipPlayPauseSignal: Int = 0,
    pipDismissSignal: Int = 0,
    openAudioPlayerSignal: Int = 0,
    onRequestPip: () -> Unit = {},
    onActiveVideoPlaybackChanged: (hasActiveVideo: Boolean, isPlaying: Boolean, isFullVideoSurface: Boolean) -> Unit = { _, _, _ -> },
    onImmersiveVideoModeChanged: (Boolean) -> Unit = {},
    onVideoPipMetadataChanged: (aspectRatio: Rational, sourceRectHint: Rect?) -> Unit = { _, _ -> },
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: PlayFiBottomTab.HOME.route

    val uiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val hasActiveVideo = uiState.activeVideoPlayback != null
    val isFullVideoSurface = hasActiveVideo && !uiState.isVideoMinimized && !isInPictureInPictureMode
    val isDarkVideoBackdrop = isFullVideoSurface || isInPictureInPictureMode
    val preCapturedSafeBars = rememberShellCachedSystemBarInsets()

    SideEffect {
        onActiveVideoPlaybackChanged(
            hasActiveVideo,
            hasActiveVideo && uiState.isVideoPlaying,
            isFullVideoSurface,
        )
    }

    LaunchedEffect(isFullVideoSurface) {
        if (!isFullVideoSurface) {
            onImmersiveVideoModeChanged(false)
        }
    }

    LaunchedEffect(isInPictureInPictureMode) {
        if (isInPictureInPictureMode) {
            libraryViewModel.dismissStartupBranding()
        }
    }

    val audioFxActions = remember(libraryViewModel) {
        AudioFxActions(
            onEqualizerToggle = libraryViewModel::setEqualizerEnabled,
            onSelectPreset = libraryViewModel::selectAudioFxPreset,
            onBandLevelChange = libraryViewModel::setEqualizerBandLevel,
            onSubFrequencyToggle = libraryViewModel::setSubFrequencyEnabled,
            onSubVolumeToggle = libraryViewModel::setSubVolumeEnabled,
            onSubFrequencyChange = libraryViewModel::setSubFrequencyHz,
            onInputGainChange = libraryViewModel::setInputGainDb,
            onBassBoostToggle = libraryViewModel::setBassBoostEnabled,
            onBassBoostStrengthChange = libraryViewModel::setBassBoostStrength,
            onTrebleBoostToggle = libraryViewModel::setTrebleBoostEnabled,
            onTrebleBoostStrengthChange = libraryViewModel::setTrebleBoostStrength,
            onStereoControlToggle = libraryViewModel::setStereoControlEnabled,
            onStereoBalanceChange = libraryViewModel::setStereoBalance,
            onStereoVolumeScaleChange = libraryViewModel::setStereoVolumeScale,
            onStereoMonoModeToggle = libraryViewModel::setStereoMonoMode,
            onReverbToggle = libraryViewModel::setReverbEnabled,
            onSelectReverbPreset = libraryViewModel::selectReverbPreset,
            onReverbSendLevelChange = libraryViewModel::setReverbSendLevel,
            onReverbDistanceChange = libraryViewModel::setReverbDistance,
            onReverbSpreadChange = libraryViewModel::setReverbSpread,
            onReverbSpreadToggle = libraryViewModel::setReverbSpreadEnabled,
            onResetAll = libraryViewModel::resetAudioFx,
            onContinuousEditChange = libraryViewModel::setContinuousFxEditActive,
            onApplyCustomPreset = libraryViewModel::applyCustomAudioFxPreset,
            onSaveCurrentPreset = libraryViewModel::saveCurrentAsCustomPreset,
            onCreateNewPreset = libraryViewModel::createNewCustomPreset,
            onUpdateCustomPreset = libraryViewModel::updateCustomAudioFxPreset,
            onOverwritePresetWithSettings = libraryViewModel::overwriteCustomAudioFxPreset,
            onRenameCustomPreset = libraryViewModel::renameCustomAudioFxPreset,
            onDuplicateCustomPreset = libraryViewModel::duplicateCustomAudioFxPreset,
            onDeleteCustomPreset = libraryViewModel::deleteCustomAudioFxPreset,
        )
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        libraryViewModel.checkPermissions(refreshOnReturn = true)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { }
    var notificationPrompted by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!MediaPermissions.hasPermissions(context)) {
            permissionLauncher.launch(MediaPermissions.getRequiredPermissions())
        } else {
            libraryViewModel.checkPermissions(refreshOnReturn = false)
        }
    }

    LaunchedEffect(
        uiState.isStartupBrandingVisible,
        uiState.hasAudioPlaybackStarted,
        uiState.activeVideoPlayback,
    ) {
        if (!notificationPrompted &&
            !uiState.isStartupBrandingVisible &&
            (uiState.hasAudioPlaybackStarted || uiState.activeVideoPlayback != null)
        ) {
            val notifPerm = MediaPermissions.getNotificationPermissionOrNull()
            if (notifPerm != null && !MediaPermissions.hasNotificationPermission(context)) {
                notificationPrompted = true
                notificationPermissionLauncher.launch(notifPerm)
            }
        }
    }

    var lastHandledOpenAudioPlayerSignal by remember { mutableIntStateOf(0) }
    LaunchedEffect(openAudioPlayerSignal) {
        if (openAudioPlayerSignal > lastHandledOpenAudioPlayerSignal) {
            lastHandledOpenAudioPlayerSignal = openAudioPlayerSignal
            libraryViewModel.dismissStartupBranding()
            navController.navigateToBottomTab(PlayFiBottomTab.AUDIO_PLAYER)
        }
    }

    val overlayPermissionPrompt = stringResource(R.string.device_float_permission_prompt)
    val openOverlayPermissionSettings: () -> Unit = {
        Toast.makeText(context, overlayPermissionPrompt, Toast.LENGTH_LONG).show()
        val overlayIntent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { context.startActivity(overlayIntent) }
    }

    DisposableEffect(lifecycleOwner, libraryViewModel) {
        var hasPaused = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> hasPaused = true
                Lifecycle.Event.ON_RESUME -> if (hasPaused) {
                    libraryViewModel.checkPermissions(refreshOnReturn = true)
                    libraryViewModel.refreshOverlayPermission()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val navigateToSecondaryRoute: (String) -> Unit = { route ->
        if (navController.currentDestination?.route != route) {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    val popSecondaryRoute: () -> Unit = {
        if (navController.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
            navController.popBackStack()
        }
    }

    val isBottomTabRoute = PlayFiBottomTab.entries.any { it.route == currentRoute }

    BackHandler(enabled = drawerState.isOpen && !isInPictureInPictureMode) {
        scope.launch { drawerState.close() }
    }

    var lastBackPressElapsedMs by remember { mutableLongStateOf(0L) }
    var exitConfirmToast by remember { mutableStateOf<Toast?>(null) }
    val exitConfirmMessage = stringResource(R.string.press_back_again_to_exit)

    LaunchedEffect(currentRoute, drawerState.isOpen, isFullVideoSurface) {
        if (currentRoute != PlayFiBottomTab.HOME.route || drawerState.isOpen || isFullVideoSurface) {
            lastBackPressElapsedMs = 0L
        }
    }

    val isHomeDoubleBackActive =
        currentRoute == PlayFiBottomTab.HOME.route &&
            !drawerState.isOpen &&
            !isInPictureInPictureMode &&
            !isFullVideoSurface &&
            !uiState.isStartupBrandingVisible

    BackHandler(enabled = isHomeDoubleBackActive) {
        val nowElapsed = SystemClock.elapsedRealtime()
        if (lastBackPressElapsedMs > 0L && nowElapsed - lastBackPressElapsedMs <= 2_000L) {
            exitConfirmToast?.cancel()
            exitConfirmToast = null
            lastBackPressElapsedMs = 0L
            (context as? Activity)?.finish()
        } else {
            lastBackPressElapsedMs = nowElapsed
            exitConfirmToast?.cancel()
            exitConfirmToast = Toast.makeText(context, exitConfirmMessage, Toast.LENGTH_SHORT).also {
                it.show()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (isDarkVideoBackdrop) Color.Black else MaterialTheme.colorScheme.background),
    ) {
        if (!isDarkVideoBackdrop) {
            PlayFiFloatingBackground()
        }

        if (!isInPictureInPictureMode) {
            Crossfade(
                targetState = uiState.isStartupBrandingVisible,
                animationSpec = tween(durationMillis = 300),
                label = "playfi_startup_crossfade",
            ) { showStartup ->
                if (showStartup) {
                    PlayFiStartupScreen()
                } else {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        gesturesEnabled = currentRoute == PlayFiBottomTab.HOME.route,
                        drawerContent = {
                            PlayFiDrawerContent(
                                currentRoute = currentRoute,
                                onNavigateHome = {
                                    scope.launch { drawerState.close() }
                                    navController.navigateToBottomTab(PlayFiBottomTab.HOME)
                                },
                                onNavigateAudioPlayer = {
                                    scope.launch { drawerState.close() }
                                    navController.navigateToBottomTab(PlayFiBottomTab.AUDIO_PLAYER)
                                },
                                onNavigateAudioLibrary = {
                                    scope.launch { drawerState.close() }
                                    navController.navigateToBottomTab(PlayFiBottomTab.AUDIO)
                                },
                                onNavigateVideoLibrary = {
                                    scope.launch { drawerState.close() }
                                    navController.navigateToBottomTab(PlayFiBottomTab.VIDEO)
                                },
                                onNavigateAudioFx = {
                                    scope.launch { drawerState.close() }
                                    navigateToSecondaryRoute(ROUTE_AUDIO_FX)
                                },
                                onNavigateSettings = {
                                    scope.launch { drawerState.close() }
                                    navigateToSecondaryRoute(ROUTE_SETTINGS)
                                },
                                onNavigateAbout = {
                                    scope.launch { drawerState.close() }
                                    navigateToSecondaryRoute(ROUTE_ABOUT)
                                },
                                onNavigatePrivacyPolicy = {
                                    scope.launch { drawerState.close() }
                                    navigateToSecondaryRoute(ROUTE_PRIVACY_POLICY)
                                },
                            )
                        },
                    ) {
                        val showFloatingAudioPlayer =
                            uiState.hasAudioPlaybackStarted &&
                                uiState.activeAudio != null &&
                                currentRoute != PlayFiBottomTab.AUDIO_PLAYER.route &&
                                uiState.activeVideoPlayback == null &&
                                !uiState.isStartupBrandingVisible

                        LaunchedEffect(uiState.isAudioPlaying, showFloatingAudioPlayer) {
                            while (uiState.isAudioPlaying && showFloatingAudioPlayer) {
                                libraryViewModel.syncAudioPosition()
                                delay(400L)
                            }
                        }

                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor = Color.Transparent,
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            bottomBar = {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    AnimatedVisibility(
                                        visible = showFloatingAudioPlayer,
                                        enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
                                        exit = fadeOut(tween(150)) + slideOutVertically { it / 2 },
                                    ) {
                                        val activeAudio = uiState.activeAudio
                                        if (activeAudio != null) {
                                            PlayFiFloatingAudioPlayer(
                                                audio = activeAudio,
                                                repository = libraryViewModel.repository,
                                                isPlaying = uiState.isAudioPlaying,
                                                positionMs = uiState.audioPositionMs,
                                                durationMs = uiState.audioDurationMs.takeIf { it > 0L }
                                                    ?: activeAudio.durationMs,
                                                hasBottomBarBelow = isBottomTabRoute,
                                                onOpenPlayer = {
                                                    navController.navigateToBottomTab(PlayFiBottomTab.AUDIO_PLAYER)
                                                },
                                                onPreviousClick = libraryViewModel::playPreviousAudio,
                                                onTogglePlayPause = libraryViewModel::toggleCurrentAudioPlayPause,
                                                onNextClick = libraryViewModel::playNextAudio,
                                                onCloseClick = libraryViewModel::stopAudioPlayback,
                                            )
                                        }
                                    }

                                    if (isBottomTabRoute) {
                                        PlayFiFixedBottomBar(
                                            currentRoute = currentRoute,
                                            onTabSelected = { tab ->
                                                navController.navigateToBottomTab(tab)
                                            },
                                        )
                                    }
                                }
                            },
                        ) { innerPadding ->
                            NavHost(
                                navController = navController,
                                startDestination = PlayFiBottomTab.HOME.route,
                                enterTransition = { fadeIn(animationSpec = tween(durationMillis = 120)) },
                                exitTransition = { fadeOut(animationSpec = tween(durationMillis = 120)) },
                                popEnterTransition = { fadeIn(animationSpec = tween(durationMillis = 120)) },
                                popExitTransition = { fadeOut(animationSpec = tween(durationMillis = 120)) },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding),
                            ) {
                                composable(route = PlayFiBottomTab.HOME.route) {
                                    val allAudioLabel = stringResource(R.string.cat_all)
                                    PlayFiHomeScreen(
                                        uiState = uiState,
                                        repository = libraryViewModel.repository,
                                        onMenuClick = { scope.launch { drawerState.open() } },
                                        onAudioFxClick = { navigateToSecondaryRoute(ROUTE_AUDIO_FX) },
                                        onVideoClick = { video ->
                                            val homeQueue = listOfNotNull(uiState.featuredVideo) + uiState.recentVideos
                                            libraryViewModel.onVideoSelected(
                                                video = video,
                                                queue = homeQueue.ifEmpty { uiState.allVideos },
                                                queueLabel = allAudioLabel,
                                            )
                                        },
                                        onAudioClick = { audio ->
                                            val homeQueue = (listOfNotNull(uiState.featuredAudio) + uiState.recentAudios)
                                                .distinctBy { it.uriString }
                                            val sameActive = uiState.hasAudioPlaybackStarted &&
                                                uiState.activeAudio?.uriString == audio.uriString
                                            libraryViewModel.onAudioSelected(
                                                audio = audio,
                                                forceRestart = false,
                                                queue = if (sameActive && uiState.playbackQueue.isNotEmpty()) {
                                                    null
                                                } else {
                                                    homeQueue.ifEmpty { uiState.allAudios }
                                                },
                                                queueLabel = if (sameActive && uiState.queueLabel.isNotBlank()) {
                                                    null
                                                } else {
                                                    allAudioLabel
                                                },
                                            )
                                        },
                                        onOpenAudioPlayer = { audio ->
                                            val homeQueue = (listOfNotNull(uiState.featuredAudio) + uiState.recentAudios)
                                                .distinctBy { it.uriString }
                                            val sameActive = uiState.hasAudioPlaybackStarted &&
                                                uiState.activeAudio?.uriString == audio.uriString
                                            libraryViewModel.openAudioInPlayer(
                                                audio = audio,
                                                queue = if (sameActive && uiState.playbackQueue.isNotEmpty()) {
                                                    null
                                                } else {
                                                    homeQueue.ifEmpty { uiState.allAudios }
                                                },
                                                queueLabel = if (sameActive && uiState.queueLabel.isNotBlank()) {
                                                    null
                                                } else {
                                                    allAudioLabel
                                                },
                                            )
                                            navController.navigateToBottomTab(PlayFiBottomTab.AUDIO_PLAYER)
                                        },
                                        onRefreshLibrary = libraryViewModel::refreshLibrary,
                                        onToggleFavoriteAudio = libraryViewModel::toggleFavoriteAudio,
                                        onNavigateAudio = {
                                            navController.navigateToBottomTab(PlayFiBottomTab.AUDIO)
                                        },
                                        onNavigateVideo = {
                                            navController.navigateToBottomTab(PlayFiBottomTab.VIDEO)
                                        },
                                        onNavigateAudioPlayer = {
                                            navController.navigateToBottomTab(PlayFiBottomTab.AUDIO_PLAYER)
                                        },
                                        onShowAllRecentVideos = {
                                            libraryViewModel.openRecentVideosLibrary()
                                            navController.navigateToBottomTab(PlayFiBottomTab.VIDEO)
                                        },
                                        onShowAllRecentAudios = {
                                            libraryViewModel.openRecentAudiosLibrary()
                                            navController.navigateToBottomTab(PlayFiBottomTab.AUDIO)
                                        },
                                    )
                                }

                                composable(route = PlayFiBottomTab.AUDIO_PLAYER.route) {
                                    AudioPlayerScreen(
                                        uiState = uiState,
                                        repository = libraryViewModel.repository,
                                        onTogglePlayPause = libraryViewModel::toggleCurrentAudioPlayPause,
                                        onPreviousClick = libraryViewModel::playPreviousAudio,
                                        onNextClick = libraryViewModel::playNextAudio,
                                        onSeekTo = libraryViewModel::seekAudioTo,
                                        onSyncPosition = libraryViewModel::syncAudioPosition,
                                        onToggleShuffle = libraryViewModel::toggleShuffle,
                                        onCycleRepeatMode = libraryViewModel::cycleRepeatMode,
                                        onToggleFavorite = libraryViewModel::toggleFavoriteCurrentAudio,
                                        onCreatePlaylist = { name -> libraryViewModel.createPlaylist(name) },
                                        onToggleTrackInPlaylist = libraryViewModel::toggleCurrentTrackInPlaylist,
                                        onSelectQueueTrack = libraryViewModel::onQueueTrackSelected,
                                        onAudioFxClick = { navigateToSecondaryRoute(ROUTE_AUDIO_FX) },
                                        onFloatPlayerClick = {
                                            navController.navigateToBottomTab(PlayFiBottomTab.HOME)
                                        },
                                        onOpenDeviceFloatingPlayer = {
                                            val hasOverlay = runCatching { Settings.canDrawOverlays(context) }
                                                .getOrDefault(false)
                                            if (!hasOverlay) {
                                                libraryViewModel.setDeviceFloatingPlayerEnabled(true)
                                                openOverlayPermissionSettings()
                                            } else {
                                                libraryViewModel.setDeviceFloatingPlayerEnabled(true)
                                                if (!uiState.hasAudioPlaybackStarted) {
                                                    libraryViewModel.toggleCurrentAudioPlayPause()
                                                }
                                                PlayFiPlaybackService.requestShowDeviceFloatingOverlay(context)
                                                (context as? Activity)?.moveTaskToBack(true)
                                            }
                                        },
                                    )
                                }

                                composable(route = PlayFiBottomTab.AUDIO.route) {
                                    AudioLibraryScreen(
                                        uiState = uiState,
                                        repository = libraryViewModel.repository,
                                        onAudioClick = { audio, queue, queueLabel ->
                                            val sameActivePlaying = uiState.hasAudioPlaybackStarted &&
                                                uiState.activeAudio?.uriString == audio.uriString &&
                                                uiState.isAudioPlaying
                                            if (!sameActivePlaying) {
                                                libraryViewModel.onAudioSelected(
                                                    audio = audio,
                                                    forceRestart = false,
                                                    queue = queue,
                                                    queueLabel = queueLabel,
                                                )
                                            }
                                            navController.navigateToBottomTab(PlayFiBottomTab.AUDIO_PLAYER)
                                        },
                                        onToggleFavorite = libraryViewModel::toggleFavoriteAudio,
                                        onCreatePlaylist = { name, initialUri ->
                                            libraryViewModel.createPlaylist(name, initialUri)
                                        },
                                        onRenamePlaylist = libraryViewModel::renamePlaylist,
                                        onDeletePlaylist = libraryViewModel::deletePlaylist,
                                        onAddTrackToPlaylist = libraryViewModel::addTrackToPlaylist,
                                        onRemoveTrackFromPlaylist = libraryViewModel::removeTrackFromPlaylist,
                                        onRefreshLibrary = libraryViewModel::refreshLibrary,
                                        onPermissionGranted = {
                                            libraryViewModel.checkPermissions(refreshOnReturn = true)
                                        },
                                        onSortOptionSelected = { category, option ->
                                            libraryViewModel.setAudioCategorySortOption(category.name, option)
                                        },
                                        onConsumePendingCategory = libraryViewModel::consumePendingAudioLibraryCategory,
                                    )
                                }

                                composable(route = PlayFiBottomTab.VIDEO.route) {
                                    VideoLibraryScreen(
                                        uiState = uiState,
                                        repository = libraryViewModel.repository,
                                        onVideoClick = { video, queue, queueLabel ->
                                            libraryViewModel.onVideoSelected(
                                                video = video,
                                                queue = queue,
                                                queueLabel = queueLabel,
                                            )
                                        },
                                        onToggleFavoriteVideo = libraryViewModel::toggleFavoriteVideo,
                                        onCreateVideoPlaylist = { name, initialUri ->
                                            libraryViewModel.createVideoPlaylist(name, initialUri)
                                        },
                                        onRenameVideoPlaylist = libraryViewModel::renameVideoPlaylist,
                                        onDeleteVideoPlaylist = libraryViewModel::deleteVideoPlaylist,
                                        onAddVideoToPlaylist = libraryViewModel::addVideoToPlaylist,
                                        onRemoveVideoFromPlaylist = libraryViewModel::removeVideoFromPlaylist,
                                        onRefreshLibrary = libraryViewModel::refreshLibrary,
                                        onPermissionGranted = {
                                            libraryViewModel.checkPermissions(refreshOnReturn = true)
                                        },
                                        onConsumePendingCategory = libraryViewModel::consumePendingVideoLibraryCategory,
                                    )
                                }

                                composable(route = ROUTE_AUDIO_FX) {
                                    AudioFxScreen(
                                        uiState = uiState,
                                        actions = audioFxActions,
                                        onBackClick = popSecondaryRoute,
                                    )
                                }

                                composable(route = ROUTE_SETTINGS) {
                                    PlayFiSettingsScreen(
                                        uiState = uiState,
                                        onBackClick = popSecondaryRoute,
                                        onRefreshLibrary = libraryViewModel::refreshLibrary,
                                        onToggleShuffle = libraryViewModel::toggleShuffle,
                                        onCycleRepeatMode = libraryViewModel::cycleRepeatMode,
                                        onOpenAudioFx = { navigateToSecondaryRoute(ROUTE_AUDIO_FX) },
                                        onClearHistory = libraryViewModel::clearPlaybackHistory,
                                        onToggleBackgroundPlay = libraryViewModel::toggleBackgroundPlayEnabled,
                                        onToggleDeviceFloatingPlayer = {
                                            val nextEnabled = !uiState.isDeviceFloatingPlayerEnabled
                                            libraryViewModel.setDeviceFloatingPlayerEnabled(nextEnabled)
                                            val hasOverlay = runCatching { Settings.canDrawOverlays(context) }
                                                .getOrDefault(false)
                                            if (nextEnabled && !hasOverlay) {
                                                openOverlayPermissionSettings()
                                            }
                                        },
                                        onToggleVideoResume = libraryViewModel::toggleVideoResumeEnabled,
                                        onToggleAudioResume = libraryViewModel::toggleAudioResumeEnabled,
                                    )
                                }

                                composable(route = ROUTE_ABOUT) {
                                    AboutPlayFiScreen(
                                        onBackClick = popSecondaryRoute,
                                        onOpenPrivacyPolicy = { navigateToSecondaryRoute(ROUTE_PRIVACY_POLICY) },
                                    )
                                }

                                composable(route = ROUTE_PRIVACY_POLICY) {
                                    PrivacyPolicyScreen(
                                        onBackClick = popSecondaryRoute,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        uiState.activeVideoPlayback?.let { activeVideo ->
            PlayFiVideoPlaybackDialog(
                video = activeVideo,
                uiState = uiState,
                audioFxActions = audioFxActions,
                audioProcessorFactory = libraryViewModel::createVideoAudioProcessor,
                onMediaReleased = libraryViewModel::detachVideoDsp,
                onNextVideo = libraryViewModel::playNextVideo,
                onPreviousVideo = { libraryViewModel.playPreviousVideo(0L) },
                onVisualAdjustmentsChange = libraryViewModel::updateVideoVisualAdjustments,
                onResetVisualAdjustments = libraryViewModel::resetVideoVisualAdjustments,
                onAspectRatioSelect = libraryViewModel::setVideoAspectRatio,
                onPlaybackSpeedSelect = libraryViewModel::setVideoPlaybackSpeed,
                onOrientationLockToggle = libraryViewModel::setVideoOrientationLocked,
                onSubtitleTrackSelected = libraryViewModel::setVideoSubtitleTrack,
                onToggleSubtitleEnabled = libraryViewModel::toggleVideoSubtitleEnabled,
                onDismiss = libraryViewModel::dismissVideoPlayer,
                isMinimized = uiState.isVideoMinimized,
                hasBottomBarVisible = isBottomTabRoute && !uiState.isStartupBrandingVisible,
                isInPictureInPictureMode = isInPictureInPictureMode,
                supportsPip = supportsPip,
                pipPlayPauseSignal = pipPlayPauseSignal,
                pipDismissSignal = pipDismissSignal,
                onMinimize = libraryViewModel::minimizeVideoPlayer,
                onExpandFromMini = libraryViewModel::expandVideoPlayer,
                onRequestPip = onRequestPip,
                onPipPlaybackStateChanged = { playing ->
                    libraryViewModel.updateVideoPlaybackState(isPlaying = playing)
                },
                onVideoPipMetadataChanged = onVideoPipMetadataChanged,
                onPreviousVideoAtPosition = libraryViewModel::playPreviousVideo,
                onRegisterPlayer = libraryViewModel::registerVideoPlayer,
                onUnregisterPlayer = libraryViewModel::unregisterVideoPlayer,
                onPlaybackPositionChanged = libraryViewModel::updateVideoPlaybackState,
                onVideoCompleted = libraryViewModel::onVideoPlaybackCompleted,
                onToggleBackgroundPlay = libraryViewModel::toggleBackgroundPlayEnabled,
                onImmersiveFullscreenChanged = onImmersiveVideoModeChanged,
                preCapturedSafeBars = preCapturedSafeBars,
            )
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun rememberShellCachedSystemBarInsets(): WindowInsets {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val view = LocalView.current
    val systemBars = WindowInsets.systemBars
    val ignoringVisibility = WindowInsets.systemBarsIgnoringVisibility
    val cutout = WindowInsets.displayCutout

    var cachedLeftPx by remember(isLandscape) { mutableIntStateOf(0) }
    var cachedTopPx by remember(isLandscape) { mutableIntStateOf(0) }
    var cachedRightPx by remember(isLandscape) { mutableIntStateOf(0) }
    var cachedBottomPx by remember(isLandscape) { mutableIntStateOf(0) }

    val rootStable = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        view.rootWindowInsets
    } else {
        null
    }
    val rootCutout = rootStable?.displayCutout

    @Suppress("DEPRECATION")
    val observedLeft = maxOf(
        systemBars.getLeft(density, layoutDirection),
        ignoringVisibility.getLeft(density, layoutDirection),
        cutout.getLeft(density, layoutDirection),
        rootStable?.stableInsetLeft ?: 0,
        rootCutout?.safeInsetLeft ?: 0,
    )
    @Suppress("DEPRECATION")
    val observedTop = maxOf(
        systemBars.getTop(density),
        ignoringVisibility.getTop(density),
        cutout.getTop(density),
        rootStable?.stableInsetTop ?: 0,
        rootCutout?.safeInsetTop ?: 0,
    )
    @Suppress("DEPRECATION")
    val observedRight = maxOf(
        systemBars.getRight(density, layoutDirection),
        ignoringVisibility.getRight(density, layoutDirection),
        cutout.getRight(density, layoutDirection),
        rootStable?.stableInsetRight ?: 0,
        rootCutout?.safeInsetRight ?: 0,
    )
    @Suppress("DEPRECATION")
    val observedBottom = maxOf(
        systemBars.getBottom(density),
        ignoringVisibility.getBottom(density),
        cutout.getBottom(density),
        rootStable?.stableInsetBottom ?: 0,
        rootCutout?.safeInsetBottom ?: 0,
    )

    if (observedLeft > cachedLeftPx) cachedLeftPx = observedLeft
    if (observedTop > cachedTopPx) cachedTopPx = observedTop
    if (observedRight > cachedRightPx) cachedRightPx = observedRight
    if (observedBottom > cachedBottomPx) cachedBottomPx = observedBottom

    return if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        WindowInsets(
            left = cachedLeftPx,
            top = cachedTopPx,
            right = cachedRightPx,
            bottom = cachedBottomPx,
        )
    } else {
        ignoringVisibility
    }
}

@Composable
private fun PlayFiFloatingAudioPlayer(
    audio: AudioMediaItem,
    repository: DeviceMediaRepository,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    hasBottomBarBelow: Boolean,
    onOpenPlayer: () -> Unit,
    onPreviousClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextClick: () -> Unit,
    onCloseClick: () -> Unit,
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val progress = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val openPlayerLabel = stringResource(R.string.cd_open_audio_player)
    val insetsModifier = if (hasBottomBarBelow) {
        Modifier.windowInsetsPadding(
            WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
        )
    } else {
        Modifier.windowInsetsPadding(
            WindowInsets.navigationBars.union(
                WindowInsets.displayCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
        )
    }

    val isShortViewport = LocalConfiguration.current.screenHeightDp < 440

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(insetsModifier)
            .padding(horizontal = 10.dp, vertical = if (isShortViewport) 4.dp else 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClickLabel = openPlayerLabel, onClick = onOpenPlayer)
                .testTag("mini_audio_player_bar"),
            shape = RoundedCornerShape(16.dp),
            color = PlayFiSecondaryBlack,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, PlayFiBorder),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 10.dp,
                            end = 6.dp,
                            top = if (isShortViewport) 5.dp else 8.dp,
                            bottom = if (isShortViewport) 5.dp else 8.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(contentAlignment = Alignment.BottomEnd) {
                        DeviceMediaThumbnail(
                            uriString = audio.uriString,
                            isVideo = false,
                            repository = repository,
                            albumArtUriString = audio.albumArtUriString,
                            shape = RoundedCornerShape(8.dp),
                            contentDescription = audio.title,
                            placeholderIconSize = 18.dp,
                            modifier = Modifier.size(if (isShortViewport) 34.dp else 40.dp),
                        )
                        if (isPlaying) {
                            Box(
                                modifier = Modifier
                                    .padding(2.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(PlayFiOrange),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(onClickLabel = openPlayerLabel, onClick = onOpenPlayer),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = audio.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = PlayFiWhite,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("mini_audio_player_title"),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = PlayFiCardSurface,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = PlayFiBorder,
                                ),
                                modifier = Modifier.testTag("mini_audio_bg_badge"),
                            ) {
                                Text(
                                    text = stringResource(R.string.bg_player_badge),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = PlayFiOrange,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                )
                            }
                            Text(
                                text = "${audio.artist} • ${
                                    stringResource(
                                        if (isPlaying) {
                                            R.string.bg_player_playing_status
                                        } else {
                                            R.string.bg_player_paused_status
                                        },
                                    )
                                }",
                                style = MaterialTheme.typography.bodySmall,
                                color = PlayFiSecondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    IconButton(
                        onClick = onPreviousClick,
                        modifier = Modifier
                            .size(48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("mini_audio_previous_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = stringResource(R.string.cd_previous_track),
                            tint = PlayFiWhite,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    PlayFiTransportPlayButton(
                        isPlaying = isPlaying,
                        contentDescription = stringResource(R.string.cd_play_pause_track),
                        onClick = onTogglePlayPause,
                        buttonSize = if (isShortViewport) 34.dp else 38.dp,
                        iconSize = if (isShortViewport) 19.dp else 21.dp,
                        modifier = Modifier.testTag("mini_audio_play_pause_button"),
                    )

                    IconButton(
                        onClick = onNextClick,
                        modifier = Modifier
                            .size(48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("mini_audio_next_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.cd_next_track),
                            tint = PlayFiWhite,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    IconButton(
                        onClick = onCloseClick,
                        modifier = Modifier
                            .size(48.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("mini_audio_close_button"),
                    ) {
                        Surface(
                            modifier = Modifier.size(28.dp),
                            shape = CircleShape,
                            color = PlayFiCardSurface,
                            border = BorderStroke(1.dp, PlayFiBorder),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_close_mini_audio),
                                    tint = PlayFiSecondaryText,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                }

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = PlayFiOrange,
                    trackColor = PlayFiBorder,
                )
            }
        }
    }
}

@Composable
private fun PlayFiFixedBottomBar(
    currentRoute: String,
    onTabSelected: (PlayFiBottomTab) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = PlayFiSecondaryBlack,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 1.dp,
                color = PlayFiBorder,
            )
            NavigationBar(
                containerColor = PlayFiSecondaryBlack,
                contentColor = PlayFiWhite,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets.navigationBars.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                ),
                modifier = Modifier.testTag("playfi_fixed_bottom_nav"),
            ) {
                PlayFiBottomTab.entries.forEach { tab ->
                    val selected = currentRoute == tab.route
                    val label = stringResource(tab.labelResId)
                    NavigationBarItem(
                        selected = selected,
                        onClick = { onTabSelected(tab) },
                        modifier = Modifier.testTag(tab.testTag),
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = label,
                                modifier = Modifier.size(23.dp),
                            )
                        },
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = PlayFiWhite,
                            selectedTextColor = PlayFiOrange,
                            indicatorColor = PlayFiOrange,
                            unselectedIconColor = PlayFiWhite,
                            unselectedTextColor = PlayFiSecondaryText,
                        ),
                    )
                }
            }
        }
    }
}

private fun NavHostController.navigateToBottomTab(tab: PlayFiBottomTab) {
    if (currentDestination?.route == tab.route) return
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
