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
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import data.SpecialUsers
import ui.RemoteArtwork

enum class ThemeMode(val id: String, val label: String) {
    LIGHT("LIGHT", "Light"),
    DARK("DARK", "Dark"),
    AMOLED("AMOLED", "AMOLED");

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: DARK
    }
}

enum class AccentPreset(
    val id: String,
    val label: String,
    val color: Color,
    val darkText: Color,
    val lightText: Color,
) {
    INDIGO(
        id = "INDIGO",
        label = "Indigo",
        color = Color(0xFF8EA6F8),
        darkText = Color(0xFF8EA6F8),
        lightText = Color(0xFF1E3A8A),
    ),
    RED(
        id = "RED",
        label = "Red",
        color = Color(0xFFD1243B),
        darkText = Color(0xFFFF7A8C),
        lightText = Color(0xFFA8192D),
    ),
    TEAL(
        id = "TEAL",
        label = "Teal",
        color = Color(0xFF0E9F8E),
        darkText = Color(0xFF4AD6C5),
        lightText = Color(0xFF0A786B),
    );

    companion object {
        fun fromId(id: String?): AccentPreset =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: INDIGO
    }
}

data class CreamInkPalette(
    val isDark: Boolean,
    val background: Color,
    val chrome: Color,
    val card: Color,
    val cardHigh: Color,
    val ink: Color,
    val muted: Color,
    val border: Color,
    val accent: Color,
    val accentText: Color,
    val primaryContainer: Color,
    val onPrimary: Color,
)

private fun paletteFor(mode: ThemeMode, accentPreset: AccentPreset): CreamInkPalette {
    val isDefaultAccent = accentPreset == AccentPreset.INDIGO
    return when (mode) {
        ThemeMode.LIGHT -> {
            val accent = if (isDefaultAccent) Color(0xFF1E3A8A) else accentPreset.color
            val accentText = if (isDefaultAccent) Color(0xFF1E3A8A) else accentPreset.lightText
            val container = if (isDefaultAccent) Color(0xFFDCE3F5) else accent.copy(alpha = 0.14f)
            CreamInkPalette(
                isDark = false,
                background = Color(0xFFF2EBDD),
                chrome = Color(0xFFF9F4EA),
                card = Color(0xFFFBF8F1),
                cardHigh = Color(0xFFEAE1D0),
                ink = Color(0xFF1A1714),
                muted = Color(0xFF6E665B),
                border = Color(0xFFDDD3C2),
                accent = accent,
                accentText = accentText,
                primaryContainer = container,
                onPrimary = Color.White,
            )
        }
        ThemeMode.DARK -> {
            val accent = if (isDefaultAccent) Color(0xFF8EA6F8) else accentPreset.color
            val accentText = if (isDefaultAccent) Color(0xFF8EA6F8) else accentPreset.darkText
            val container = if (isDefaultAccent) Color(0xFF26305A) else accent.copy(alpha = 0.24f)
            val onPrimary = if (isDefaultAccent) Color(0xFF0C1020) else Color.White
            CreamInkPalette(
                isDark = true,
                background = Color(0xFF171512),
                chrome = Color(0xFF1F1C18),
                card = Color(0xFF26221D),
                cardHigh = Color(0xFF302B25),
                ink = Color(0xFFF2EBDD),
                muted = Color(0xFFBEB5A7),
                border = Color(0xFF3F3930),
                accent = accent,
                accentText = accentText,
                primaryContainer = container,
                onPrimary = onPrimary,
            )
        }
        ThemeMode.AMOLED -> {
            val accent = if (isDefaultAccent) Color(0xFF8EA6F8) else accentPreset.color
            val accentText = if (isDefaultAccent) Color(0xFF8EA6F8) else accentPreset.darkText
            val container = if (isDefaultAccent) Color(0xFF26305A) else accent.copy(alpha = 0.24f)
            val onPrimary = if (isDefaultAccent) Color(0xFF0C1020) else Color.White
            CreamInkPalette(
                isDark = true,
                background = Color(0xFF000000),
                chrome = Color(0xFF0B0A09),
                card = Color(0xFF14120F),
                cardHigh = Color(0xFF1E1B17),
                ink = Color(0xFFF2EBDD),
                muted = Color(0xFFBEB5A7),
                border = Color(0xFF2E2A24),
                accent = accent,
                accentText = accentText,
                primaryContainer = container,
                onPrimary = onPrimary,
            )
        }
    }
}

/**
 * Reactive Cream Ink color tokens backed by Compose state so every screen in
 * `:desktop` updates live when [themeMode] or [accentPreset] changes.
 */
object TsubakyColors {
    private var active by mutableStateOf(paletteFor(ThemeMode.DARK, AccentPreset.INDIGO))

    internal fun update(palette: CreamInkPalette) {
        active = palette
    }

    val isDark: Boolean get() = active.isDark
    val Background: Color get() = active.background
    val TitleBar: Color get() = active.chrome
    val Surface: Color get() = active.background
    val SurfaceContainer: Color get() = active.card
    val SurfaceContainerLow: Color get() = active.chrome
    val SurfaceContainerHigh: Color get() = active.cardHigh
    val SurfaceVariant: Color get() = active.cardHigh
    val Primary: Color get() = active.accent
    val AccentText: Color get() = active.accentText
    val OnPrimary: Color get() = active.onPrimary
    val PrimaryContainer: Color get() = active.primaryContainer
    val OnPrimaryContainer: Color get() = if (active.isDark) active.ink else active.accentText
    val Secondary: Color get() = active.muted
    val OnBackground: Color get() = active.ink
    val OnSurface: Color get() = active.ink
    val OnSurfaceVariant: Color get() = active.muted
    val Outline: Color get() = active.border
    val Divider: Color get() = active.border
    val CloseHover: Color = Color(0xFFE81123)
}

private val manropeFontBytesCache = ConcurrentHashMap<String, ByteArray>()

/**
 * Loads bundled static Manrope TTF weights from `desktop/src/main/resources/font/`
 * with safe fallback to [FontFamily.SansSerif] if a resource is missing.
 */
private fun loadManropeFont(resourcePath: String, weight: FontWeight): androidx.compose.ui.text.font.Font? {
    return runCatching {
        val bytes = manropeFontBytesCache.computeIfAbsent(resourcePath) { path ->
            Thread.currentThread().contextClassLoader
                .getResourceAsStream(path)
                ?.use { it.readBytes() }
                ?: throw IllegalStateException("Missing font resource: $path")
        }
        androidx.compose.ui.text.platform.Font(
            identity = resourcePath,
            data = bytes,
            weight = weight,
        )
    }.getOrNull()
}

val TsubakyFontFamily: FontFamily by lazy {
    val fonts = listOfNotNull(
        loadManropeFont("font/Manrope-Regular.ttf", FontWeight.Normal),
        loadManropeFont("font/Manrope-Medium.ttf", FontWeight.Medium),
        loadManropeFont("font/Manrope-SemiBold.ttf", FontWeight.SemiBold),
        loadManropeFont("font/Manrope-Bold.ttf", FontWeight.Bold),
    )
    if (fonts.isNotEmpty()) FontFamily(fonts) else FontFamily.SansSerif
}

private var activeFontFamily by mutableStateOf<FontFamily>(FontFamily.SansSerif)
@Volatile
private var fontLoadStarted = false

private fun buildTypography(fontFamily: FontFamily) = Typography(
    displaySmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.2.sp,
    ),
)

private var activeTypography by mutableStateOf(buildTypography(FontFamily.SansSerif))

val TsubakyTypography: Typography
    get() = activeTypography

private fun buildColorScheme(palette: CreamInkPalette) = if (palette.isDark) {
    darkColorScheme(
        primary = palette.accent,
        onPrimary = palette.onPrimary,
        primaryContainer = palette.primaryContainer,
        onPrimaryContainer = palette.ink,
        secondary = palette.muted,
        onSecondary = palette.background,
        background = palette.background,
        onBackground = palette.ink,
        surface = palette.background,
        onSurface = palette.ink,
        surfaceVariant = palette.cardHigh,
        onSurfaceVariant = palette.muted,
        surfaceContainer = palette.card,
        surfaceContainerLow = palette.chrome,
        surfaceContainerHigh = palette.cardHigh,
        outline = palette.border,
        outlineVariant = palette.border,
    )
} else {
    lightColorScheme(
        primary = palette.accent,
        onPrimary = palette.onPrimary,
        primaryContainer = palette.primaryContainer,
        onPrimaryContainer = palette.accent,
        secondary = palette.muted,
        onSecondary = palette.card,
        background = palette.background,
        onBackground = palette.ink,
        surface = palette.background,
        onSurface = palette.ink,
        surfaceVariant = palette.cardHigh,
        onSurfaceVariant = palette.muted,
        surfaceContainer = palette.card,
        surfaceContainerLow = palette.chrome,
        surfaceContainerHigh = palette.cardHigh,
        outline = palette.border,
        outlineVariant = palette.border,
    )
}

@Composable
fun TsubakyTheme(
    themeMode: String = ThemeMode.DARK.id,
    accentPreset: String = AccentPreset.INDIGO.id,
    content: @Composable () -> Unit,
) {
    LaunchedEffect(Unit) {
        if (!fontLoadStarted) {
            fontLoadStarted = true
            val loaded = withContext(Dispatchers.IO) { TsubakyFontFamily }
            if (loaded !== activeFontFamily) {
                activeFontFamily = loaded
                activeTypography = buildTypography(loaded)
            }
        }
    }
    val palette = paletteFor(ThemeMode.fromId(themeMode), AccentPreset.fromId(accentPreset))
    TsubakyColors.update(palette)
    MaterialTheme(
        colorScheme = buildColorScheme(palette),
        typography = TsubakyTypography,
        content = content,
    )
}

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
    val windowInfo = LocalWindowInfo.current
    val devRingBrush = remember {
        Brush.sweepGradient(
            colors = listOf(
                Color(0xFF00F0FF),
                Color(0xFF8B2AFA),
                Color(0xFFFF3D9A),
                Color(0xFF84CFFF),
                Color(0xFF00F0FF),
            ),
        )
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        if (isDev) {
            val angleState = if (windowInfo.isWindowFocused) {
                val transition = rememberInfiniteTransition(label = "devNeonRing")
                transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 5200, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart,
                    ),
                    label = "devNeonAngle",
                )
            } else {
                null
            }
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        rotationZ = angleState?.value ?: 0f
                    },
            ) {
                val strokeWidth = 2.5.dp.toPx()
                drawCircle(
                    brush = devRingBrush,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )
            }
        }

        val innerPadding = if (isDev) 3.5.dp else 0.dp
        val borderModifier = if (isDev) {
            Modifier
        } else {
            Modifier.border(1.5.dp, TsubakyColors.Outline.copy(alpha = 0.85f), CircleShape)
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
