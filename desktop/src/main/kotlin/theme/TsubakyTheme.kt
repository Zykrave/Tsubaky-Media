package theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.SpecialUsers
import ui.RemoteArtwork

object TsubakyColors {
    val Background = Color(0xFF191C1E)
    val TitleBar = Color(0xFF141719)
    val Surface = Color(0xFF191C1E)
    val SurfaceContainer = Color(0xFF23272A)
    val SurfaceContainerLow = Color(0xFF202426)
    val SurfaceContainerHigh = Color(0xFF282D31)
    val SurfaceVariant = Color(0xFF41484D)
    val Primary = Color(0xFF84CFFF)
    val OnPrimary = Color(0xFF00344C)
    val PrimaryContainer = Color(0xFF004C6C)
    val OnPrimaryContainer = Color(0xFFC7E7FF)
    val Secondary = Color(0xFFB6C9D8)
    val OnBackground = Color(0xFFE2E2E5)
    val OnSurface = Color(0xFFE2E2E5)
    val OnSurfaceVariant = Color(0xFFC1C7CE)
    val Outline = Color(0xFF8B9198)
    val Divider = Color(0xFF2A2F33)
    val CloseHover = Color(0xFFE81123)
}

val TsubakyDarkColorScheme = darkColorScheme(
    primary = TsubakyColors.Primary,
    onPrimary = TsubakyColors.OnPrimary,
    primaryContainer = TsubakyColors.PrimaryContainer,
    onPrimaryContainer = TsubakyColors.OnPrimaryContainer,
    secondary = TsubakyColors.Secondary,
    background = TsubakyColors.Background,
    onBackground = TsubakyColors.OnBackground,
    surface = TsubakyColors.Surface,
    onSurface = TsubakyColors.OnSurface,
    surfaceVariant = TsubakyColors.SurfaceVariant,
    onSurfaceVariant = TsubakyColors.OnSurfaceVariant,
    surfaceContainer = TsubakyColors.SurfaceContainer,
    surfaceContainerLow = TsubakyColors.SurfaceContainerLow,
    surfaceContainerHigh = TsubakyColors.SurfaceContainerHigh,
    outline = TsubakyColors.Outline,
)

/**
 * Profile avatar with a 5200ms animated neon ring strictly gated by
 * [SpecialUsers.isDeveloper]. Non-dev users get a standard clean border.
 */
@Composable
fun ProfileAvatarWithDevRing(
    userId: Int?,
    userName: String,
    avatarUrl: String?,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier,
) {
    val isDev = SpecialUsers.isDeveloper(userId)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        if (isDev) {
            val transition = rememberInfiniteTransition(label = "devNeonRing")
            val angle by transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 5200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "devNeonAngle",
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 2.5.dp.toPx()
                rotate(degrees = angle) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color(0xFF00F0FF),
                                Color(0xFF8B2AFA),
                                Color(0xFFFF3D9A),
                                Color(0xFF84CFFF),
                                Color(0xFF00F0FF),
                            ),
                        ),
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                }
            }
        }

        val innerPadding = if (isDev) 3.5.dp else 0.dp
        val borderModifier = if (isDev) {
            Modifier
        } else {
            Modifier.border(1.5.dp, TsubakyColors.Outline.copy(alpha = 0.65f), CircleShape)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .clip(CircleShape)
                .then(borderModifier)
                .background(TsubakyColors.SurfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                RemoteArtwork(
                    url = avatarUrl,
                    title = userName,
                    modifier = Modifier.fillMaxSize(),
                    showInitialOnEmpty = false,
                )
            } else {
                Text(
                    text = userName.take(1).uppercase().ifEmpty { "T" },
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = (size.value * 0.36f).sp,
                    fontWeight = FontWeight.Bold,
                    color = TsubakyColors.Primary,
                )
            }
        }
    }
}
