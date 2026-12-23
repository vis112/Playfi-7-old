package com.example

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import com.example.core.navigation.PlayFiNavigationShell
import com.example.core.performance.rememberDevicePerformanceProfile
import com.example.core.playback.PlayFiPlaybackService
import com.example.ui.theme.PlayFiTheme

class MainActivity : ComponentActivity() {

    private var isInPipMode by mutableStateOf(false)
    private var pipPlayPauseSignal by mutableIntStateOf(0)
    private var pipDismissSignal by mutableIntStateOf(0)
    private var openAudioPlayerSignal by mutableIntStateOf(0)
    private var hasActiveVideo by mutableStateOf(false)
    private var isVideoPlaying by mutableStateOf(false)
    private var useDarkSystemBars by mutableStateOf(false)
    private var isImmersiveVideoMode by mutableStateOf(false)
    private var videoAspectRatio by mutableStateOf(Rational(16, 9))
    private var videoSourceRectHint: Rect? = null

    private val supportsPip: Boolean by lazy {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_PIP_PLAY_PAUSE) {
                pipPlayPauseSignal += 1
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        configureWindowEdgeToEdgeAndCutouts()
        handleIntentExtras(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(
                pipActionReceiver,
                IntentFilter(ACTION_PIP_PLAY_PAUSE),
                Context.RECEIVER_NOT_EXPORTED,
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(
                pipActionReceiver,
                IntentFilter(ACTION_PIP_PLAY_PAUSE),
            )
        }

        setContent {
            val performanceProfile = rememberDevicePerformanceProfile()
            LaunchedEffect(Unit) {
                applyEdgeToEdgeSystemBarStyle()
            }
            LaunchedEffect(isImmersiveVideoMode) {
                applyEdgeToEdgeSystemBarStyle(restoreVisibleBarsWhenNormal = !isImmersiveVideoMode)
            }
            PlayFiTheme(
                darkTheme = true,
                useDarkSystemBars = true,
                isPureBlackWindow = true,
                performanceProfile = performanceProfile,
            ) {
                PlayFiNavigationShell(
                    isInPictureInPictureMode = isInPipMode,
                    supportsPip = supportsPip,
                    pipPlayPauseSignal = pipPlayPauseSignal,
                    pipDismissSignal = pipDismissSignal,
                    openAudioPlayerSignal = openAudioPlayerSignal,
                    onRequestPip = { enterPipMode() },
                    onActiveVideoPlaybackChanged = { active, playing, isFullVideoSurface ->
                        val changed = hasActiveVideo != active || isVideoPlaying != playing
                        val nextPureBlack = isFullVideoSurface || isInPipMode
                        if (useDarkSystemBars != nextPureBlack) {
                            useDarkSystemBars = nextPureBlack
                        }
                        if (!isFullVideoSurface && isImmersiveVideoMode) {
                            isImmersiveVideoMode = false
                        }
                        hasActiveVideo = active
                        isVideoPlaying = playing
                        if (changed) {
                            updatePipParams()
                        }
                    },
                    onImmersiveVideoModeChanged = { immersive ->
                        if (isImmersiveVideoMode != immersive) {
                            isImmersiveVideoMode = immersive
                        }
                    },
                    onVideoPipMetadataChanged = { aspectRatio, sourceRect ->
                        val clamped = clampPipAspectRatio(aspectRatio)
                        val ratioChanged = videoAspectRatio != clamped
                        val rectChanged = videoSourceRectHint != sourceRect
                        videoAspectRatio = clamped
                        videoSourceRectHint = sourceRect
                        if ((ratioChanged || rectChanged) && hasActiveVideo) {
                            updatePipParams()
                        }
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentExtras(intent)
    }

    private fun handleIntentExtras(intent: Intent?) {
        if (intent?.getBooleanExtra(PlayFiPlaybackService.EXTRA_OPEN_AUDIO_PLAYER, false) == true) {
            openAudioPlayerSignal += 1
            intent.removeExtra(PlayFiPlaybackService.EXTRA_OPEN_AUDIO_PLAYER)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyEdgeToEdgeSystemBarStyle()
    }

    override fun onResume() {
        super.onResume()
        applyEdgeToEdgeSystemBarStyle()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyEdgeToEdgeSystemBarStyle()
        }
    }

    private fun applyEdgeToEdgeSystemBarStyle(restoreVisibleBarsWhenNormal: Boolean = false) {
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        configureWindowEdgeToEdgeAndCutouts()
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (isImmersiveVideoMode && !isInPipMode) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            window.decorView.post {
                if (isImmersiveVideoMode && !isInPipMode) {
                    val postedController = WindowCompat.getInsetsController(window, window.decorView)
                    postedController.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    postedController.hide(WindowInsetsCompat.Type.systemBars())
                }
            }
        } else if (restoreVisibleBarsWhenNormal && !isInPipMode) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun configureWindowEdgeToEdgeAndCutouts() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                @Suppress("DEPRECATION")
                window.isStatusBarContrastEnforced = false
            }
        }
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { unregisterReceiver(pipActionReceiver) }
        }
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            supportsPip &&
            hasActiveVideo &&
            isVideoPlaying
        ) {
            enterPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) {
            pipDismissSignal += 1
        }
    }

    private fun enterPipMode() {
        if (!supportsPip || Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !hasActiveVideo) return
        runCatching {
            enterPictureInPictureMode(buildPipParams(hasActiveVideo, isVideoPlaying))
        }
    }

    private fun updatePipParams() {
        if (!supportsPip || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            setPictureInPictureParams(buildPipParams(hasActiveVideo, isVideoPlaying))
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(activeVideo: Boolean, playing: Boolean): PictureInPictureParams {
        val intent = Intent(ACTION_PIP_PLAY_PAUSE).setPackage(packageName)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            REQUEST_CODE_PIP_PLAY_PAUSE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = Icon.createWithResource(
            this,
            if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
        )
        val label = getString(if (playing) R.string.pip_action_pause else R.string.pip_action_play)
        val action = RemoteAction(icon, label, label, pendingIntent)

        return PictureInPictureParams.Builder()
            .setAspectRatio(clampPipAspectRatio(videoAspectRatio))
            .setActions(listOf(action))
            .apply {
                videoSourceRectHint?.takeIf { !it.isEmpty }?.let { rect ->
                    setSourceRectHint(rect)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setAutoEnterEnabled(activeVideo && playing)
                    setSeamlessResizeEnabled(true)
                }
            }
            .build()
    }

    companion object {
        const val ACTION_PIP_PLAY_PAUSE = "com.example.playfi.ACTION_PIP_PLAY_PAUSE"
        private const val REQUEST_CODE_PIP_PLAY_PAUSE = 1042

        fun clampPipAspectRatio(rational: Rational): Rational {
            if (rational.denominator <= 0 || rational.numerator <= 0) {
                return Rational(16, 9)
            }
            val value = rational.toDouble()
            return when {
                value < 0.42 -> Rational(100, 238)
                value > 2.38 -> Rational(238, 100)
                else -> rational
            }
        }
    }
}
