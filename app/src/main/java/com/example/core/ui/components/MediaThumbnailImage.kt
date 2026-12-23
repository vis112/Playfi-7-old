package com.example.core.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.data.DeviceMediaRepository
import com.example.ui.theme.LocalPerformanceProfile
import com.example.ui.theme.playFiTokens

@Composable
fun DeviceMediaThumbnail(
    uriString: String,
    isVideo: Boolean,
    repository: DeviceMediaRepository,
    shape: Shape,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    albumArtUriString: String? = null,
    placeholderIconSize: Dp = 28.dp,
) {
    val perf = LocalPerformanceProfile.current
    val tokens = MaterialTheme.playFiTokens
    val decodePx = perf.maxThumbnailDecodePx

    var bitmapState by remember(uriString, albumArtUriString, isVideo, decodePx) {
        mutableStateOf<Bitmap?>(null)
    }

    LaunchedEffect(uriString, albumArtUriString, isVideo, decodePx) {
        bitmapState = repository.loadThumbnail(
            uriString = uriString,
            isVideo = isVideo,
            maxPx = decodePx,
            albumArtUriString = albumArtUriString,
        )
    }

    val imageBitmap = remember(bitmapState) { bitmapState?.asImageBitmap() }

    Box(
        modifier = modifier
            .clip(shape)
            .background(tokens.surfaceElevated)
            .border(width = 1.dp, color = tokens.cardBorder, shape = shape),
        contentAlignment = Alignment.Center,
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = if (isVideo) PlayFiIcons.VideoPlay else PlayFiIcons.AudioNote,
                contentDescription = contentDescription,
                tint = tokens.secondaryText,
                modifier = Modifier.size(placeholderIconSize),
            )
        }
    }
}
