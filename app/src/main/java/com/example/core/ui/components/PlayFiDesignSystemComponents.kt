package com.example.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.PlayFiBorder
import com.example.ui.theme.PlayFiCardSurface
import com.example.ui.theme.PlayFiDisabled
import com.example.ui.theme.PlayFiElevatedSurface
import com.example.ui.theme.PlayFiOrange
import com.example.ui.theme.PlayFiOrangeDeep
import com.example.ui.theme.PlayFiOrangeHighlight
import com.example.ui.theme.PlayFiOrangeRim
import com.example.ui.theme.PlayFiSecondaryText
import com.example.ui.theme.PlayFiWhite
import com.example.ui.theme.playFiTokens

/**
 * Clean PlayFi card surface modifier with dark surface and subtle border.
 */
@Composable
fun Modifier.playFiCardSurface(
    shape: Shape = RoundedCornerShape(MaterialTheme.playFiTokens.cardCornerRadius),
    highlighted: Boolean = false,
): Modifier {
    val tokens = MaterialTheme.playFiTokens
    return this
        .clip(shape)
        .background(tokens.surfaceCard, shape)
        .border(
            width = 1.dp,
            color = if (highlighted) tokens.accentOrange else tokens.cardBorder,
            shape = shape,
        )
}

/**
 * Unified PlayFi dark surface card (#101010) with subtle #292929 border (or #FF4C13 when active).
 */
@Composable
fun PlayFiCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(MaterialTheme.playFiTokens.cardCornerRadius),
    highlighted: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = MaterialTheme.playFiTokens
    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = tokens.surfaceCard,
        shadowElevation = 0.dp,
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) tokens.accentOrange else tokens.cardBorder,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content,
        )
    }
}

/**
 * Solid PlayFi #FF4C13 primary action button with #FFFFFF label and minimal rounded corners.
 */
@Composable
fun PlayFiGradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val tokens = MaterialTheme.playFiTokens
    val buttonShape = RoundedCornerShape(tokens.controlCornerRadius)

    Button(
        onClick = onClick,
        enabled = enabled,
        shape = buttonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = PlayFiOrange,
            contentColor = PlayFiWhite,
            disabledContainerColor = PlayFiDisabled,
            disabledContentColor = tokens.secondaryText,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        modifier = modifier.minimumInteractiveComponentSize(),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) PlayFiWhite else tokens.secondaryText,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = if (enabled) PlayFiWhite else tokens.secondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Circular solid #FF4C13 action button with #FFFFFF center glyph.
 */
@Composable
fun PlayFiGradientCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    iconSize: Dp = 26.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(PlayFiOrange)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = PlayFiWhite,
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Primary circular orange-gradient Play/Pause transport button shared by the main
 * Audio Player and floating background player surfaces.
 */
@Composable
fun PlayFiTransportPlayButton(
    isPlaying: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 48.dp,
    iconSize: Dp = 28.dp,
) {
    val touchSize = maxOf(buttonSize, 48.dp)
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(touchSize)
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = touchSize / 2),
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(buttonSize)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                PlayFiOrange.copy(alpha = 0.45f),
                                PlayFiOrange.copy(alpha = 0.14f),
                                Color.Transparent,
                            ),
                            radius = size.maxDimension * 0.72f,
                        ),
                    )
                }
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            PlayFiOrangeHighlight,
                            PlayFiOrange,
                            PlayFiOrangeDeep,
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.size(buttonSize),
                shape = CircleShape,
                color = Color.Transparent,
                border = BorderStroke(1.dp, PlayFiOrangeRim.copy(alpha = 0.55f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = contentDescription,
                        tint = PlayFiWhite,
                        modifier = Modifier.size(iconSize),
                    )
                }
            }
        }
    }
}

/**
 * Compact minimal-corner status badge: #FF4C13 fill with #FFFFFF text when active,
 * dark elevated surface (#181818) with #B3B3B3 text and #292929 border otherwise.
 */
@Composable
fun PlayFiPillBadge(
    text: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val badgeShape = RoundedCornerShape(6.dp)
    Surface(
        modifier = modifier,
        shape = badgeShape,
        color = if (highlighted) PlayFiOrange else PlayFiElevatedSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) PlayFiOrange else PlayFiBorder,
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (highlighted) PlayFiWhite else PlayFiSecondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/**
 * Shared section header with crisp white title and #FF4C13 action link.
 */
@Composable
fun PlayFiSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    val tokens = MaterialTheme.playFiTokens
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (actionText != null && onActionClick != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = tokens.accentOrange,
                )
                Icon(
                    imageVector = PlayFiIcons.ChevronRight,
                    contentDescription = null,
                    tint = tokens.accentOrange,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
