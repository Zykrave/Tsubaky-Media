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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Image as SkiaImage
import theme.TsubakyColors
import java.util.LinkedHashMap
import java.util.concurrent.TimeUnit

object DesktopImageCache {
    private const val MAX_CACHE_ENTRIES = 260
    private const val MAX_CACHE_BYTES = 160L * 1024L * 1024L // 160 MB

    private val lock = Any()
    private var currentCacheBytes = 0L
    private val lruCache = LinkedHashMap<String, ImageBitmap>(MAX_CACHE_ENTRIES, 0.75f, true)
    private val inFlight = HashMap<String, Deferred<ImageBitmap?>>()

    private fun estimateBytes(bitmap: ImageBitmap): Long =
        bitmap.width.toLong() * bitmap.height.toLong() * 4L

    private fun putInCacheLocked(url: String, bitmap: ImageBitmap) {
        lruCache.put(url, bitmap)?.let { previous ->
            currentCacheBytes -= estimateBytes(previous)
        }
        currentCacheBytes += estimateBytes(bitmap)
        val iterator = lruCache.entries.iterator()
        while (iterator.hasNext() && (currentCacheBytes > MAX_CACHE_BYTES || lruCache.size > MAX_CACHE_ENTRIES)) {
            val eldest = iterator.next()
            currentCacheBytes -= estimateBytes(eldest.value)
            iterator.remove()
        }
        if (currentCacheBytes < 0L) currentCacheBytes = 0L
    }

    // Dedicated scope so cancelling one caller's composition NEVER cancels another caller waiting on the same URL.
    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun load(url: String?): ImageBitmap? {
        if (url.isNullOrBlank()) return null

        val deferred: Deferred<ImageBitmap?> = synchronized(lock) {
            lruCache[url]?.let { return it }
            inFlight[url]?.let { return@synchronized it }
            loaderScope.async {
                try {
                    val req = Request.Builder().url(url).build()
                    val decoded = client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val bytes = resp.body?.bytes() ?: return@use null
                        SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
                    }
                    if (decoded != null) {
                        synchronized(lock) {
                            putInCacheLocked(url, decoded)
                        }
                    }
                    decoded
                } catch (_: Throwable) {
                    // Never cache failures.
                    null
                } finally {
                    synchronized(lock) {
                        inFlight.remove(url)
                    }
                }
            }.also { inFlight[url] = it }
        }

        return deferred.await()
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
