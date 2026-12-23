package com.example.core.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.PlayFiBlack
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiWhite

/**
 * Official PlayFi main brand logo artwork preserving original emblem proportions and palette.
 */
@Composable
fun PlayFiBrandLogo(
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") iconSize: Dp = 20.dp,
    showBadgeFrame: Boolean = true,
) {
    val brandDescription = stringResource(R.string.cd_playfi_brand)
    val badgeShape = RoundedCornerShape(8.dp)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(badgeShape)
            .background(PlayFiBlack)
            .then(
                if (showBadgeFrame) {
                    Modifier.border(
                        width = 1.dp,
                        color = PlayFiBorder,
                        shape = badgeShape,
                    )
                } else {
                    Modifier
                },
            )
            .semantics { contentDescription = brandDescription },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.playfi_logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Official two-tone PlayFi wordmark ("Play" in #FFFFFF, "Fi" in #FF4C13).
 */
@Composable
fun PlayFiWordmark(
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleLarge,
) {
    val appName = stringResource(R.string.app_name)
    val wordmark = if (appName == "PlayFi") {
        buildAnnotatedString {
            withStyle(SpanStyle(color = PlayFiWhite, fontWeight = FontWeight.Bold)) {
                append("Play")
            }
            withStyle(SpanStyle(color = PlayFiOrange, fontWeight = FontWeight.Bold)) {
                append("Fi")
            }
        }
    } else {
        buildAnnotatedString {
            withStyle(SpanStyle(color = PlayFiWhite, fontWeight = FontWeight.Bold)) {
                append(appName)
            }
        }
    }
    Text(
        text = wordmark,
        style = style,
        modifier = modifier,
    )
}

/**
 * Modern custom geometric icon library crafted for PlayFi's purple-black-white aesthetic,
 * replacing generic Material UI defaults with crisp custom vector paths.
 */
object PlayFiIcons {
    private val solidFill = SolidColor(Color.White)

    val Home: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiHome",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = solidFill,
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(12f, 3.1f)
                lineTo(3.4f, 10.1f)
                curveTo(2.9f, 10.5f, 3.1f, 11.4f, 3.8f, 11.4f)
                horizontalLineTo(5.3f)
                verticalLineTo(19.2f)
                curveTo(5.3f, 20.1f, 6.0f, 20.8f, 6.9f, 20.8f)
                horizontalLineTo(9.8f)
                verticalLineTo(15.2f)
                curveTo(9.8f, 14.4f, 10.5f, 13.7f, 11.3f, 13.7f)
                horizontalLineTo(12.7f)
                curveTo(13.5f, 13.7f, 14.2f, 14.4f, 14.2f, 15.2f)
                verticalLineTo(20.8f)
                horizontalLineTo(17.1f)
                curveTo(18.0f, 20.8f, 18.7f, 20.1f, 18.7f, 19.2f)
                verticalLineTo(11.4f)
                horizontalLineTo(20.2f)
                curveTo(20.9f, 11.4f, 21.1f, 10.5f, 20.6f, 10.1f)
                lineTo(12f, 3.1f)
                close()
            }
        }.build()
    }

    val HomeOutlined: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiHomeOutlined",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = solidFill,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3.8f, 10.6f)
                lineTo(12f, 3.8f)
                lineTo(20.2f, 10.6f)
                moveTo(6.1f, 9.2f)
                verticalLineTo(19.0f)
                curveTo(6.1f, 19.7f, 6.7f, 20.2f, 7.4f, 20.2f)
                horizontalLineTo(10.0f)
                verticalLineTo(15.3f)
                curveTo(10.0f, 14.6f, 10.6f, 14.0f, 11.3f, 14.0f)
                horizontalLineTo(12.7f)
                curveTo(13.4f, 14.0f, 14.0f, 14.6f, 14.0f, 15.3f)
                verticalLineTo(20.2f)
                horizontalLineTo(16.6f)
                curveTo(17.3f, 20.2f, 17.9f, 19.7f, 17.9f, 19.0f)
                verticalLineTo(9.2f)
            }
        }.build()
    }

    val Headphones: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiHeadphones",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = solidFill,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.2f, 14.5f)
                verticalLineTo(12.2f)
                curveTo(4.2f, 7.8f, 7.7f, 4.3f, 12f, 4.3f)
                curveTo(16.3f, 4.3f, 19.8f, 7.8f, 19.8f, 12.2f)
                verticalLineTo(14.5f)
            }
            path(fill = solidFill) {
                moveTo(3.6f, 13.4f)
                curveTo(3.6f, 12.6f, 4.3f, 12.0f, 5.1f, 12.0f)
                horizontalLineTo(6.4f)
                curveTo(7.3f, 12.0f, 8.0f, 12.7f, 8.0f, 13.6f)
                verticalLineTo(18.2f)
                curveTo(8.0f, 19.1f, 7.3f, 19.8f, 6.4f, 19.8f)
                horizontalLineTo(5.1f)
                curveTo(4.3f, 19.8f, 3.6f, 19.1f, 3.6f, 18.2f)
                close()
                moveTo(16.0f, 13.6f)
                curveTo(16.0f, 12.7f, 16.7f, 12.0f, 17.6f, 12.0f)
                horizontalLineTo(18.9f)
                curveTo(19.7f, 12.0f, 20.4f, 12.6f, 20.4f, 13.4f)
                verticalLineTo(18.2f)
                curveTo(20.4f, 19.1f, 19.7f, 19.8f, 18.9f, 19.8f)
                horizontalLineTo(17.6f)
                curveTo(16.7f, 19.8f, 16.0f, 19.1f, 16.0f, 18.2f)
                close()
            }
        }.build()
    }

    val AudioNote: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiAudioNote",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = solidFill) {
                moveTo(10.0f, 4.2f)
                lineTo(19.0f, 2.8f)
                curveTo(19.7f, 2.7f, 20.3f, 3.2f, 20.3f, 3.9f)
                verticalLineTo(15.6f)
                curveTo(20.3f, 17.4f, 18.8f, 18.8f, 17.0f, 18.8f)
                curveTo(15.3f, 18.8f, 14.0f, 17.5f, 14.0f, 15.9f)
                curveTo(14.0f, 14.3f, 15.3f, 13.0f, 17.0f, 13.0f)
                curveTo(17.5f, 13.0f, 18.0f, 13.1f, 18.4f, 13.3f)
                verticalLineTo(7.4f)
                lineTo(10.9f, 8.6f)
                verticalLineTo(17.2f)
                curveTo(10.9f, 19.0f, 9.4f, 20.4f, 7.6f, 20.4f)
                curveTo(5.9f, 20.4f, 4.6f, 19.1f, 4.6f, 17.5f)
                curveTo(4.6f, 15.9f, 5.9f, 14.6f, 7.6f, 14.6f)
                curveTo(8.1f, 14.6f, 8.6f, 14.7f, 9.0f, 14.9f)
                verticalLineTo(5.3f)
                curveTo(9.0f, 4.7f, 9.4f, 4.3f, 10.0f, 4.2f)
                close()
            }
        }.build()
    }

    val VideoPlay: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiVideoPlay",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = solidFill,
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(5.2f, 4.5f)
                horizontalLineTo(18.8f)
                curveTo(20.1f, 4.5f, 21.2f, 5.6f, 21.2f, 6.9f)
                verticalLineTo(17.1f)
                curveTo(21.2f, 18.4f, 20.1f, 19.5f, 18.8f, 19.5f)
                horizontalLineTo(5.2f)
                curveTo(3.9f, 19.5f, 2.8f, 18.4f, 2.8f, 17.1f)
                verticalLineTo(6.9f)
                curveTo(2.8f, 5.6f, 3.9f, 4.5f, 5.2f, 4.5f)
                close()
                moveTo(10.2f, 8.8f)
                curveTo(9.7f, 8.5f, 9.1f, 8.9f, 9.1f, 9.5f)
                verticalLineTo(14.5f)
                curveTo(9.1f, 15.1f, 9.7f, 15.5f, 10.2f, 15.2f)
                lineTo(15.2f, 12.7f)
                curveTo(15.8f, 12.4f, 15.8f, 11.6f, 15.2f, 11.3f)
                lineTo(10.2f, 8.8f)
                close()
            }
        }.build()
    }

    val Equalizer: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiEqualizer",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = solidFill,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(5.5f, 19.5f); lineTo(5.5f, 11.5f)
                moveTo(5.5f, 7.5f); lineTo(5.5f, 4.5f)
                moveTo(12.0f, 19.5f); lineTo(12.0f, 15.0f)
                moveTo(12.0f, 11.0f); lineTo(12.0f, 4.5f)
                moveTo(18.5f, 19.5f); lineTo(18.5f, 9.5f)
                moveTo(18.5f, 5.5f); lineTo(18.5f, 4.5f)
            }
            path(fill = solidFill) {
                // Slider knobs
                moveTo(3.5f, 9.5f); curveTo(3.5f, 8.4f, 4.4f, 7.5f, 5.5f, 7.5f); curveTo(6.6f, 7.5f, 7.5f, 8.4f, 7.5f, 9.5f); curveTo(7.5f, 10.6f, 6.6f, 11.5f, 5.5f, 11.5f); curveTo(4.4f, 11.5f, 3.5f, 10.6f, 3.5f, 9.5f); close()
                moveTo(10.0f, 13.0f); curveTo(10.0f, 11.9f, 10.9f, 11.0f, 12.0f, 11.0f); curveTo(13.1f, 11.0f, 14.0f, 11.9f, 14.0f, 13.0f); curveTo(14.0f, 14.1f, 13.1f, 15.0f, 12.0f, 15.0f); curveTo(10.9f, 15.0f, 10.0f, 14.1f, 10.0f, 13.0f); close()
                moveTo(16.5f, 7.5f); curveTo(16.5f, 6.4f, 17.4f, 5.5f, 18.5f, 5.5f); curveTo(19.6f, 5.5f, 20.5f, 6.4f, 20.5f, 7.5f); curveTo(20.5f, 8.6f, 19.6f, 9.5f, 18.5f, 9.5f); curveTo(17.4f, 9.5f, 16.5f, 8.6f, 16.5f, 7.5f); close()
            }
        }.build()
    }

    val Menu: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiMenu",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = solidFill,
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(4.0f, 6.5f); lineTo(20.0f, 6.5f)
                moveTo(4.0f, 12.0f); lineTo(16.5f, 12.0f)
                moveTo(4.0f, 17.5f); lineTo(20.0f, 17.5f)
            }
        }.build()
    }

    val Play: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiPlay",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = solidFill) {
                moveTo(8.2f, 5.6f)
                curveTo(7.4f, 5.1f, 6.5f, 5.7f, 6.5f, 6.6f)
                verticalLineTo(17.4f)
                curveTo(6.5f, 18.3f, 7.4f, 18.9f, 8.2f, 18.4f)
                lineTo(18.0f, 13.0f)
                curveTo(18.8f, 12.6f, 18.8f, 11.4f, 18.0f, 11.0f)
                lineTo(8.2f, 5.6f)
                close()
            }
        }.build()
    }

    val Pause: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiPause",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = solidFill) {
                moveTo(7.0f, 5.5f); horizontalLineTo(9.8f); curveTo(10.4f, 5.5f, 10.8f, 5.9f, 10.8f, 6.5f); verticalLineTo(17.5f); curveTo(10.8f, 18.1f, 10.4f, 18.5f, 9.8f, 18.5f); horizontalLineTo(7.0f); curveTo(6.4f, 18.5f, 6.0f, 18.1f, 6.0f, 17.5f); verticalLineTo(6.5f); curveTo(6.0f, 5.9f, 6.4f, 5.5f, 7.0f, 5.5f); close()
                moveTo(14.2f, 5.5f); horizontalLineTo(17.0f); curveTo(17.6f, 5.5f, 18.0f, 5.9f, 18.0f, 6.5f); verticalLineTo(17.5f); curveTo(18.0f, 18.1f, 17.6f, 18.5f, 17.0f, 18.5f); horizontalLineTo(14.2f); curveTo(13.6f, 18.5f, 13.2f, 18.1f, 13.2f, 17.5f); verticalLineTo(6.5f); curveTo(13.2f, 5.9f, 13.6f, 5.5f, 14.2f, 5.5f); close()
            }
        }.build()
    }

    val SkipNext: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiSkipNext",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = solidFill) {
                moveTo(6.2f, 6.4f); curveTo(5.6f, 6.0f, 4.9f, 6.5f, 4.9f, 7.2f); verticalLineTo(16.8f); curveTo(4.9f, 17.5f, 5.6f, 18.0f, 6.2f, 17.6f); lineTo(14.4f, 12.8f); curveTo(15.0f, 12.4f, 15.0f, 11.6f, 14.4f, 11.2f); close()
                moveTo(16.8f, 6.2f); horizontalLineTo(18.3f); curveTo(18.9f, 6.2f, 19.3f, 6.6f, 19.3f, 7.2f); verticalLineTo(16.8f); curveTo(19.3f, 17.4f, 18.9f, 17.8f, 18.3f, 17.8f); horizontalLineTo(16.8f); curveTo(16.2f, 17.8f, 15.8f, 17.4f, 15.8f, 16.8f); verticalLineTo(7.2f); curveTo(15.8f, 6.6f, 16.2f, 6.2f, 16.8f, 6.2f); close()
            }
        }.build()
    }

    val SkipPrevious: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiSkipPrevious",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = solidFill) {
                moveTo(17.8f, 6.4f); curveTo(18.4f, 6.0f, 19.1f, 6.5f, 19.1f, 7.2f); verticalLineTo(16.8f); curveTo(19.1f, 17.5f, 18.4f, 18.0f, 17.8f, 17.6f); lineTo(9.6f, 12.8f); curveTo(9.0f, 12.4f, 9.0f, 11.6f, 9.6f, 11.2f); close()
                moveTo(5.7f, 6.2f); horizontalLineTo(7.2f); curveTo(7.8f, 6.2f, 8.2f, 6.6f, 8.2f, 7.2f); verticalLineTo(16.8f); curveTo(8.2f, 17.4f, 7.8f, 17.8f, 7.2f, 17.8f); horizontalLineTo(5.7f); curveTo(5.1f, 17.8f, 4.7f, 17.4f, 4.7f, 16.8f); verticalLineTo(7.2f); curveTo(4.7f, 6.6f, 5.1f, 6.2f, 5.7f, 6.2f); close()
            }
        }.build()
    }

    val Search: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiSearch",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = solidFill,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(10.8f, 4.5f)
                curveTo(14.3f, 4.5f, 17.1f, 7.3f, 17.1f, 10.8f)
                curveTo(17.1f, 14.3f, 14.3f, 17.1f, 10.8f, 17.1f)
                curveTo(7.3f, 17.1f, 4.5f, 14.3f, 4.5f, 10.8f)
                curveTo(4.5f, 7.3f, 7.3f, 4.5f, 10.8f, 4.5f)
                close()
                moveTo(15.5f, 15.5f)
                lineTo(19.6f, 19.6f)
            }
        }.build()
    }

    val Settings: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiSettings",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = solidFill,
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12f, 8.8f)
                curveTo(13.8f, 8.8f, 15.2f, 10.2f, 15.2f, 12.0f)
                curveTo(15.2f, 13.8f, 13.8f, 15.2f, 12.0f, 15.2f)
                curveTo(10.2f, 15.2f, 8.8f, 13.8f, 8.8f, 12.0f)
                curveTo(8.8f, 10.2f, 10.2f, 8.8f, 12.0f, 8.8f)
                close()
                moveTo(12.0f, 3.6f); lineTo(12.0f, 5.4f)
                moveTo(12.0f, 18.6f); lineTo(12.0f, 20.4f)
                moveTo(3.6f, 12.0f); lineTo(5.4f, 12.0f)
                moveTo(18.6f, 12.0f); lineTo(20.4f, 12.0f)
                moveTo(6.1f, 6.1f); lineTo(7.4f, 7.4f)
                moveTo(16.6f, 16.6f); lineTo(17.9f, 17.9f)
                moveTo(17.9f, 6.1f); lineTo(16.6f, 7.4f)
                moveTo(7.4f, 16.6f); lineTo(6.1f, 17.9f)
            }
        }.build()
    }

    val Favorite: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiFavorite",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = solidFill) {
                moveTo(12.0f, 3.3f)
                lineTo(14.5f, 8.4f)
                lineTo(20.1f, 9.2f)
                lineTo(16.0f, 13.2f)
                lineTo(17.0f, 18.8f)
                lineTo(12.0f, 16.2f)
                lineTo(7.0f, 18.8f)
                lineTo(8.0f, 13.2f)
                lineTo(3.9f, 9.2f)
                lineTo(9.5f, 8.4f)
                close()
            }
        }.build()
    }

    val Playlist: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiPlaylist",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = solidFill,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(4.0f, 6.5f); lineTo(16.5f, 6.5f)
                moveTo(4.0f, 11.5f); lineTo(16.5f, 11.5f)
                moveTo(4.0f, 16.5f); lineTo(11.5f, 16.5f)
            }
            path(fill = solidFill) {
                moveTo(15.2f, 14.0f)
                lineTo(20.2f, 16.8f)
                lineTo(15.2f, 19.6f)
                close()
            }
        }.build()
    }

    val Folder: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiFolder",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = solidFill) {
                moveTo(3.4f, 6.8f)
                curveTo(3.4f, 5.7f, 4.3f, 4.8f, 5.4f, 4.8f)
                horizontalLineTo(9.6f)
                lineTo(11.4f, 6.8f)
                horizontalLineTo(18.6f)
                curveTo(19.7f, 6.8f, 20.6f, 7.7f, 20.6f, 8.8f)
                verticalLineTo(17.2f)
                curveTo(20.6f, 18.3f, 19.7f, 19.2f, 18.6f, 19.2f)
                horizontalLineTo(5.4f)
                curveTo(4.3f, 19.2f, 3.4f, 18.3f, 3.4f, 17.2f)
                close()
            }
        }.build()
    }

    val History: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiHistory",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = solidFill,
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12.0f, 4.2f)
                curveTo(16.3f, 4.2f, 19.8f, 7.7f, 19.8f, 12.0f)
                curveTo(19.8f, 16.3f, 16.3f, 19.8f, 12.0f, 19.8f)
                curveTo(7.7f, 19.8f, 4.2f, 16.3f, 4.2f, 12.0f)
                curveTo(4.2f, 9.5f, 5.4f, 7.2f, 7.4f, 5.8f)
                moveTo(12.0f, 7.8f)
                verticalLineTo(12.3f)
                lineTo(15.2f, 14.1f)
            }
        }.build()
    }

    val ChevronRight: ImageVector by lazy {
        ImageVector.Builder(
            name = "PlayFiChevronRight",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = solidFill,
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(9.2f, 6.2f)
                lineTo(15.0f, 12.0f)
                lineTo(9.2f, 17.8f)
            }
        }.build()
    }
}
