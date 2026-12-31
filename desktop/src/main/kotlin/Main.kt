import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.jetbrains.skia.Image as SkiaImage
import theme.TsubakyTheme
import ui.AppShell
import ui.DesktopAppState
import ui.DesktopScreenHost

private fun loadAppIcon(): BitmapPainter? = runCatching {
    Thread.currentThread().contextClassLoader
        .getResourceAsStream("icon.png")
        ?.use { stream ->
            BitmapPainter(SkiaImage.makeFromEncoded(stream.readBytes()).toComposeImageBitmap())
        }
}.getOrNull()

fun main() = application {
    val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)
    val scope = rememberCoroutineScope()
    val appState = remember { DesktopAppState(scope) }
    val appIcon = remember { loadAppIcon() }

    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "Tsubaky-Media",
        icon = appIcon,
        undecorated = true,
        resizable = true,
        onPreviewKeyEvent = { event ->
            if (event.type == KeyEventType.KeyDown && event.isCtrlPressed && event.key == Key.K) {
                appState.triggerSearchFocus()
                true
            } else {
                false
            }
        },
    ) {
        TsubakyTheme(
            themeMode = appState.config.themeMode,
            accentPreset = appState.config.accentPreset,
        ) {
            AppShell(
                windowState = windowState,
                appState = appState,
                onClose = ::exitApplication,
            ) {
                DesktopScreenHost(appState)
            }
        }
    }
}
