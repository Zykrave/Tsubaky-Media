import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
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
import data.DesktopConfigStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image as SkiaImage
import theme.TsubakyTheme
import ui.AppShell
import ui.DesktopAppState
import ui.DesktopScreenHost
import java.io.File

private fun loadAppIcon(): BitmapPainter? = runCatching {
    Thread.currentThread().contextClassLoader
        .getResourceAsStream("icon.png")
        ?.use { stream ->
            BitmapPainter(SkiaImage.makeFromEncoded(stream.readBytes()).toComposeImageBitmap())
        }
}.getOrNull()

private fun purgeOldTempSubtitles() {
    runCatching {
        val subsDir = File(System.getProperty("java.io.tmpdir"), "tsubaky_subs")
        if (subsDir.isDirectory) {
            subsDir.listFiles()?.forEach { file ->
                runCatching { file.delete() }
            }
        }
    }
}

fun main() {
    if (System.getProperty("skiko.renderApi") == null) {
        System.setProperty("skiko.renderApi", "DIRECT3D")
    }
    println("[Skiko] renderApi=${System.getProperty("skiko.renderApi")} vsync=${System.getProperty("skiko.vsync.enabled")}")
    val initialConfig = DesktopConfigStore.load()
    application {
        val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)
        val scope = rememberCoroutineScope()
        val appState = remember { DesktopAppState(scope, initialConfig) }
        val appIcon by produceState<Painter?>(null) {
            value = withContext(Dispatchers.IO) { loadAppIcon() }
        }

        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) { purgeOldTempSubtitles() }
        }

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
            LaunchedEffect(window) {
                val activeBackend = runCatching {
                    fun findSkiaLayer(comp: java.awt.Component): Any? {
                        if (comp.javaClass.name == "org.jetbrains.skiko.SkiaLayer") return comp
                        if (comp is java.awt.Container) {
                            for (child in comp.components) {
                                findSkiaLayer(child)?.let { return it }
                            }
                        }
                        return null
                    }
                    val layer = findSkiaLayer(window)
                    if (layer != null) {
                        val api = layer.javaClass.getMethod("getRenderApi").invoke(layer)
                        val info = runCatching { layer.javaClass.getMethod("getComponent").invoke(layer) }.getOrNull()
                        "actualRenderApi=$api layer=${layer.javaClass.simpleName} component=${info?.javaClass?.simpleName}"
                    } else {
                        "actualRenderApi=<SkiaLayer not found>"
                    }
                }.getOrElse { "actualRenderApi=<error: ${it::class.simpleName}: ${it.message}>" }
                println("[Skiko] runtime $activeBackend")
            }
            CompositionLocalProvider(LocalOverscrollFactory provides null) {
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
    }
}
