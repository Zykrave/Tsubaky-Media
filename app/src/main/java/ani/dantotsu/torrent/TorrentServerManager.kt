package ani.dantotsu.torrent

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.data.torrentServer.model.FileStat
import eu.kanade.tachiyomi.data.torrentServer.model.Torrent
import kotlinx.coroutines.CoroutineScope
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.libtorrent4j.*
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Window-only download is done with piece priorities only. Files keep a non-zero
 * priority: libtorrent writes the data of an IGNORE file into its part file, where the
 * relay (which reads the real file from disk) cannot see it.
 */
internal fun ignoreAllPieces(handle: TorrentHandle, lock: Any) {
    try {
        synchronized(lock) {
            if (!handle.isValid) return
            val n = handle.torrentFile()?.numPieces() ?: return
            handle.prioritizePieces(Priority.array(Priority.IGNORE, n))
        }
    } catch (_: Exception) {}
}

/**
 * Safety net for a handle whose file is at IGNORE (data would go to the part file):
 * raise the file to DEFAULT and put its pieces back to IGNORE so only the windows
 * raised afterwards download. Never lowers another file. Caller holds the handle lock.
 * Returns true when it changed something.
 */
internal fun ensureFileStreamable(handle: TorrentHandle, fileIndex: Int, fileFirstPiece: Int, fileLastPiece: Int): Boolean {
    val files = handle.filePriorities()
    if (fileIndex !in files.indices || files[fileIndex] != Priority.IGNORE) return false
    files[fileIndex] = Priority.DEFAULT
    handle.prioritizeFiles(files)
    val pieces = handle.piecePriorities()
    for (p in fileFirstPiece..minOf(fileLastPiece, pieces.size - 1)) pieces[p] = Priority.IGNORE
    handle.prioritizePieces(pieces)
    return true
}

data class StreamingPiecePlan(
    val startupPieces: List<Int>,
    val opportunisticTail: Int?,
    val tailPieces: List<Int> = opportunisticTail?.let { listOf(it) } ?: emptyList()
)
fun computeStreamingPiecePlan(
    fileOffset: Long,
    fileSize: Long,
    pieceLength: Long,
    totalPieces: Int
): StreamingPiecePlan {
    if (fileOffset < 0 || fileSize <= 0 || pieceLength <= 0 || totalPieces <= 0) {
        return StreamingPiecePlan(emptyList(), null, emptyList())
    }
    val firstPiece = (fileOffset / pieceLength).toInt()
    val lastPiece = ((fileOffset + fileSize - 1) / pieceLength).toInt()

    if (firstPiece < 0 || firstPiece >= totalPieces || lastPiece < 0 || lastPiece >= totalPieces || firstPiece > lastPiece) {
        return StreamingPiecePlan(emptyList(), null, emptyList())
    }

    val candidates = listOf(firstPiece, firstPiece + 1, firstPiece + 2, firstPiece + 3)
    val boundedStartup = candidates.filter { it <= lastPiece && it < totalPieces }.distinct()
    val tailStart = maxOf(firstPiece, lastPiece - 2)
    val tailCandidates = (tailStart..lastPiece).filter { it !in boundedStartup && it < totalPieces }.distinct()
    val tail = if (lastPiece !in boundedStartup) lastPiece else null

    return StreamingPiecePlan(boundedStartup, tail, tailCandidates)
}

/**
 * HOLD1 (Lane C G6): engine-side HTTP fetch dispatch. Case-insensitive
 * scheme match so every URL the entry gate accepts ([HttpTorrentUrl],
 * likewise case-insensitive) reaches `addTorrent`'s download branch.
 * Path, query and fragment are never touched here — only the scheme
 * comparison ignores case. Pure, JVM-tested.
 */
internal fun isHttpFetchUrl(url: String): Boolean =
    url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("https://", ignoreCase = true)

interface TorrentDeadlineAdapter {
    val isValid: Boolean
    fun setPieceDeadline(index: Int, deadline: Int)
    fun resetPieceDeadline(index: Int)
}

class LibtorrentDeadlineAdapter(
    private val handle: TorrentHandle,
    private val lock: Any = handle
) : TorrentDeadlineAdapter {
    override val isValid: Boolean get() = synchronized(lock) { handle.isValid }
    override fun setPieceDeadline(index: Int, deadline: Int) {
        synchronized(lock) {
            if (handle.isValid) {
                handle.setPieceDeadline(index, deadline)
            }
        }
    }
    override fun resetPieceDeadline(index: Int) {
        synchronized(lock) {
            if (handle.isValid) {
                handle.resetPieceDeadline(index)
            }
        }
    }
}

class TorrentDeadlineRegistry(
    val torrentHash: String,
    private val adapter: TorrentDeadlineAdapter,
    private val timeProvider: () -> Long = { System.currentTimeMillis() }
) {
    constructor(torrentHash: String, handle: TorrentHandle, lock: Any = handle) : this(torrentHash, LibtorrentDeadlineAdapter(handle, lock))

    private val pieceDeadlines = mutableMapOf<Int, MutableMap<String, Long>>()
    private var isDisposed = false

    fun registerDeadline(pieceIndex: Int, ownerId: String, delayMs: Long) {
        synchronized(this) {
            if (isDisposed || !adapter.isValid) return
            val map = pieceDeadlines.getOrPut(pieceIndex) { mutableMapOf() }
            val targetAbsolute = timeProvider() + delayMs
            map[ownerId] = targetAbsolute
            updatePieceDeadlineLocked(pieceIndex, map)
        }
    }

    fun focusPieceWindow(
        ownerId: String,
        startPiece: Int,
        count: Int,
        totalPieces: Int,
        protectedPieces: Set<Int> = emptySet()
    ) {
        synchronized(this) {
            if (isDisposed || !adapter.isValid) return
            val windowEnd = minOf(startPiece + count, totalPieces)
            val iterator = pieceDeadlines.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val piece = entry.key
                if ((piece < startPiece || piece >= windowEnd) && piece !in protectedPieces) {
                    val map = entry.value
                    if (map.remove(ownerId) != null) {
                        if (map.isEmpty()) {
                            iterator.remove()
                            try {
                                adapter.resetPieceDeadline(piece)
                            } catch (_: Exception) {}
                        } else {
                            updatePieceDeadlineLocked(piece, map)
                        }
                    }
                }
            }
        }
    }

    fun unregisterOwner(ownerId: String) {
        synchronized(this) {
            if (isDisposed || !adapter.isValid) return
            val iterator = pieceDeadlines.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val pieceIndex = entry.key
                val map = entry.value
                if (map.remove(ownerId) != null) {
                    if (map.isEmpty()) {
                        iterator.remove()
                        try {
                            adapter.resetPieceDeadline(pieceIndex)
                        } catch (_: Exception) {}
                    } else {
                        updatePieceDeadlineLocked(pieceIndex, map)
                    }
                }
            }
        }
    }

    private fun updatePieceDeadlineLocked(pieceIndex: Int, map: Map<String, Long>) {
        val minTarget = map.values.minOrNull() ?: return
        val remainingMs = (minTarget - timeProvider()).coerceIn(0L, Int.MAX_VALUE.toLong())
        try {
            adapter.setPieceDeadline(pieceIndex, remainingMs.toInt())
        } catch (_: Exception) {}
    }

    fun dispose() {
        synchronized(this) {
            if (isDisposed) return
            isDisposed = true
            pieceDeadlines.keys.forEach { piece ->
                try {
                    if (adapter.isValid) {
                        adapter.resetPieceDeadline(piece)
                    }
                } catch (_: Exception) {}
            }
            pieceDeadlines.clear()
        }
    }
}


class PrebufferLease(
    val sessionId: String,
    val torrentHash: String,
    val fileIndex: Int,
    private val onClose: (PrebufferLease) -> Unit
) : AutoCloseable {
    private val closed = AtomicBoolean(false)
    val isClosed: Boolean get() = closed.get()

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            onClose(this)
        }
    }
}

data class PrebufferResult(
    val ready: Boolean,
    val lease: PrebufferLease?
)

data class PrebufferProgress(
    val downloadRateBytes: Long = 0L,
    val numPeers: Int = 0,
    val numSeeds: Int = 0,
    val piecesReady: Int = 0,
    val totalPieces: Int = 0,
    val progressPercent: Float = 0f,
    val stateDescription: String = ""
)

/**
 * MAX MERGE M7B (tracker merge, upstream 28cbfba3 comparison): default
 * announce targets applied to magnet enrichment and session handles.
 * Upstream's 10 trackers are a strict subset; the two it carries that the
 * local list lacked (`internetwarriors`, `openbts`) are merged in.
 * Only generic public trackers: none run by an index or release site.
 * Top-level (not function-local) so the JVM matrix pins the exact set:
 * 26 entries, no duplicates, all valid `.../announce` URLs.
 */
val TORRENT_DEFAULT_TRACKERS = listOf(
    "udp://exodus.desync.com:6969/announce",
    "udp://open.stealth.si:80/announce",
    "udp://tracker.opentrackr.org:1337/announce",
    "udp://tracker.torrent.eu.org:451/announce",
    "udp://tracker.openbittorrent.com:6969/announce",
    "udp://explodie.org:6969/announce",
    "udp://uploads.gamehub.live:6969/announce",
    "http://tracker.openbittorrent.com:80/announce",
    "udp://opentracker.i2p.rocks:6969/announce",
    "udp://tracker.moeking.me:6969/announce",
    "https://tracker.tamersunion.org:443/announce",
    "udp://tracker.dler.org:6969/announce",
    "udp://open.demonii.com:1337/announce",
    "udp://tracker.coppersurfer.tk:6969/announce",
    "udp://tracker.leechers-paradise.org:6969/announce",
    "udp://movies.zsw.ca:6969/announce",
    "udp://tracker.cyberia.is:6969/announce",
    "udp://retracker.lanta-net.ru:2710/announce",
    "udp://tracker.theoks.net:6969/announce",
    "udp://tracker-udp.gbitt.info:80/announce",
    "http://tracker.renfed.com:80/announce",
    "udp://ttk2.n1ed.com:6969/announce",
    "udp://tracker.altrosky.nl:6969/announce",
    "udp://tracker.bittor.pw:1337/announce",
    "udp://tracker.internetwarriors.net:1337/announce",
    "udp://tracker.openbts.com:6969/announce"
)

class TorrentServerManager(private val context: Context) {
    private val sessionManager by lazy { SessionManager() }
    private var httpServer: TorrentHttpServer? = null
    var activeTorrentHash: String? = null
    var serverPort: Int = 8090
        private set

    private val registries = ConcurrentHashMap<String, TorrentDeadlineRegistry>()
    private val handleLocks = ConcurrentHashMap<String, Any>()
    private val activePrebufferLeases = ConcurrentHashMap<Pair<String, Int>, PrebufferLease>()
    /** Torrents added this session -> last add time, for [removeIdleTorrents]. */
    private val addedAt = ConcurrentHashMap<String, Long>()
    /** The magnet / .torrent url each torrent was added from, to re-add it after removal. */
    private val sources = ConcurrentHashMap<String, String>()
    private val scheduledTtls = ConcurrentHashMap<String, Runnable>()
    private val ttlHandler = Handler(Looper.getMainLooper())
    private val leaseCounter = AtomicLong(0L)

    fun getHandleLock(hash: String): Any = handleLocks.computeIfAbsent(hash.uppercase()) { Any() }

    fun start() {
        if (sessionManager.isRunning) return
        Logger.log("Starting built-in TorrentServerManager...")
        try {
            val settings = SettingsPack()
            // 1. Connectivity & NAT Traversal
            settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.enable_upnp.swigValue(), true)
            settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.enable_natpmp.swigValue(), true)
            settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.enable_lsd.swigValue(), true)
            settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.enable_dht.swigValue(), true)

            // 2. High-Speed Torrent Swarm & Pipelining Limits
            settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.announce_to_all_trackers.swigValue(), true)
            settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.announce_to_all_tiers.swigValue(), true)
            settings.setString(
                org.libtorrent4j.swig.settings_pack.string_types.dht_bootstrap_nodes.swigValue(),
                "router.bittorrent.com:6881,dht.transmissionbt.com:6881,router.utorrent.com:6881,dht.libtorrent.org:25401,dht.aelitis.com:6881,dht.ip2location.io:6881"
            )
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.active_downloads.swigValue(), 10)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.active_seeds.swigValue(), 10)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.active_limit.swigValue(), 50)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.connections_limit.swigValue(), 80)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.unchoke_slots_limit.swigValue(), 32)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.connection_speed.swigValue(), 60)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.torrent_connect_boost.swigValue(), 60)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.max_out_request_queue.swigValue(), 1000)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.max_allowed_in_request_queue.swigValue(), 500)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.max_peerlist_size.swigValue(), 500)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.max_paused_peerlist_size.swigValue(), 200)
            // request_queue_time stays at libtorrent's default (3 s). 1 s (WebTorrent's value)
            // was tried in 4a50318f but never benched cleanly; deep queues are what
            // anacrolix/torrent (TorrServer, 2x our throughput) uses too.
            // Interactive streaming latency tuning (Stremio-class cold startup & seek recovery):
            // prefer TCP over uTP congestion throttling, allow endgame parallel block requests
            // on the playhead piece, and tighten dead-peer/stall timeouts.
            settings.setInteger(
                org.libtorrent4j.swig.settings_pack.int_types.mixed_mode_algorithm.swigValue(),
                org.libtorrent4j.swig.settings_pack.bandwidth_mixed_algo_t.prefer_tcp.swigValue()
            )
            settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.strict_end_game_mode.swigValue(), false)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.request_timeout.swigValue(), 6)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.peer_connect_timeout.swigValue(), 3)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.handshake_timeout.swigValue(), 5)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.piece_timeout.swigValue(), 3)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.utp_connect_timeout.swigValue(), 2000)
            // Window-only streaming makes the torrent "finished" whenever the window is
            // complete; by default libtorrent then drops every seed. Keep them.
            settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.close_redundant_connections.swigValue(), false)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.aio_threads.swigValue(), 4)
            settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.hashing_threads.swigValue(), 2)

            // Disable UDP (uTP) if configured
            val disableUtp = PrefManager.getVal<Boolean>(PrefName.TorrentDisableUtp)
            if (disableUtp) {
                settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.enable_incoming_utp.swigValue(), false)
                settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.enable_outgoing_utp.swigValue(), false)
            } else {
                settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.enable_incoming_utp.swigValue(), true)
                settings.setBoolean(org.libtorrent4j.swig.settings_pack.bool_types.enable_outgoing_utp.swigValue(), true)
            }

            // Strict Encryption Mode
            val encryption = PrefManager.getVal<Boolean>(PrefName.TorrentEncryption)
            if (encryption) {
                settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.in_enc_policy.swigValue(), org.libtorrent4j.swig.settings_pack.enc_policy.pe_forced.swigValue())
                settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.out_enc_policy.swigValue(), org.libtorrent4j.swig.settings_pack.enc_policy.pe_forced.swigValue())
            } else {
                settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.in_enc_policy.swigValue(), org.libtorrent4j.swig.settings_pack.enc_policy.pe_enabled.swigValue())
                settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.out_enc_policy.swigValue(), org.libtorrent4j.swig.settings_pack.enc_policy.pe_enabled.swigValue())
            }

            // WiFi Only
            val wifiOnly = PrefManager.getVal<Boolean>(PrefName.TorrentWifiOnly)
            if (wifiOnly) {
                settings.setString(org.libtorrent4j.swig.settings_pack.string_types.outgoing_interfaces.swigValue(), "wlan0")
            }

            // Download/Upload Limits (KB/s to B/s)
            val downloadSpeedLimit = PrefManager.getVal<Int>(PrefName.TorrentDownloadSpeedLimit)
            if (downloadSpeedLimit > 0) {
                settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.download_rate_limit.swigValue(), downloadSpeedLimit * 1024)
            }
            val uploadSpeedLimit = PrefManager.getVal<Int>(PrefName.TorrentUploadSpeedLimit)
            if (uploadSpeedLimit > 0) {
                settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.upload_rate_limit.swigValue(), uploadSpeedLimit * 1024)
            }

            // Connection Limit
            val maxConnections = PrefManager.getVal<Int>(PrefName.TorrentMaxConnections)
            if (maxConnections > 0) {
                settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.connections_limit.swigValue(), maxConnections)
            }

            // Port configuration
            val customPort = PrefManager.getVal<Int>(PrefName.TorrentPort)
            if (customPort > 0) {
                settings.setString(org.libtorrent4j.swig.settings_pack.string_types.listen_interfaces.swigValue(), "0.0.0.0:$customPort,[::]:$customPort")
            } else {
                settings.setString(org.libtorrent4j.swig.settings_pack.string_types.listen_interfaces.swigValue(), "0.0.0.0:0,[::]:0")
            }

            // Socks5 Proxy config
            if (PrefManager.getVal<Boolean>(PrefName.EnableSocks5Proxy)) {
                val proxyHost = PrefManager.getVal<String>(PrefName.Socks5ProxyHost)
                val proxyPortStr = PrefManager.getVal<String>(PrefName.Socks5ProxyPort)
                val proxyPort = proxyPortStr.toIntOrNull() ?: 1080
                
                settings.setString(org.libtorrent4j.swig.settings_pack.string_types.proxy_hostname.swigValue(), proxyHost)
                settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.proxy_port.swigValue(), proxyPort)
                
                val authEnabled = PrefManager.getVal<Boolean>(PrefName.ProxyAuthEnabled)
                if (authEnabled) {
                    val proxyUsername = PrefManager.getVal<String>(PrefName.Socks5ProxyUsername)
                    val proxyPassword = PrefManager.getVal<String>(PrefName.Socks5ProxyPassword)
                    settings.setString(org.libtorrent4j.swig.settings_pack.string_types.proxy_username.swigValue(), proxyUsername)
                    settings.setString(org.libtorrent4j.swig.settings_pack.string_types.proxy_password.swigValue(), proxyPassword)
                    settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.proxy_type.swigValue(), org.libtorrent4j.swig.settings_pack.proxy_type_t.socks5_pw.swigValue())
                } else {
                    settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.proxy_type.swigValue(), org.libtorrent4j.swig.settings_pack.proxy_type_t.socks5.swigValue())
                }
            } else {
                settings.setInteger(org.libtorrent4j.swig.settings_pack.int_types.proxy_type.swigValue(), org.libtorrent4j.swig.settings_pack.proxy_type_t.none.swigValue())
            }

            // Resume the saved DHT state when there is one; our settings always win.
            val savedState = sessionStateStore.load()
            val params = savedState?.let {
                try {
                    SessionParams(it).also { p -> p.setSettings(settings) }
                } catch (e: Exception) {
                    Logger.log("TorrentServerManager: saved session state unusable, starting clean: ${e.message}")
                    sessionStateStore.discard()
                    null
                }
            } ?: SessionParams(settings)
            sessionManager.start(params)
            sessionManager.startDht()

            serverPort = findFreePort(8090)
            httpServer = TorrentHttpServer(
                serverPort,
                { hash ->
                    try {
                        sessionManager.find(Sha1Hash.parseHex(hash))
                    } catch (e: Exception) {
                        null
                    }
                },
                { hash ->
                    getSavePathForHash(hash)
                },
                { hash ->
                    getDeadlineRegistry(hash)
                },
                { hash ->
                    getHandleLock(hash)
                }
            )
            httpServer?.start()
            TorrentSeekSignal.listener = { hash, index -> httpServer?.releaseBlockedRead(hash, index) }
            Logger.log("TorrentServerManager started. Port: $serverPort")
        } catch (e: Exception) {
            Logger.log("Failed to start TorrentServerManager: ${e.message}")
            e.printStackTrace()
        }
    }

    /**
     * Read-only engine snapshot for the bench rig (torrent/bench). Holds the per-hash
     * handle lock like every other native call here. Returns null when the torrent is gone.
     */
    internal fun benchStatus(hash: String, firstPiece: Int = -1): String? {
        val normalized = hash.uppercase()
        return try {
            val handle = sessionManager.find(Sha1Hash.parseHex(normalized)) ?: return null
            synchronized(getHandleLock(normalized)) {
                if (!handle.isValid) return "valid=false"
                val s = handle.status()
                val first = if (firstPiece >= 0) handle.havePiece(firstPiece).toString() else "na"
                "state=${s.state()} progress=${"%.4f".format(s.progress())} peers=${s.numPeers()} " +
                    "seeds=${s.numSeeds()} listPeers=${s.listPeers()} candidates=${s.connectCandidates()} " +
                    "dlRate=${s.downloadRate()} done=${s.totalDone()} havePieces=${s.pieces()?.count()} " +
                    "firstPiece=$first urlSeeds=${handle.urlSeeds().size} " +
                    "err=${s.errorCode()?.value ?: 0} dhtNodes=${sessionManager.dhtNodes()} " +
                    "firewalled=${sessionManager.isFirewalled}"
            }
        } catch (e: Exception) {
            "statusError=${e.javaClass.simpleName}"
        }
    }

    /**
     * Read-only snapshot of how far the contiguous downloaded run extends in [fileIndex]
     * starting from [fromFileOffsetBytes] (bytes from the start of the file).
     *
     * Holds the per-hash handle lock briefly to read metadata and the piece bitfield;
     * returns null when the session isn't running, the torrent/metadata isn't ready, or
     * inputs are out of range. Call off the main thread.
     */
    fun contiguousDownloadedSpan(
        hash: String,
        fileIndex: Int,
        fromFileOffsetBytes: Long,
    ): FileDownloadSpan? {
        if (fromFileOffsetBytes < 0L) return null
        return withFilePieces(hash, fileIndex) { fileOffset, fileLength, pieceLength, havePiece ->
            val playheadByte = fileOffset + fromFileOffsetBytes.coerceAtMost(fileLength)
            val endByte = TorrentBufferBand.contiguousEndByte(
                fileOffset = fileOffset,
                fileLength = fileLength,
                pieceLength = pieceLength,
                playheadByte = playheadByte,
                havePiece = havePiece,
            ) ?: return@withFilePieces null
            FileDownloadSpan(
                fileOffset = fileOffset,
                fileLength = fileLength,
                contiguousEndByte = endByte,
            )
        }
    }

    /**
     * Read-only estimate of how far ahead of [positionMs] the torrent has downloaded
     * contiguously in [fileIndex], mapped linearly onto [durationMs].
     *
     * Call off the main thread; returns null when the torrent or piece bitfield is unknown.
     */
    fun contiguousBufferedPositionMs(
        hash: String,
        fileIndex: Int,
        positionMs: Long,
        durationMs: Long,
    ): Long? {
        if (positionMs < 0L || durationMs <= 0L) return null
        return withFilePieces(hash, fileIndex) { fileOffset, fileLength, pieceLength, havePiece ->
            TorrentBufferBand.bufferedEndMs(
                fileOffset = fileOffset,
                fileLength = fileLength,
                pieceLength = pieceLength,
                positionMs = positionMs,
                durationMs = durationMs,
                havePiece = havePiece,
            )
        }
    }

    private fun <T> withFilePieces(
        hash: String,
        fileIndex: Int,
        block: (fileOffset: Long, fileLength: Long, pieceLength: Long, havePiece: (Int) -> Boolean) -> T?,
    ): T? {
        if (!sessionManager.isRunning) return null
        val normalized = hash.uppercase()
        return try {
            val handle = sessionManager.find(Sha1Hash.parseHex(normalized)) ?: return null
            synchronized(getHandleLock(normalized)) {
                if (!handle.isValid) return null
                val torrentInfo = handle.torrentFile() ?: return null
                val fileStorage = torrentInfo.files()
                if (fileIndex < 0 || fileIndex >= fileStorage.numFiles()) return null
                val fileOffset = fileStorage.fileOffset(fileIndex)
                val fileLength = fileStorage.fileSize(fileIndex)
                val pieceLength = torrentInfo.pieceLength().toLong()
                val pieces = handle.status().pieces() ?: return null
                val piecesSize = pieces.size()
                if (fileLength <= 0L || pieceLength <= 0L || piecesSize <= 0) return null
                block(fileOffset, fileLength, pieceLength) { p -> p in 0 until piecesSize && pieces.getBit(p) }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun getDeadlineRegistry(hash: String): TorrentDeadlineRegistry? {
        val normalized = hash.uppercase()
        registries[normalized]?.let { return it }
        return try {
            val sha1 = Sha1Hash.parseHex(normalized)
            val handle = sessionManager.find(sha1)
            val lock = getHandleLock(normalized)
            if (handle != null && handle.isValid) {
                val reg = TorrentDeadlineRegistry(normalized, handle, lock)
                registries.putIfAbsent(normalized, reg) ?: reg
            } else null
        } catch (_: Exception) {
            null
        }
    }


    private fun isBatteryLowAndNotCharging(): Boolean {
        if (!PrefManager.getVal<Boolean>(PrefName.TorrentBatterySaving)) return false
        val filter = android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
        val batteryStatus = context.registerReceiver(null, filter) ?: return false

        val status = batteryStatus.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                         status == android.os.BatteryManager.BATTERY_STATUS_FULL

        val level = batteryStatus.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
        val scale = batteryStatus.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, -1)
        val batteryPct = level / scale.toFloat()

        return !isCharging && batteryPct < 0.20f
    }

    fun stop() {
        Logger.log("Stopping built-in TorrentServerManager...")
        TorrentSeekSignal.listener = null
        httpServer?.stop()
        httpServer = null
        registries.values.forEach { it.dispose() }
        registries.clear()
        activePrebufferLeases.values.forEach { it.close() }
        activePrebufferLeases.clear()
        scheduledTtls.values.forEach { ttlHandler.removeCallbacks(it) }
        scheduledTtls.clear()
        if (sessionManager.isRunning) {
            saveSessionState()
            addedAt.keys.toList().forEach { hash ->
                try {
                    sessionManager.find(Sha1Hash.parseHex(hash))?.let { saveResumeDataBlocking(it, hash, 1_000L) }
                } catch (_: Exception) {}
            }
            sessionManager.stop()
        }
    }

    /**
     * Fast-resume files (one per info-hash). Re-adding a kept payload without one makes
     * libtorrent hash every piece on disk first (CHECKING_FILES): 3.4-3.6 s before the
     * first read of a 1.4 GB episode on the owner's phone. A file is used once and
     * deleted on add, so a crash or a payload deleted later never leaves a stale one.
     */
    private val resumeDir by lazy { File(context.filesDir, "torrent/resume") }

    private fun resumeFileFor(infoHash: String) = File(resumeDir, "${infoHash.uppercase()}.fastresume")

    /** Writes [handle]'s resume data, waiting at most [timeoutMs]. Callers are off the main thread. */
    private fun saveResumeDataBlocking(handle: TorrentHandle, infoHash: String, timeoutMs: Long = 1_500L) {
        val norm = infoHash.uppercase()
        try {
            if (!handle.isValid || handle.torrentFile() == null) return
            if (handle.status().totalDone() <= 0L) return
        } catch (_: Exception) { return }
        val latch = java.util.concurrent.CountDownLatch(1)
        val listener = object : AlertListener {
            override fun types(): IntArray = intArrayOf(
                org.libtorrent4j.alerts.AlertType.SAVE_RESUME_DATA.swig(),
                org.libtorrent4j.alerts.AlertType.SAVE_RESUME_DATA_FAILED.swig(),
            )
            override fun alert(alert: org.libtorrent4j.alerts.Alert<*>) {
                val torrentAlert = alert as? org.libtorrent4j.alerts.TorrentAlert<*> ?: return
                val hash = try { torrentAlert.handle().infoHash().toHex() } catch (_: Exception) { return }
                if (!hash.equals(norm, ignoreCase = true)) return
                if (alert is org.libtorrent4j.alerts.SaveResumeDataAlert) {
                    try {
                        val bytes = AddTorrentParams.writeResumeDataBuf(alert.params())
                        resumeDir.mkdirs()
                        val tmp = File(resumeDir, "$norm.fastresume.tmp")
                        tmp.writeBytes(bytes)
                        if (!tmp.renameTo(resumeFileFor(norm))) tmp.delete()
                    } catch (e: Throwable) {
                        Logger.log("TorrentServerManager: writing resume data failed: ${e.message}")
                    }
                }
                latch.countDown()
            }
        }
        sessionManager.addListener(listener)
        try {
            synchronized(getHandleLock(norm)) { if (handle.isValid) handle.saveResumeData() else return }
            latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
        } finally {
            sessionManager.removeListener(listener)
        }
    }

    /** The resume file for [infoHash] if its payload is still on disk; deleted either way. */
    /** Bench builds only: false ignores resume files (A/B of the hash check). */
    @Volatile
    internal var benchUseResume = true

    private fun takeResumeFile(infoHash: String, saveDir: File): File? {
        val file = resumeFileFor(infoHash)
        if (!benchUseResume) {
            file.delete()
            return null
        }
        if (!file.isFile) return null
        val payloadPresent = saveDir.walkTopDown().any { it.isFile && it.length() > 0 }
        if (!payloadPresent) {
            file.delete()
            return null
        }
        // Read into a temp copy: libtorrent reads it during download(); the original goes now.
        val copy = File(resumeDir, "${infoHash.uppercase()}.fastresume.using")
        return try {
            file.copyTo(copy, overwrite = true)
            file.delete()
            copy
        } catch (_: Exception) {
            file.delete()
            null
        }
    }

    private val metadataCache by lazy {
        TorrentMetadataCache(java.io.File(context.filesDir, "torrent/meta"))
    }

    private val sessionStateStore by lazy {
        SessionStateStore(java.io.File(context.filesDir, "torrent/session.state"))
    }

    /** Persist the DHT state; cheap (a few KB), so it also runs after each metadata fetch. */
    private fun saveSessionState() {
        try {
            if (sessionManager.isRunning) sessionStateStore.save(sessionManager.saveState())
        } catch (e: Exception) {
            Logger.log("TorrentServerManager: saving session state failed: ${e.message}")
        }
    }

    fun isRunning(): Boolean {
        return sessionManager.isRunning
    }

    fun isAvailable(andEnabled: Boolean = true): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 28) return false
        return if (andEnabled) {
            PrefManager.getVal(PrefName.TorrentEnabled)
        } else {
            true
        }
    }

    private fun buildEnrichedMagnetUri(rawMagnet: String, trackers: List<String>): String {
        val existingTrackers = Regex("""[&?]tr=([^&]+)""").findAll(rawMagnet).map {
            try { java.net.URLDecoder.decode(it.groupValues[1], "UTF-8") } catch (_: Exception) { it.groupValues[1] }
        }.toSet()
        val builder = StringBuilder(rawMagnet)
        trackers.forEach { trk ->
            if (trk !in existingTrackers) {
                val encoded = try { java.net.URLEncoder.encode(trk, "UTF-8") } catch (_: Exception) { trk }
                builder.append("&tr=").append(encoded)
            }
        }
        return builder.toString()
    }

    fun addTorrent(
        url: String,
        title: String,
        poster: String = "",
        data: String = "",
        save: Boolean = false
    ): Torrent {
        if (isBatteryLowAndNotCharging()) {
            throw Exception("Battery low and not charging")
        }
        start() // Ensure running

        var claimToken: CacheClaimToken? = null
        var claimCommitted = false
        var handle: TorrentHandle? = null


        try {
            // ---- Phase 1 (no lifecycle lock): resolve info-hash / fetch metadata ----
            var resolvedHash: String? = null
            var resolvedTorrentInfo: TorrentInfo? = null
            when {
                url.startsWith("magnet:") -> {
                    resolvedHash = parseMagnetHash(url)
                    // Played before: use the saved metadata and skip the fetch from peers.
                    val cachedHash = resolvedHash
                    if (cachedHash != null) {
                        metadataCache.load(cachedHash)?.let { bytes ->
                            val ti = try { TorrentInfo(bytes) } catch (_: Throwable) { null }
                            if (ti != null && ti.infoHash().toHex().equals(cachedHash, ignoreCase = true)) {
                                resolvedTorrentInfo = ti
                            } else {
                                metadataCache.discard(cachedHash)
                            }
                        }
                    }
                }
                // HOLD1: case-insensitive dispatch ([isHttpFetchUrl]) so
                // every URL the G6 entry gate accepts reaches this branch.
                isHttpFetchUrl(url) -> {
                    val fetched = downloadTorrentFile(url)
                    if (fetched != null) {
                        try {
                            resolvedTorrentInfo = TorrentInfo(fetched)
                            resolvedHash = resolvedTorrentInfo.infoHash().toHex()
                        } finally {
                            // HOLD1: parsed metadata lives in memory from
                            // here (libtorrent bdecodes at construction);
                            // the transfer temp is removed on every path —
                            // success, parse failure, or exception.
                            runCatching { fetched.delete() }
                        }
                    }
                }
                else -> {
                    val file = File(url)
                    if (file.exists()) {
                        resolvedTorrentInfo = TorrentInfo(file)
                        resolvedHash = resolvedTorrentInfo.infoHash().toHex()
                    }
                }
            }
            if (resolvedHash == null) {
                throw Exception("Failed to resolve torrent metadata: $url")
            }
            val infoHash = normalizeInfoHash(resolvedHash)

            // ---- Phase 2: per-hash LIFECYCLE CRITICAL SECTION (CP1v9-01/02) ----
            // Covers the entire handle-generation decision atomically against same-hash removal:
            // durable claim -> find/create handle -> download -> obtain generation owner ->
            // promote. Same-hash removeTorrent waits here; other hashes are independent.
            return synchronized(sessionOwnerRegistry.lifecycleLockFor(infoHash)) {
                claimToken = beginCacheClaim(infoHash)
                val saveDir = payloadDirFor(infoHash)
                val sha1 = Sha1Hash.parseHex(infoHash)

                if (resolvedTorrentInfo != null) {
                    val ti = resolvedTorrentInfo
                    handle = sessionManager.find(sha1)?.takeIf { it.isValid }
                    if (handle == null) {
                        // Files stay at DEFAULT: a file at IGNORE has its data written to the
                        // part file, which the relay cannot read. Pieces decide what downloads.
                        val p = Priority.array(Priority.DEFAULT, ti.numFiles())
                        val resume = takeResumeFile(infoHash, saveDir)
                        try {
                            sessionManager.download(ti, saveDir, resume, p, null, TorrentFlags.AUTO_MANAGED)
                        } finally {
                            resume?.delete()
                        }
                        handle = sessionManager.find(sha1)
                        handle?.let { ignoreAllPieces(it, getHandleLock(infoHash)) }
                    }
                    // A torrent already in the session is not passed to download() again:
                    // libtorrent4j then re-applies the file priorities, which sets every
                    // piece back to DEFAULT and turns the stream window into a download of
                    // the whole batch (next episode of a batch, replays, re-picks).
                } else {
                    handle = sessionManager.find(sha1)
                    val createdHere = handle == null
                    if (handle == null) {
                        val enrichedUrl = buildEnrichedMagnetUri(url, TORRENT_DEFAULT_TRACKERS)
                        sessionManager.download(enrichedUrl, saveDir, TorrentFlags.AUTO_MANAGED)
                        handle = sessionManager.find(sha1)
                    }

                    // Metadata wait (<=20 s) INSIDE the lifecycle section by design: a concurrent
                    // same-hash removal must not invalidate the handle being established.
                    var waitTime = 0
                    while ((handle == null || handle?.torrentFile() == null) && waitTime < 400) {
                        Thread.sleep(50)
                        handle = sessionManager.find(sha1)
                        val polled = handle
                        // Every 5 s, not every 0.75 s: trackers throttle rapid re-announces.
                        if (polled != null && waitTime > 0 && waitTime % 100 == 0) {
                            try { polled.forceReannounce() } catch (_: Exception) {}
                        }
                        waitTime++
                    }
                    // A new magnet would download every file rarest-first as soon as the
                    // metadata lands, filling peers' queues before the player's first read.
                    // Start with no piece wanted; the relay/prebuffer raise what they need.
                    // Only for handles created here: re-adding a torrent that is streaming
                    // (next-episode prebuffer) must not reset the live window.
                    val fresh = handle
                    if (createdHere && fresh != null && fresh.torrentFile() != null &&
                        infoHash !in (httpServer?.busyHashes() ?: emptySet())
                    ) {
                        ignoreAllPieces(fresh, getHandleLock(infoHash))
                    }
                }

                val liveHandle = handle ?: throw Exception("Failed to add torrent: $url")
                addedAt[infoHash] = System.currentTimeMillis()
                if (url.startsWith("magnet:") || isHttpFetchUrl(url)) sources[infoHash] = url

                // Bind to the LIVE GENERATION owner (get-or-create; overlapping successful adds
                // converge onto the same identity — CP1v7-02).
                val liveOwnerId = sessionOwnerRegistry.getOrCreateLiveOwner(infoHash)
                var promoted = false
                claimToken?.let {
                    promoted = kotlinx.coroutines.runBlocking {
                        TorrentCacheManager.getInstance(context).promoteClaimToLiveOwner(it, liveOwnerId)
                    }
                    if (!promoted) {
                        // Provisional owner stays committed; removal releases it later (CP1v8).
                        sessionOwnerRegistry.registerFallback(infoHash, it.ownerId)
                        Logger.log("addTorrent: live-owner promotion failed; provisional owner retained for $infoHash")
                    }
                    claimCommitted = true
                }

                liveHandle.resume()
                // Save the metadata for the next play of this release (magnets only; a cached
                // or fetched .torrent is already on hand), and keep the magnet's own trackers,
                // which a cached .torrent may not list.
                if (url.startsWith("magnet:")) {
                    TorrentMetadataCache.magnetTrackers(url).forEach { trk ->
                        try { liveHandle.addTracker(AnnounceEntry(trk)) } catch (_: Exception) {}
                    }
                    if (metadataCache.load(infoHash) == null) {
                        try {
                            val span = liveHandle.torrentFile()?.swig()?.get_info_section()
                            val n = span?.size()?.toInt() ?: 0
                            if (span != null && n in 1..TorrentMetadataCache.MAX_BYTES.toInt()) {
                                val info = ByteArray(n) { span.at(it.toLong()) }
                                metadataCache.save(infoHash, TorrentMetadataCache.wrapInfoSection(info))
                            }
                        } catch (_: Throwable) {}
                    }
                }
                if (resolvedTorrentInfo != null) {
                    TORRENT_DEFAULT_TRACKERS.forEach { trk ->
                        try { liveHandle.addTracker(AnnounceEntry(trk)) } catch (_: Exception) {}
                    }
                }
                if (liveHandle.status().numPeers() == 0) {
                    try { liveHandle.forceReannounce() } catch (_: Exception) {}
                }

                val finalInfoHash = liveHandle.infoHash().toHex()
                val name = liveHandle.getName() ?: title
                val size = liveHandle.torrentFile()?.totalSize() ?: 0L
                val fileStats = liveHandle.torrentFile()?.files()?.let { fs ->
                    List(fs.numFiles()) { i ->
                        FileStat(id = i, path = fs.filePath(i), length = fs.fileSize(i))
                    }
                } ?: emptyList()

                val quota = PrefManager.getVal<Long>(PrefName.TorrentRetainedCacheQuota)
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        saveSessionState()
                        TorrentCacheManager.getInstance(context).evictIfNeeded(quota)
                    } catch (e: Exception) {
                        Logger.log("TorrentServerManager: Cache eviction error: ${e.message}")
                    }
                }

                Torrent(
                    title = title,
                    name = name,
                    hash = finalInfoHash,
                    torrent_size = size,
                    file_stats = fileStats
                )
            }
        } catch (t: Throwable) {
            // Scoped transaction (CP1v4-01): roll back on EVERY exceptional exit after the claim
            // begins — including download/TorrentInfo/payloadDirFor/lifecycle-section throws.
            if (!claimCommitted) {
                val token = claimToken
                if (token != null && !abortCacheClaim(token)) {
                    t.addSuppressed(
                        CachePersistenceException("cache claim rollback incomplete for ${token.hash}")
                    )
                }
            }
            throw t
        }
    }

    fun prebufferTorrent(
        url: String,
        fileIndex: Int,
        title: String = ""
    ) {
        if (!isAvailable()) return
        // The picker starts a prebuffer on selection and the player starts one on open;
        // the second call for the same file while the first runs is dropped.
        val key = "${url.trim()}#$fileIndex"
        if (!prebuffersInFlight.add(key)) {
            Logger.log("TorrentServerManager: prebuffer already running for index $fileIndex")
            return
        }
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                start()
                val currentTorrent = addTorrent(url, title, "", "", false)
                val hash = currentTorrent.hash ?: return@launch
                activeTorrentHash = hash
                prebufferWithResult(hash, fileIndex)
            } catch (e: Exception) {
                Logger.log("TorrentServerManager: Background prebuffer failed: ${e.message}")
            } finally {
                prebuffersInFlight.remove(key)
            }
        }
    }

    private val prebuffersInFlight: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    fun prebufferWithResult(
        torrentHash: String,
        fileIndex: Int,
        onProgress: ((PrebufferProgress) -> Boolean)? = null
    ): PrebufferResult {
        var lease: PrebufferLease? = null
        var transferredToResult = false

        try {
            val normHash = torrentHash.uppercase()
            val sha1 = Sha1Hash.parseHex(normHash)
            val lock = getHandleLock(normHash)
            var handle = sessionManager.find(sha1) ?: return PrebufferResult(false, null)

            var waitTime = 0
            while (waitTime < 1200) {
                if (!sessionManager.isRunning) return PrebufferResult(false, null)
                val isValidAndHasMeta = synchronized(lock) { handle.isValid && handle.torrentFile() != null }
                if (isValidAndHasMeta) break

                if (onProgress != null && waitTime % 4 == 0) {
                    val status = try { synchronized(lock) { if (handle.isValid) handle.status() else null } } catch (_: Throwable) { null }
                    val shouldContinue = onProgress(
                        PrebufferProgress(
                            downloadRateBytes = status?.downloadPayloadRate()?.toLong() ?: 0L,
                            numPeers = status?.numPeers() ?: 0,
                            numSeeds = status?.numSeeds() ?: 0,
                            piecesReady = 0,
                            totalPieces = 1,
                            progressPercent = 0f,
                            stateDescription = "Fetching torrent metadata…"
                        )
                    )
                    if (!shouldContinue) return PrebufferResult(false, null)
                }
                Thread.sleep(25)
                handle = sessionManager.find(sha1) ?: return PrebufferResult(false, null)
                waitTime++
            }

            val torrentInfo = synchronized(lock) { if (handle.isValid) handle.torrentFile() else null } ?: return PrebufferResult(false, null)
            val fileStorage = torrentInfo.files()
            if (fileIndex < 0 || fileIndex >= fileStorage.numFiles()) return PrebufferResult(false, null)

            val registry = getDeadlineRegistry(normHash) ?: TorrentDeadlineRegistry(normHash, handle, lock).also { registries[normHash] = it }
            val fileOffset = fileStorage.fileOffset(fileIndex)
            val fileSize = fileStorage.fileSize(fileIndex)
            val pieceLength = torrentInfo.pieceLength().toLong()
            val totalPieces = torrentInfo.numPieces()

            run {
                val ff = (fileOffset / pieceLength).toInt()
                val fl = ((fileOffset + fileSize - 1) / pieceLength).toInt()
                try { synchronized(lock) { if (handle.isValid) ensureFileStreamable(handle, fileIndex, ff, fl) } } catch (_: Exception) {}
            }
            // Window-only, like the relay: no file-level priority here. The whole file at
            // TOP made every piece compete with the head pieces below, and prioritizeFiles
            // resets all piece priorities, which wiped a live stream's window when the next
            // episode of the same torrent was prebuffered. New torrents start all-IGNORE
            // (addTorrent); only the startup and tail pieces are raised here.

            val plan = computeStreamingPiecePlan(fileOffset, fileSize, pieceLength, totalPieces)
            if (plan.startupPieces.isEmpty()) return PrebufferResult(false, null)

            val sessionId = "prebuffer_${normHash}_${fileIndex}_${leaseCounter.incrementAndGet()}"
            val key = Pair(normHash, fileIndex)

            val existing = activePrebufferLeases[key]
            existing?.close()

            val createdLease = PrebufferLease(sessionId, normHash, fileIndex) { closedLease ->
                registry.unregisterOwner(closedLease.sessionId)
                activePrebufferLeases.remove(key, closedLease)
                cancelTtl(closedLease.sessionId)
            }
            lease = createdLease
            activePrebufferLeases[key] = createdLease

            val ttlRunnable = Runnable { createdLease.close() }
            scheduledTtls[sessionId] = ttlRunnable
            ttlHandler.postDelayed(ttlRunnable, 30_000L)

            // Prioritize head pieces
            val firstPiece = plan.startupPieces.first()
            try { synchronized(lock) { if (handle.isValid) handle.piecePriority(firstPiece, Priority.TOP_PRIORITY) } } catch (_: Exception) {}
            registry.registerDeadline(firstPiece, sessionId, 0L)

            plan.startupPieces.drop(1).forEachIndexed { idx, piece ->
                val prio = if (idx < 3) Priority.TOP_PRIORITY else Priority.SIX
                try { synchronized(lock) { if (handle.isValid) handle.piecePriority(piece, prio) } } catch (_: Exception) {}
                registry.registerDeadline(piece, sessionId, (150L + idx * 100L))
            }

            // Prioritize tail pieces (critical for MKV Cues and MP4 Moov container index)
            val tailRunway = if (plan.tailPieces.isNotEmpty()) plan.tailPieces else plan.opportunisticTail?.let { listOf(it) } ?: emptyList()
            tailRunway.forEachIndexed { idx, tailPiece ->
                try { synchronized(lock) { if (handle.isValid) handle.piecePriority(tailPiece, Priority.TOP_PRIORITY) } } catch (_: Exception) {}
                registry.registerDeadline(tailPiece, sessionId, (50L + idx * 100L))
            }

            // Fast start: wait up to 15s for the first requested piece (25ms poll for snappy handoff)
            var waitCount = 0
            while (waitCount < 600) {
                if (!sessionManager.isRunning) break
                val isFirstPieceReady = synchronized(lock) { if (handle.isValid) handle.havePiece(firstPiece) else false }

                if (onProgress != null && (isFirstPieceReady || waitCount % 4 == 0)) {
                    val status = try { synchronized(lock) { if (handle.isValid) handle.status() else null } } catch (_: Throwable) { null }
                    val dlRate = status?.downloadPayloadRate()?.toLong() ?: 0L
                    val peers = status?.numPeers() ?: 0
                    val seeds = status?.numSeeds() ?: 0

                    val shouldContinue = onProgress(
                        PrebufferProgress(
                            downloadRateBytes = dlRate,
                            numPeers = peers,
                            numSeeds = seeds,
                            piecesReady = if (isFirstPieceReady) 1 else 0,
                            totalPieces = 1,
                            progressPercent = if (isFirstPieceReady) 1f else 0f,
                            stateDescription = if (isFirstPieceReady) "Ready to play!" else "Buffering stream ($peers peers)…"
                        )
                    )
                    if (!shouldContinue) {
                        return PrebufferResult(false, null)
                    }
                }

                if (isFirstPieceReady) {
                    transferredToResult = true
                    return PrebufferResult(true, createdLease)
                }
                Thread.sleep(25)
                waitCount++
            }

            val success = synchronized(lock) { if (handle.isValid) handle.havePiece(firstPiece) else false }
            if (success) {
                transferredToResult = true
                return PrebufferResult(true, createdLease)
            }
            return PrebufferResult(false, null)
        } catch (e: Exception) {
            return PrebufferResult(false, null)
        } finally {
            if (!transferredToResult) {
                lease?.close()
            }
        }
    }

    fun adoptPrebufferLease(torrentHash: String, fileIndex: Int): PrebufferLease? {
        val key = Pair(torrentHash.uppercase(), fileIndex)
        val lease = activePrebufferLeases.remove(key)
        if (lease != null && !lease.isClosed) {
            cancelTtl(lease.sessionId)
            return lease
        }
        return null
    }

    private fun cancelTtl(sessionId: String) {
        val runnable = scheduledTtls.remove(sessionId)
        if (runnable != null) {
            ttlHandler.removeCallbacks(runnable)
        }
    }

    fun getLink(torrent: Torrent, fileIndex: Int): String {
        return "http://127.0.0.1:$serverPort/stream?hash=${torrent.hash}&index=$fileIndex"
    }

    fun getLink(torrentHash: String, fileIndex: Int): String {
        return "http://127.0.0.1:$serverPort/stream?hash=$torrentHash&index=$fileIndex"
    }

    /** Where [hash] was added from this session, else a bare magnet (metadata comes from the cache). */
    fun sourceFor(hash: String): String =
        sources[hash.uppercase()] ?: "magnet:?xt=urn:btih:${hash.uppercase()}"

    /**
     * Hook returning torrent hashes currently waiting in the download queue, so
     * [removeIdleTorrents] never removes a torrent whose download hasn't opened its relay stream yet.
     */
    internal var queuedDownloadHashesProvider: () -> Set<String> = {
        val singleton = ani.dantotsu.download.anime.AnimeServiceDataSingleton
        buildSet {
            singleton.downloadQueue.forEach { task ->
                TorrentLinks.extractHash(task.video.file.url)?.let(::add)
            }
            singleton.currentTasks.forEach { task ->
                TorrentLinks.extractHash(task.video.file.url)?.let(::add)
            }
        }
    }

    /**
     * Removes the torrents nothing uses: no relay request (player or download), no
     * queued download, no prebuffer lease, and not added in the last [graceMs].
     * Called after the player closes, so watched torrents don't keep downloading and
     * uploading in the background service. Their data stays in the retained cache.
     */
    fun removeIdleTorrents(graceMs: Long = 20_000L) {
        if (!sessionManager.isRunning) return
        val busy = (httpServer?.busyHashes() ?: emptySet()) +
            activePrebufferLeases.keys.map { it.first } +
            queuedDownloadHashesProvider()
        val now = System.currentTimeMillis()
        addedAt.entries.toList().forEach { (hash, at) ->
            if (hash in busy || now - at < graceMs) return@forEach
            try {
                removeTorrent(hash)
                addedAt.remove(hash, at)
                if (activeTorrentHash.equals(hash, ignoreCase = true)) activeTorrentHash = null
                Logger.log("TorrentServerManager: removed idle torrent ${hash.take(8)}")
            } catch (e: Exception) {
                Logger.log("TorrentServerManager: removing idle torrent failed: ${e.message}")
            }
        }
    }

    fun removeTorrent(torrentHash: String) {
        val normHash = torrentHash.uppercase()

        // CP1v9-01/02 + CP1v10-01: per-hash LIFECYCLE CRITICAL SECTION — the synchronous
        // handle-generation transition is atomic relative to addTorrent's find/create → promote
        // section. ORDER MATTERS: everything that can throw runs FIRST; the destructive registry
        // capture commits ONLY AFTER the old handle transition succeeded, so a failed removal
        // keeps its generation registered and can be retried. The later cache-owner release stays
        // asynchronous (generation ids are unique).
        synchronized(sessionOwnerRegistry.lifecycleLockFor(normHash)) {

            // 1. Synchronous cleanup that may throw (registry state untouched on failure).
            registries.remove(normHash)?.dispose()
            activePrebufferLeases.entries.removeIf { entry ->
                if (entry.key.first == normHash) {
                    entry.value.close()
                    true
                } else false
            }

            // 2. Remove the corresponding libtorrent handle (may throw — still retriable).
            val sha1 = Sha1Hash.parseHex(normHash)
            val handle = sessionManager.find(sha1)
            if (handle != null && handle.isValid) {
                // The payload stays in the retained cache: keep its piece state so the next
                // add skips the full hash check.
                saveResumeDataBlocking(handle, normHash)
                sessionManager.remove(handle)
            }

            // 3. COMMIT the generation transition: capture-and-remove the live owner only after
            //    the handle transition succeeded. A same-hash add cannot enter between this and
            //    the handle removal because the lifecycle lock is still held.
            val ownersToRelease = sessionOwnerRegistry.captureForRemoval(normHash)

            // 4. Delayed async release of ONLY the captured generation ids.
            if (ownersToRelease.isNotEmpty()) {
                val cacheManager = TorrentCacheManager.getInstance(context)
                val quota = PrefManager.getVal<Long>(PrefName.TorrentRetainedCacheQuota)
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        ownersToRelease.forEach { ownerId ->
                            cacheManager.releaseLease(normHash, ownerId, keepRetained = true)
                        }
                        cacheManager.evictIfNeeded(quota)
                    } catch (e: Exception) {
                        Logger.log("TorrentServerManager: Cache lease release error: ${e.message}")
                    }
                }
            }
        }
    }

    fun getActiveTorrentHashes(): Set<String> {
        val hashes = mutableSetOf<String>()
        try {
            activeTorrentHash?.let { hashes.add(it.uppercase()) }
            registries.keys().toList().forEach { hashes.add(it.uppercase()) }
            activePrebufferLeases.keys().toList().forEach { hashes.add(it.first.uppercase()) }
        } catch (_: Exception) {}
        return hashes
    }

    private fun getTorrentCacheDir(): File {
        val dir = File(context.cacheDir, "torrent_cache")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * Begin a scoped cache claim (CP1v3-01). The token captures the exact prior metadata state;
     * on ANY failure path call [abortCacheClaim] to restore it, on success call
     * [commitCacheClaim]. Throws when the durable claim cannot be persisted — callers must abort
     * the download, otherwise new-layout data could escape quota/accounting forever.
     */
    /**
     * Live-owner lifecycle registry (CP1v8-01): generation-specific owners with get-or-create
     * semantics; removal captures-and-removes atomically so a delayed async release can never
     * strip ownership from a newer same-hash torrent generation.
     */
    private val sessionOwnerRegistry = TorrentSessionOwnerRegistry()

    private fun beginCacheClaim(rawHash: String): CacheClaimToken {
        val hash = normalizeInfoHash(rawHash)
        // Unique identity per live add attempt; never reused across attempts.
        val ownerId = "session_${hash}_" + java.util.UUID.randomUUID().toString().substring(0, 8)
        return try {
            kotlinx.coroutines.runBlocking {
                TorrentCacheManager.getInstance(context).beginClaim(hash, ownerId)
            }
        } catch (e: Exception) {
            Logger.log("beginCacheClaim failed for $rawHash: ${e.message}")
            throw Exception("Torrent storage unavailable: ${e.message}")
        }
    }


    /** @return true when the rollback durably completed; false ⇒ recovery pass still required. */
    private fun abortCacheClaim(token: CacheClaimToken): Boolean {
        return try {
            kotlinx.coroutines.runBlocking {
                TorrentCacheManager.getInstance(context).abortClaim(token)
            }
        } catch (e: Exception) {
            Logger.log("abortCacheClaim failed for ${token.hash}: ${e.message}")
            false
        }
    }

    private fun commitCacheClaim(token: CacheClaimToken) {
        try {
            kotlinx.coroutines.runBlocking {
                TorrentCacheManager.getInstance(context).commitClaim(token)
            }
        } catch (e: Exception) {
            Logger.log("commitCacheClaim failed for ${token.hash}: ${e.message}")
        }
    }

    /**
     * Canonical per-torrent payload directory (REPO_REVIEW §3.0 ownership model).
     * Each torrent downloads into `<torrent_cache>/<infoHash>` so metadata paths are authoritative.
     */
    fun payloadDirFor(infoHash: String): File {
        val norm = normalizeInfoHash(infoHash)
        val dir = File(getTorrentCacheDir(), norm)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    /**
     * Save-path resolution for the streaming HTTP server (CP1-06).
     *
     * Every torrent added by this manager downloads into its owned per-hash directory, so the
     * handle's save path is ALWAYS `torrent_cache/<infoHash>` — we resolve exactly that and never
     * guess an alternative. Legacy shared-root bytes from before the ownership fix are preserved
     * on disk but are NOT reused/streamed automatically (no session restore mechanism exists, so
     * no live handle can still point at the legacy root).
     */
    private fun getSavePathForHash(hash: String): String {
        return payloadDirFor(hash).absolutePath
    }

    private fun findFreePort(startPort: Int): Int {
        var port = startPort
        while (port < 65535) {
            try {
                java.net.ServerSocket(port).use {
                    return port
                }
            } catch (e: java.io.IOException) {
                port++
            }
        }
        return startPort
    }

    private fun base32ToHex(base32: String): String {
        val base32Chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val clean = base32.uppercase().trim()
        var bits = 0L
        var bitCount = 0
        val bytes = ArrayList<Byte>()
        for (c in clean) {
            val valIndex = base32Chars.indexOf(c)
            if (valIndex == -1) continue
            bits = (bits shl 5) or valIndex.toLong()
            bitCount += 5
            if (bitCount >= 8) {
                bitCount -= 8
                bytes.add(((bits shr bitCount) and 0xFF).toByte())
            }
        }
        return bytes.joinToString("") { "%02X".format(it) }
    }

    fun parseMagnetHash(url: String): String {
        val decoded = try { java.net.URLDecoder.decode(url, "UTF-8") } catch (_: Exception) { url }
        val xtIndex = decoded.indexOf("xt=urn:btih:", ignoreCase = true)
        if (xtIndex != -1) {
            var hash = decoded.substring(xtIndex + 12)
            val ampersandIndex = hash.indexOf("&")
            if (ampersandIndex != -1) {
                hash = hash.substring(0, ampersandIndex)
            }
            hash = hash.trim().uppercase()
            if (hash.length == 32) {
                return base32ToHex(hash)
            }
            return hash
        }
        val btmhIndex = decoded.indexOf("xt=urn:btmh:", ignoreCase = true)
        if (btmhIndex != -1) {
            var hash = decoded.substring(btmhIndex + 12)
            val ampersandIndex = hash.indexOf("&")
            if (ampersandIndex != -1) {
                hash = hash.substring(0, ampersandIndex)
            }
            return hash.trim().uppercase()
        }
        val clean = decoded.trim().uppercase()
        if (clean.length == 40 && clean.all { it in "0123456789ABCDEF" }) {
            return clean
        }
        if (clean.length == 32 && clean.all { it in "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567" }) {
            return base32ToHex(clean)
        }
        throw IllegalArgumentException("Invalid magnet link: $url")
    }

    private fun downloadTorrentFile(url: String): File? {
        // HOLD1: the transfer temp is owned by this function until return —
        // [owned] tracks the not-yet-transferred file so every failure path
        // (over-cap, mid-stream throw, unsuccessful status) deletes it.
        var owned: File? = null
        try {
            val client = runCatching {
                Injekt.get<eu.kanade.tachiyomi.network.NetworkHelper>().client
            }.getOrElse { okhttp3.OkHttpClient() }
            val request = okhttp3.Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body ?: return null
                val tmp = File.createTempFile("http_", ".torrent", context.cacheDir)
                owned = tmp
                body.byteStream().use { input ->
                    tmp.outputStream().use { output ->
                        // HOLD1: bounded BEFORE memory — over-cap bodies are
                        // refused without ever materializing the full
                        // response (`body.bytes()` loaded it unbounded).
                        // Same cap as M7A content-URI staging.
                        copyBounded(
                            input, output,
                            ManualTorrentEntry.MAX_TORRENT_FILE_BYTES.toLong()
                        ) ?: run {
                            runCatching { tmp.delete() }
                            owned = null
                            return null
                        }
                    }
                }
                owned = null // ownership transfers to the caller with `tmp`
                return tmp
            }
        } catch (e: Exception) {
            runCatching { owned?.delete() }
            e.printStackTrace()
        }
        return null
    }
}
