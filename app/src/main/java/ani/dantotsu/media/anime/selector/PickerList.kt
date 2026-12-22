package ani.dantotsu.media.anime.selector

/**
 * Source Picker v3 Final: pure list logic (no Android types).
 *
 * The fragment turns every (extractor, video) pair into a [PickerRow].
 * [PickerListBuilder] then:
 *  - merges STREAM rows that share provider + group name + audio kind
 *    into one [PickerEntry.StreamGroup] with one button per quality;
 *  - keeps every RELEASE (torrent) row as its own [PickerEntry.Release], except
 *    that one release offered in several qualities (one group at 1080p/720p/480p:
 *    same name apart from the resolution and CRC) becomes one card with a
 *    button per quality;
 *  - picks a Best match with a visible reason ([BestMatch]);
 *  - moves the Best match, then other rows from the remembered release
 *    family, to the top. Everything else keeps the extension's order.
 */

/** Position of one playable video: extractor index + video index inside it. */
data class RowRef(val extractor: Int, val video: Int)

enum class AudioKind { SUB, DUB, DUAL }

data class PickerRow(
    val ref: RowRef,
    /** Extension package (or another stable provider id); null if unknown. */
    val provider: String?,
    val presentation: SourcePresentationKind,
    /** Card header from the summarizer: host/group for streams, release group for torrents. */
    val header: String,
    /** Vertical resolution in pixels, if known (extension data first, then parsed text). */
    val resolution: Int?,
    /** "HLS", "MP4", "DASH" or "Torrent"; null if unknown. */
    val transport: String?,
    val audioKind: AudioKind?,
    /** Extension marked this video/server as preferred. */
    val preferred: Boolean = false,
    /** Matches the remembered exact selection for this anime. */
    val rememberedExact: Boolean = false,
    /** Matches the remembered release family (provider + group) for this anime. */
    val rememberedFamily: Boolean = false,
    /**
     * The row [FamilyAutoSelector] picks from the remembered family (same quality, same
     * batch first), i.e. the row auto-play would start. Only meaningful with [rememberedFamily].
     */
    val familyChoice: Boolean = false,
    /** What the Filter panel filters and sorts by. */
    val facets: RowFacets = RowFacets(),
    /** Release name without resolution/CRC ([ReleaseQualityKey]); rows sharing it are one release in several qualities. */
    val qualityKey: String? = null,
)

data class QualityVariant(val ref: RowRef, val label: String, val resolution: Int?, val transport: String?)

/** What a stream card shows: the quality it plays, and the other links for its "Also" row. */
object StreamCardQualities {
    /** The variant a tap on the card plays: [defaultRef] when it is one of the card's, else the first. */
    fun main(entry: PickerEntry.StreamGroup, defaultRef: RowRef?): QualityVariant? =
        (entry.primary + entry.alternates).firstOrNull { it.ref == defaultRef } ?: entry.primary.firstOrNull()

    /**
     * Every other link, highest quality first: "720p", "480p"; a label shared by two
     * links gets its transport ("1080p · MP4").
     */
    fun others(entry: PickerEntry.StreamGroup, main: QualityVariant?): List<Pair<QualityVariant, String>> {
        val all = entry.primary + entry.alternates
        val shared = all.groupingBy { it.label }.eachCount().filterValues { it > 1 }.keys
        return all.filter { it !== main }
            .sortedByDescending { it.resolution ?: -1 }
            .map { v ->
                v to if (v.label in shared && !v.transport.isNullOrBlank()) "${v.label} · ${v.transport}" else v.label
            }
    }
}

sealed class PickerEntry {
    abstract val audioKind: AudioKind?
    abstract val refs: List<RowRef>

    data class StreamGroup(
        val name: String,
        /** Short audio/language tag shown next to the name, e.g. "Sub · English". */
        val audioTag: String?,
        override val audioKind: AudioKind?,
        /** One button per quality, highest first. */
        val primary: List<QualityVariant>,
        /** Second links for a quality already in [primary] (e.g. MP4 next to HLS). */
        val alternates: List<QualityVariant>,
        /** Shared transport of the alternates ("MP4"), or null when mixed/unknown. */
        val alternateLabel: String?,
    ) : PickerEntry() {
        override val refs: List<RowRef> get() = primary.map { it.ref } + alternates.map { it.ref }
    }

    /**
     * One release. [row] is what the card shows and plays on a tap; [others] are the same
     * release in other qualities (empty for most releases).
     */
    data class Release(val row: PickerRow, val others: List<PickerRow> = emptyList()) : PickerEntry() {
        override val audioKind: AudioKind? get() = row.audioKind
        override val refs: List<RowRef> get() = listOf(row.ref) + others.map { it.ref }

        /** every quality, highest first; empty when there is only one */
        val qualities: List<PickerRow>
            get() = if (others.isEmpty()) emptyList()
            else (listOf(row) + others).sortedByDescending { it.resolution ?: -1 }
    }
}

enum class BestReason { REMEMBERED, SAME_GROUP, EXTENSION_PREFERRED }

data class BestPick(val ref: RowRef, val reason: BestReason)

data class PickerList(
    val entries: List<PickerEntry>,
    val best: BestPick?,
    /** Index in [entries] of the entry holding [best], or -1. */
    val bestIndex: Int,
    /** A family is remembered for this anime, but no row belongs to it. */
    val rememberedFamilyMissing: Boolean,
) {
    /**
     * True only for the one row picked from memory (exact pick or the single
     * row of the remembered group). Its quality button is the filled one;
     * an extension-preferred best match or ties fill nothing.
     */
    fun isRememberedQuality(ref: RowRef): Boolean =
        best != null && best.reason != BestReason.EXTENSION_PREFERRED && best.ref == ref

    /**
     * The quality a tap on the card plays, and the one filled quality button on it: the
     * remembered quality when it is on this card, otherwise the highest. Same rule on stream
     * and release cards; every card with quality buttons fills exactly one.
     */
    fun defaultQuality(entry: PickerEntry): RowRef? = when (entry) {
        is PickerEntry.StreamGroup ->
            entry.refs.firstOrNull { isRememberedQuality(it) } ?: entry.primary.firstOrNull()?.ref
        is PickerEntry.Release -> entry.row.ref
    }
}

object AudioKindDetector {
    private val DUAL = Regex("""(?i)\b(dual[\s._-]?audio|dual|multi[\s._-]?audio)\b""")
    private val DUB = Regex("""(?i)\b(dub|dubbed|english[\s._-]?dub)\b""")
    private val SUB = Regex("""(?i)\b(sub|subs|subbed|softsub|hardsub|raw[\s._-]?sub)\b""")

    // A paren holding only an audio language, as some sources name their
    // servers: "GRPB (English) - 1080p" is the dub, "(Japanese)" the sub.
    private val LANG_PAREN = Regex("""(?i)\(\s*(english|eng|japanese|jpn|jp)\s*\)""")

    /**
     * Dual wins over Dub, Dub over Sub. A bare language paren is the last
     * fallback: English audio is a dub, Japanese audio is the sub.
     * Null when the text names none.
     */
    fun detect(text: String): AudioKind? = when {
        DUAL.containsMatchIn(text) -> AudioKind.DUAL
        DUB.containsMatchIn(text) -> AudioKind.DUB
        SUB.containsMatchIn(text) -> AudioKind.SUB
        else -> LANG_PAREN.find(text)?.groupValues?.get(1)?.lowercase()?.let {
            if (it.startsWith("j")) AudioKind.SUB else AudioKind.DUB
        }
    }

    fun label(kind: AudioKind): String = when (kind) {
        AudioKind.SUB -> "Sub"
        AudioKind.DUB -> "Dub"
        AudioKind.DUAL -> "Dual"
    }
}

object StreamNameCleaner {
    private val RESOLUTION = ResolutionParser.TOKEN
    private val SIZE = Regex("""(?i)\(?\b\d+(?:[.,]\d+)?\s?(?:kb|mb|gb)\b\)?""")
    private val TRANSPORT = Regex("""(?i)\b(hls|m3u8|mp4|dash|mkv)\b""")
    private val AUDIO_PAREN =
        Regex("""(?i)\(\s*((?:sub|dub|dual|softsub|hardsub)[^)]*|english|eng|japanese|jpn|jp)\s*\)""")
    private val EMPTY_PARENS = Regex("""\(\s*\)|\[\s*]""")
    private val EDGE_SEPARATORS = Regex("""^[\s\-–—·•|:,/]+|[\s\-–—·•|:,/]+$""")
    private val SPACES = Regex("""\s{2,}""")

    /**
     * Name used both for display and for grouping: resolution, size and
     * transport words are removed so "GRPB 360p" and "GRPB 1080p" merge.
     * Falls back to the trimmed input when cleaning would empty it.
     */
    fun groupName(header: String): String {
        val withoutAudio = AUDIO_PAREN.replace(header, " ")
        val cleaned = withoutAudio
            .replace(RESOLUTION, " ")
            .replace(SIZE, " ")
            .replace(TRANSPORT, " ")
            .replace(EMPTY_PARENS, " ")
            .replace(SPACES, " ")
            .replace(EDGE_SEPARATORS, "")
            .trim()
        return cleaned.ifEmpty { header.trim() }
    }

    /** "GRPB (Sub/English)" -> "Sub · English"; null when there is no such tag. */
    fun audioTag(header: String): String? {
        val inner = AUDIO_PAREN.find(header)?.groupValues?.get(1)?.trim() ?: return null
        when (inner.lowercase()) {
            "english", "eng" -> return "Dub · English"
            "japanese", "jpn", "jp" -> return "Sub"
        }
        val parts = inner.split('/', ',', '|', '-').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        return parts.joinToString(" · ") { p -> p.replaceFirstChar { it.uppercaseChar() } }
    }
}

/**
 * A release name with what differs between the qualities of one release taken out:
 * resolution ("1080p", "(720p)", "1920x1080", "4K") and the CRC ("[A1B2C3D4]").
 * "[GroupA] Show - 05 (1080p) [F2A1B3C4].mkv" and "... (720p) [0B9D7E21].mkv" share a key.
 * Null when the name has no resolution (nothing to merge on).
 */
object ReleaseQualityKey {
    private val RESOLUTION = ResolutionParser.TOKEN
    private val CRC = Regex("""[\[(][0-9A-Fa-f]{8}[\])]""")
    private val EXT = Regex("""(?i)\.(mkv|mp4|avi|webm|m4v|ts)$""")
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

    fun of(releaseName: String?, fileName: String? = null): String? {
        if (releaseName.isNullOrBlank() || !RESOLUTION.containsMatchIn(releaseName)) return null
        fun norm(s: String) = NON_WORD.replace(
            CRC.replace(RESOLUTION.replace(EXT.replace(s.trim(), ""), " "), " ").lowercase(), " ",
        ).trim()
        val file = fileName?.substringAfterLast('/')?.takeIf { it.isNotBlank() && it.trim() != releaseName.trim() }
        return listOfNotNull(norm(releaseName), file?.let(::norm)).joinToString("\u0000")
    }
}

object ResolutionLabel {
    fun label(resolution: Int?): String? = when {
        resolution == null || resolution <= 0 -> null
        resolution >= 2000 -> "4K"
        else -> "${resolution}p"
    }

    /** Extension-supplied value wins; otherwise parse the text ([ResolutionParser]). */
    fun resolve(extensionResolution: Int?, text: String?): Int? {
        if (extensionResolution != null && extensionResolution > 0) return extensionResolution
        return ResolutionParser.height(text)
    }
}

object BestMatch {
    /**
     * Remembered exact pick first, then the remembered family's row (the single one,
     * or the one [FamilyAutoSelector] picks among several, so the picker marks what
     * auto-play would start), then a single extension-preferred row. Ties at any level
     * mean no Best match: the picker never guesses between equals.
     */
    fun pick(rows: List<PickerRow>): BestPick? {
        rows.singleOrNull { it.rememberedExact }?.let { return BestPick(it.ref, BestReason.REMEMBERED) }
        if (rows.count { it.rememberedExact } > 1) return null
        val family = rows.filter { it.rememberedFamily }
        if (family.size == 1) return BestPick(family[0].ref, BestReason.SAME_GROUP)
        if (family.size > 1) {
            return family.singleOrNull { it.familyChoice }?.let { BestPick(it.ref, BestReason.SAME_GROUP) }
        }
        rows.singleOrNull { it.preferred }?.let { return BestPick(it.ref, BestReason.EXTENSION_PREFERRED) }
        return null
    }
}

object PickerListBuilder {
    fun build(rows: List<PickerRow>): PickerList =
        build(rows, hasRememberedFamily = false, preferDub = false)

    /** Same as [build], plus whether a remembered family exists and audio sort preference. */
    fun build(
        rows: List<PickerRow>,
        hasRememberedFamily: Boolean,
        preferDub: Boolean = false,
    ): PickerList {
        val best = if (rows.size > 1) BestMatch.pick(rows) else null
        // a release card shows (and a tap plays) the remembered quality, otherwise the highest
        val entries = group(
            rows,
            best?.takeIf { it.reason != BestReason.EXTENSION_PREFERRED }?.ref,
            preferDub = preferDub,
        )
        val familyRefs = rows.filter { it.rememberedFamily }.map { it.ref }.toSet()
        val ordered = order(entries, best, familyRefs)
        val bestIndex = best?.let { b -> ordered.indexOfFirst { b.ref in it.refs } } ?: -1
        return PickerList(
            entries = ordered,
            best = best,
            bestIndex = bestIndex,
            rememberedFamilyMissing = hasRememberedFamily && rows.isNotEmpty() && rows.none { it.rememberedFamily },
        )
    }

    fun group(
        rows: List<PickerRow>,
        best: RowRef? = null,
        preferDub: Boolean = false,
    ): List<PickerEntry> {
        val out = mutableListOf<PickerEntry>()
        val releaseGroups = releaseQualityGroups(rows)
        val groupIndex = mutableMapOf<String, Int>()
        val groupRows = mutableMapOf<String, MutableList<PickerRow>>()
        for (row in rows) {
            if (row.presentation != SourcePresentationKind.STREAM) {
                val same = releaseGroups[row.ref]
                when {
                    same == null -> out += PickerEntry.Release(row)
                    same.first().ref == row.ref -> out += releaseCard(same, best)
                    else -> Unit // already in the card of its first quality
                }
                continue
            }
            val name = StreamNameCleaner.groupName(row.header)
            val key = listOf(row.provider.orEmpty(), name.lowercase(), row.audioKind?.name.orEmpty())
                .joinToString("\u0000")
            val existing = groupIndex[key]
            if (existing == null) {
                groupIndex[key] = out.size
                groupRows[key] = mutableListOf(row)
                out += PickerEntry.Release(row) // placeholder, replaced below
            } else {
                groupRows.getValue(key) += row
            }
        }
        for ((key, index) in groupIndex) {
            out[index] = streamGroup(groupRows.getValue(key))
        }
        return sortStreamGroups(out, preferDub)
    }

    /**
     * Stream servers come back in a different order on each open, so stream
     * cards take a fixed order: preferred audio (Sub or Dub), the alternate,
     * Dual, unknown, then name. They keep the slots stream cards held;
     * releases stay where the source put them.
     */
    private fun sortStreamGroups(
        entries: MutableList<PickerEntry>,
        preferDub: Boolean,
    ): List<PickerEntry> {
        val slots = entries.indices.filter { entries[it] is PickerEntry.StreamGroup }
        val sorted = slots.map { entries[it] as PickerEntry.StreamGroup }
            .sortedWith(
                compareBy<PickerEntry.StreamGroup> { audioSortRank(it.audioKind, preferDub) }
                    .thenBy { it.name.lowercase() }
            )
        slots.forEachIndexed { i, slot -> entries[slot] = sorted[i] }
        return entries
    }

    private fun audioSortRank(kind: AudioKind?, preferDub: Boolean): Int = when (kind) {
        AudioKind.SUB -> if (preferDub) 1 else 0
        AudioKind.DUB -> if (preferDub) 0 else 1
        AudioKind.DUAL -> 2
        null -> Int.MAX_VALUE
    }

    private fun streamGroup(rows: List<PickerRow>): PickerEntry.StreamGroup {
        val first = rows.first()
        // Highest first; unknown resolution last; stable within equal values.
        val sorted = rows.withIndex()
            .sortedWith(compareByDescending<IndexedValue<PickerRow>> { it.value.resolution ?: -1 }
                    .thenBy { it.value.transport.orEmpty() }
                    .thenBy { it.index }
            )
            .map { it.value }
        val primary = mutableListOf<QualityVariant>()
        val alternates = mutableListOf<QualityVariant>()
        val seen = mutableSetOf<Int?>()
        for (row in sorted) {
            val variant = QualityVariant(
                ref = row.ref,
                label = ResolutionLabel.label(row.resolution) ?: row.transport ?: "Play",
                resolution = row.resolution,
                transport = row.transport,
            )
            // Unknown resolutions never collapse into each other.
            if (row.resolution != null && !seen.add(row.resolution)) alternates += variant else primary += variant
        }
        val altTransports = alternates.map { it.transport }.distinct()
        val primaryTransports = primary.map { it.transport }.toSet()
        val alternateLabel = altTransports.singleOrNull()
            ?.takeIf { it !in primaryTransports || primaryTransports.size > 1 }
        return PickerEntry.StreamGroup(
            name = StreamNameCleaner.groupName(first.header),
            audioTag = StreamNameCleaner.audioTag(first.header)
                ?: first.audioKind?.let { AudioKindDetector.label(it) },
            audioKind = first.audioKind,
            primary = primary,
            alternates = alternates,
            alternateLabel = alternateLabel,
        )
    }

    /**
     * Rows of one release in two or more qualities, keyed by each member's ref, in source
     * order. One row per resolution: a second row with the same resolution and key (a repost)
     * keeps its own card, and so does a row whose resolution is unknown.
     */
    private fun releaseQualityGroups(rows: List<PickerRow>): Map<RowRef, List<PickerRow>> {
        val buckets = LinkedHashMap<String, MutableList<PickerRow>>()
        for (row in rows) {
            if (row.presentation == SourcePresentationKind.STREAM) continue
            val key = row.qualityKey ?: continue
            val res = row.resolution ?: continue
            val k = listOf(row.provider.orEmpty(), key, row.audioKind?.name.orEmpty()).joinToString("\u0000")
            val bucket = buckets.getOrPut(k) { mutableListOf() }
            if (bucket.none { it.resolution == res }) bucket += row
        }
        val out = HashMap<RowRef, List<PickerRow>>()
        for (bucket in buckets.values) {
            if (bucket.size < 2) continue
            bucket.forEach { out[it.ref] = bucket }
        }
        return out
    }

    /** The card shows the remembered quality when it is one of them, else the highest. */
    private fun releaseCard(rows: List<PickerRow>, best: RowRef?): PickerEntry.Release {
        val main = rows.firstOrNull { it.ref == best }
            ?: rows.singleOrNull { it.rememberedExact }
            ?: rows.maxBy { it.resolution ?: -1 }
        return PickerEntry.Release(main, rows.filter { it !== main })
    }

    fun order(entries: List<PickerEntry>, best: BestPick?, familyRefs: Set<RowRef>): List<PickerEntry> {
        if (best == null && familyRefs.isEmpty()) return entries
        val bestEntries = entries.filter { e -> best != null && best.ref in e.refs }
        val familyEntries = entries.filter { e -> e !in bestEntries && e.refs.any { it in familyRefs } }
        val rest = entries.filter { it !in bestEntries && it !in familyEntries }
        return bestEntries + familyEntries + rest
    }
}

object AudioKindFilter {
    /** Kinds present, in fixed order. The filter row shows only when there are two or more. */
    fun kinds(entries: List<PickerEntry>): List<AudioKind> {
        val present = entries.mapNotNull { it.audioKind }.toSet()
        return AudioKind.values().filter { it in present }
    }

    fun shouldShow(entries: List<PickerEntry>): Boolean = kinds(entries).size >= 2

    /**
     * Initial audio chip when the user has not chosen one manually.
     * Existing best match (remembered exact/family or single extension-preferred)
     * takes priority; otherwise selects DUB/SUB from [preferDub] when available,
     * falling back to null (All) so DUAL and unknown entries remain accessible.
     */
    fun initialFilter(
        entries: List<PickerEntry>,
        bestIndex: Int,
        preferDub: Boolean,
    ): AudioKind? {
        if (!shouldShow(entries)) return null
        if (bestIndex >= 0) return entries.getOrNull(bestIndex)?.audioKind
        val preferred = if (preferDub) AudioKind.DUB else AudioKind.SUB
        return preferred.takeIf { it in kinds(entries) }
    }

    /** Null selection = All. Entries with an unknown kind appear only under All. */
    fun apply(entries: List<PickerEntry>, selected: AudioKind?): List<PickerEntry> =
        if (selected == null) entries else entries.filter { it.audioKind == selected }

    fun count(entries: List<PickerEntry>, kind: AudioKind?): Int = apply(entries, kind).size
}

object SeederHealth {
    const val LOW_THRESHOLD = 10
    private val NUMBER = Regex("""\d[\d,.\s]*""")

    fun isLow(seeders: Int?): Boolean = seeders != null && seeders < LOW_THRESHOLD

    fun parse(text: String?): Int? =
        text?.let { NUMBER.find(it)?.value?.filter(Char::isDigit)?.toIntOrNull() }

    /** low counts are shown in the error colour, not with extra words */
    fun label(seeders: Int): String = if (seeders == 1) "1 seed" else "$seeders seeds"
}

object TagLineBudget {
    /**
     * How many tags fit on one line. Tags keep their priority order; when
     * not all fit, a "+N" chip is reserved at the end. At least one tag is
     * always kept so the quality never disappears.
     *
     * @param widths measured tag widths, in priority order
     * @param gap space between neighbours
     * @param available width of the line
     * @param plusWidth width of the "+N" chip for a given N
     */
    fun fit(widths: List<Int>, gap: Int, available: Int, plusWidth: (Int) -> Int): Int {
        val n = widths.size
        if (n == 0) return 0
        fun used(k: Int): Int = widths.take(k).sum() + gap * (k - 1).coerceAtLeast(0)
        if (used(n) <= available) return n
        for (k in n - 1 downTo 1) {
            val total = used(k) + gap + plusWidth(n - k)
            if (total <= available) return k
        }
        return 1
    }
}

object TransportLabel {
    fun of(url: String?, formatName: String?): String? {
        val u = url.orEmpty()
        if (u.startsWith("magnet:", ignoreCase = true) || u.substringBefore('?').endsWith(".torrent", ignoreCase = true)) {
            return "Torrent"
        }
        return when (formatName?.uppercase()) {
            "M3U8" -> "HLS"
            "DASH" -> "DASH"
            "CONTAINER" -> "MP4"
            else -> null
        }
    }
}

object CompactDetails {
    /**
     * Short details panel: group, tracker, the file that will play (only
     * when it differs from the release name, i.e. batches and season
     * packs), then the raw release name. Never the link itself.
     */
    fun lines(
        group: String?,
        tracker: String?,
        fileName: String?,
        rawName: String?,
        transport: String?,
    ): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        group?.takeIf { it.isNotBlank() }?.let { out += "Release group" to it }
        tracker?.takeIf { it.isNotBlank() }?.let { out += "Tracker" to it }
        transport?.takeIf { it.isNotBlank() }?.let { out += "Type" to it }
        val file = fileName?.substringAfterLast('/')?.trim()
        if (!file.isNullOrBlank() && file != rawName?.trim()) out += "Plays file" to file
        rawName?.takeIf { it.isNotBlank() }?.let { out += "Release name" to it }
        return out
    }

    /**
     * Torrent-source text: the first non-metadata line is the release
     * name; a later one ending in a video extension is the file to play.
     */
    fun fileLine(qualityText: String): String? = SourceRowClassifier.fileNameLine(qualityText)
}
