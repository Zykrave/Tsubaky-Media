package ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Image as SkiaImage
import theme.TsubakyColors
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object DesktopImageCache {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun load(url: String?): ImageBitmap? {
        if (url.isNullOrBlank()) return null
        cache[url]?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching null
                    val bytes = resp.body?.bytes() ?: return@runCatching null
                    val bitmap = SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
                    if (cache.size > 160) cache.clear()
                    cache[url] = bitmap
                    bitmap
                }
            }.getOrNull()
        }
    }
}

@Composable
fun RemoteArtwork(
    url: String?,
    title: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    showInitialOnEmpty: Boolean = true,
) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = url) {
        value = DesktopImageCache.load(url)
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = title,
            modifier = modifier,
            contentScale = contentScale,
            alignment = alignment,
        )
    } else {
        val hash = title.hashCode()
        val accent = Color(
            red = (0x24 + ((hash ushr 16) and 0x2F)) / 255f,
            green = (0x2D + ((hash ushr 8) and 0x2F)) / 255f,
            blue = (0x3D + (hash and 0x3F)) / 255f,
        )
        Box(
            modifier = modifier.background(
                Brush.linearGradient(
                    colors = listOf(accent, TsubakyColors.SurfaceContainer),
                ),
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (showInitialOnEmpty && title.isNotBlank()) {
                Text(
                    text = title.take(2).uppercase(),
                    color = TsubakyColors.Primary.copy(alpha = 0.85f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
