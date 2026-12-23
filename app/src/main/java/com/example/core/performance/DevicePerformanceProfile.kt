package com.example.core.performance

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

@Immutable
data class DevicePerformanceProfile(
    val isLowRamDevice: Boolean = false,
    val isPowerSaveMode: Boolean = false,
) {
    val enableRichAnimations: Boolean
        get() = !isLowRamDevice && !isPowerSaveMode

    val maxThumbnailDecodePx: Int
        get() = if (isLowRamDevice) 256 else 480

    val maxCachedThumbnails: Int
        get() = if (isLowRamDevice) 16 else 32
}

@Composable
fun rememberDevicePerformanceProfile(): DevicePerformanceProfile {
    val context = LocalContext.current
    val activityManager = remember(context) {
        context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    }
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    val isLowRam = remember(activityManager) {
        activityManager?.isLowRamDevice == true
    }

    var isPowerSave by remember(powerManager) {
        mutableStateOf(powerManager?.isPowerSaveMode == true)
    }

    DisposableEffect(context, powerManager) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                    isPowerSave = powerManager?.isPowerSaveMode == true
                }
            }
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    return remember(isLowRam, isPowerSave) {
        DevicePerformanceProfile(
            isLowRamDevice = isLowRam,
            isPowerSaveMode = isPowerSave,
        )
    }
}
