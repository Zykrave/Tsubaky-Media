package ani.dantotsu.media.anime

import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import androidx.core.view.isVisible
import ani.dantotsu.App
import ani.dantotsu.R
import ani.dantotsu.databinding.ViewSubDubBadgesBinding
import ani.dantotsu.media.Media
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight, persistent cache of known per-anime, per-source Sub/Dub episode counts.
 *
 * Counts are keyed by `(mediaId, sourceKey)` so loading a sub-only or single-language source
 * cannot overwrite counts already discovered from another source, while refreshing the same
 * source updates or invalidates only that source's entry.
 *
 * Counts are recorded strictly from real loaded provider episode lists (never inferred from
 * totalEpisodes or schedule metadata). Missing/unknown counts stay absent so badges are
 * hidden rather than showing guessed numbers.
 */
object SubDubAvailability {
    private const val PREFS_NAME = "sub_dub_availability"
    private const val SOURCES_KEY_PREFIX = "sources_"
    private const val DEFAULT_SOURCE_KEY = "default"

    data class Counts(val subCount: Int, val dubCount: Int)

    private val memory = ConcurrentHashMap<Int, ConcurrentHashMap<String, Counts>>()

    private fun prefs(context: Context? = App.context) =
        context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun normalizeSourceKey(sourceKey: String?): String =
        sourceKey?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_SOURCE_KEY

    private fun loadSourceMap(mediaId: Int): ConcurrentHashMap<String, Counts> {
        memory[mediaId]?.let { return it }

        val map = ConcurrentHashMap<String, Counts>()
        val raw = prefs()?.getString("$SOURCES_KEY_PREFIX$mediaId", null)
        if (!raw.isNullOrBlank()) {
            raw.lineSequence().forEach { line ->
                val eq = line.indexOf('=')
                if (eq <= 0) return@forEach
                val decodedKey = runCatching { Uri.decode(line.substring(0, eq)) }.getOrNull()
                    ?.takeIf { it.isNotEmpty() } ?: return@forEach
                val parts = line.substring(eq + 1).split(':')
                if (parts.size != 2) return@forEach
                val sub = parts[0].toIntOrNull() ?: return@forEach
                val dub = parts[1].toIntOrNull() ?: return@forEach
                if (sub > 0 || dub > 0) {
                    map[decodedKey] = Counts(sub.coerceAtLeast(0), dub.coerceAtLeast(0))
                }
            }
        }
        val existing = memory.putIfAbsent(mediaId, map)
        return existing ?: map
    }

    private fun persistSourceMap(mediaId: Int, map: Map<String, Counts>) {
        val editor = prefs()?.edit() ?: return
        val key = "$SOURCES_KEY_PREFIX$mediaId"
        if (map.isEmpty()) {
            editor.remove(key).apply()
            return
        }
        val serialized = map.entries
            .filter { it.value.subCount > 0 || it.value.dubCount > 0 }
            .joinToString("\n") { (sourceKey, counts) ->
                "${Uri.encode(sourceKey)}=${counts.subCount}:${counts.dubCount}"
            }
        if (serialized.isEmpty()) {
            editor.remove(key).apply()
        } else {
            editor.putString(key, serialized).apply()
        }
    }

    /**
     * Records observed Sub/Dub counts for `(mediaId, sourceKey)`.
     *
     * When [invalidateIfEmpty] is true (fresh reload for that source) and both counts are 0,
     * the existing cached entry for that specific source is removed so stale counts do not
     * linger. Other sources for the same [mediaId] are never modified.
     */
    fun record(
        mediaId: Int,
        sourceKey: String,
        subCount: Int,
        dubCount: Int,
        invalidateIfEmpty: Boolean = false,
    ) {
        if (mediaId <= 0) return
        val key = normalizeSourceKey(sourceKey)
        val safeSub = subCount.coerceAtLeast(0)
        val safeDub = dubCount.coerceAtLeast(0)
        val map = loadSourceMap(mediaId)

        if (safeSub == 0 && safeDub == 0) {
            if (invalidateIfEmpty && map.remove(key) != null) {
                persistSourceMap(mediaId, map)
            }
            return
        }

        val counts = Counts(safeSub, safeDub)
        if (map[key] == counts) return
        map[key] = counts
        persistSourceMap(mediaId, map)
    }

    /**
     * Records Sub/Dub counts directly from a provider episode map under [sourceKey].
     */
    fun recordFromEpisodes(
        mediaId: Int,
        sourceKey: String,
        episodesMap: Map<String, Episode>?,
        invalidateIfEmpty: Boolean = false,
    ) {
        if (mediaId <= 0) return
        if (episodesMap.isNullOrEmpty()) {
            if (invalidateIfEmpty) record(mediaId, sourceKey, 0, 0, invalidateIfEmpty = true)
            return
        }
        val subCount = episodesMap.values.count { it.hasSub }
        val dubCount = episodesMap.values.count { it.hasDub }
        record(mediaId, sourceKey, subCount, dubCount, invalidateIfEmpty = invalidateIfEmpty)
    }

    /**
     * Returns cached counts for a specific `(mediaId, sourceKey)`, or null when unknown.
     */
    fun getForSource(mediaId: Int, sourceKey: String): Counts? {
        if (mediaId <= 0) return null
        return loadSourceMap(mediaId)[normalizeSourceKey(sourceKey)]
    }

    /**
     * Returns the best known independent Sub/Dub counts across cached sources for [mediaId],
     * or null when no positive counts are known.
     */
    fun get(mediaId: Int): Counts? {
        if (mediaId <= 0) return null
        val values = loadSourceMap(mediaId).values
        if (values.isEmpty()) return null
        var bestSub = 0
        var bestDub = 0
        for (counts in values) {
            if (counts.subCount > bestSub) bestSub = counts.subCount
            if (counts.dubCount > bestDub) bestDub = counts.dubCount
        }
        return if (bestSub > 0 || bestDub > 0) Counts(bestSub, bestDub) else null
    }

    /**
     * Resolves counts for [media] without triggering any network requests.
     * Combines any cached per-source counts with in-memory loaded episodes on [media]
     * (keeping the best known positive count for each audio type).
     */
    fun resolve(media: Media?): Counts? {
        if (media == null || media.id < 0 || media.anime == null) return null
        val cached = get(media.id)
        val loaded = media.anime.episodes
        if (!loaded.isNullOrEmpty()) {
            val loadedSub = loaded.values.count { it.hasSub }
            val loadedDub = loaded.values.count { it.hasDub }
            if (loadedSub > 0 || loadedDub > 0) {
                val sub = maxOf(cached?.subCount ?: 0, loadedSub)
                val dub = maxOf(cached?.dubCount ?: 0, loadedDub)
                return Counts(sub, dub)
            }
        }
        return cached
    }

    /**
     * Binds compact CC / Mic pill badges to [binding]. Hides individual pills or the whole row
     * cleanly when counts are missing or zero.
     */
    fun bind(binding: ViewSubDubBadgesBinding, media: Media?) {
        val counts = resolve(media)
        val subCount = counts?.subCount ?: 0
        val dubCount = counts?.dubCount ?: 0
        val showSub = subCount > 0
        val showDub = dubCount > 0

        binding.subDubBadgesRoot.isVisible = showSub || showDub
        binding.subBadgeContainer.isVisible = showSub
        binding.dubBadgeContainer.isVisible = showDub

        if (showSub) {
            binding.subBadgeCount.text = subCount.toString()
            binding.subBadgeContainer.contentDescription =
                binding.root.context.getString(R.string.sub_count_cd) + ": " + subCount
        }
        if (showDub) {
            binding.dubBadgeCount.text = dubCount.toString()
            binding.dubBadgeContainer.contentDescription =
                binding.root.context.getString(R.string.dub_count_cd) + ": " + dubCount
            val lp = binding.dubBadgeContainer.layoutParams as? ViewGroup.MarginLayoutParams
            val desiredStart = if (showSub) {
                (4 * binding.root.resources.displayMetrics.density).toInt()
            } else 0
            if (lp != null && lp.marginStart != desiredStart) {
                lp.marginStart = desiredStart
                binding.dubBadgeContainer.layoutParams = lp
            }
        }
    }
}
