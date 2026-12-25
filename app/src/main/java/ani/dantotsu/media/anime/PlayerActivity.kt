package ani.dantotsu.media.anime

import android.annotation.SuppressLint
import android.app.Dialog
import android.app.PendingIntent
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Animatable
import android.graphics.drawable.Icon
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings.System
import android.text.TextUtils
import android.util.AttributeSet
import android.util.Rational
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.toPx
import ani.dantotsu.media.anime.player.PlayerSidePanel
import ani.dantotsu.media.anime.player.PortraitEpisodeAdapter
import ani.dantotsu.media.anime.player.PortraitLanguageAdapter
import ani.dantotsu.media.anime.player.PortraitTrackItem
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.TimeBar
import ani.dantotsu.Mapper
import ani.dantotsu.defaultHeaders
import ani.dantotsu.animethemes.ThemeDownloads
import ani.dantotsu.animethemes.ThemeFavourites
import ani.dantotsu.animethemes.ThemeFileKind
import ani.dantotsu.animethemes.ThemeQueue
import ani.dantotsu.animethemes.ThemeRadioSession
import ani.dantotsu.animethemes.ThemeReach
import ani.dantotsu.animethemes.ThemeReachResult
import ani.dantotsu.animethemes.ThemeTrack
import ani.dantotsu.media.anime.player.PlaybackRequest
import ani.dantotsu.media.anime.player.PlaybackSourceClass
import kotlinx.serialization.builtins.ListSerializer
import ani.dantotsu.NoPaddingArrayAdapter
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.connections.discord.rpc.DiscordPresenceThrottle
import ani.dantotsu.connections.subtitles.OpenSubRestItem
import ani.dantotsu.connections.subtitles.OpenSubtitlesRestApi
import ani.dantotsu.connections.subtitles.StremioSub
import ani.dantotsu.connections.subtitles.StremioSubtitles
import ani.dantotsu.connections.subtitles.SubSourceSub
import ani.dantotsu.connections.subtitles.SubSourceSubtitles
import ani.dantotsu.connections.subtitles.WyzieSub
import ani.dantotsu.connections.subtitles.WyzieSubtitles
import ani.dantotsu.databinding.ActivityPlayerBinding
import ani.dantotsu.hideSystemBars
import ani.dantotsu.isOnline
import ani.dantotsu.media.EpisodeMapper
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.SourcePicker
import ani.dantotsu.media.continueListWith
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.torrent.TorrentRelayLink
import ani.dantotsu.media.anime.player.CastScreenView
import ani.dantotsu.media.anime.player.PlayerManager
import ani.dantotsu.media.anime.player.VideoPlayerView
import ani.dantotsu.media.anime.player.EpisodeResumeKeys
import ani.dantotsu.media.anime.player.EpisodePlaybackSession
import ani.dantotsu.media.anime.player.PlayerDisplayFormat
import ani.dantotsu.media.anime.player.PlaybackSpeedSelection
import ani.dantotsu.media.anime.player.ErrorCategory
import ani.dantotsu.media.anime.player.PlaybackError
import ani.dantotsu.media.anime.player.PlaybackListener
import ani.dantotsu.media.anime.player.PlaybackState
import ani.dantotsu.media.anime.player.PlayerAniSkipManager
import ani.dantotsu.media.anime.player.PlayerCastController
import ani.dantotsu.media.anime.player.PlayerCastFactory
import ani.dantotsu.media.anime.player.PlayerDiscordManager
import ani.dantotsu.media.anime.player.PlayerGestureManager
import ani.dantotsu.media.anime.player.PlayerProgressManager
import ani.dantotsu.media.anime.player.PlayerSubtitleManager
import ani.dantotsu.media.anime.player.PlayerTrack
import ani.dantotsu.media.anime.player.ResizeMode
import ani.dantotsu.media.anime.player.SubtitleLanguageMatch
import ani.dantotsu.media.anime.player.AudioTrackChoice
import ani.dantotsu.media.anime.player.TrackType
import ani.dantotsu.others.IdMappers
import ani.dantotsu.others.getSerialized
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.HAnimeSources
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.parsers.VideoType
import ani.dantotsu.parsers.preferredPlayableFallback
import ani.dantotsu.settings.PlayerSettingsActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.statusBarOverArtwork
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.slider.Slider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.anime.AnimeDownloader
import ani.dantotsu.download.video.Helper
import ani.dantotsu.download.video.findBestVideoForDownload
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.DynamicAnimeParser
import ani.dantotsu.util.StoragePermissions.Companion.hasDirAccess
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Resume-position prefs key (M7A G2 HOLD1): namespaced by media id, so
 * per-torrent synthetic identities isolate playback state — torrent B can
 * never restore torrent A's position, while real media keeps its exact
 * existing keys (behavior unchanged). Pure, JVM-tested (A → B → A).
 */
internal fun resumePositionKey(mediaId: Int, episodeKey: String): String =
    "${mediaId}_$episodeKey"

@UnstableApi
@SuppressLint("ClickableViewAccessibility")
class PlayerActivity : AppCompatActivity(), PlaybackListener {

    lateinit var playerManager: PlayerManager
        private set
    lateinit var subtitleManager: PlayerSubtitleManager
        private set
    lateinit var gestureManager: PlayerGestureManager
        private set
    lateinit var aniSkipManager: PlayerAniSkipManager
        private set
    lateinit var discordManager: PlayerDiscordManager
        private set
    lateinit var castManager: PlayerCastController
        private set
    lateinit var progressManager: PlayerProgressManager
        private set

    private lateinit var binding: ActivityPlayerBinding
    private lateinit var playerView: VideoPlayerView
    lateinit var sidePanel: ani.dantotsu.media.anime.player.PlayerSidePanel
        private set
    private var hiddenForSidePanel: List<Pair<View, Int>> = emptyList()
    val isSidePanelOpen: Boolean get() = sidePanel.isOpen
    fun closeSidePanel() { sidePanel.close() }

    private fun setSidePanelChromeHidden(hidden: Boolean) {
        if (hidden) {
            if (this::aniSkipManager.isInitialized) {
                aniSkipManager.buttonsSuppressed = true
                aniSkipManager.hideSkipButtons()
            }
            if (hiddenForSidePanel.isEmpty()) {
                val views = listOfNotNull(
                    playerView.findViewById<View>(R.id.exo_top_actions),
                    playerView.findViewById<View>(R.id.exo_video_info),
                    playerView.findViewById<View>(R.id.exo_skip),
                    playerView.findViewById<View>(R.id.exo_skip_timestamp),
                    if (this::exoNext.isInitialized) exoNext.parent as? View else null,
                )
                hiddenForSidePanel = views.map { it to it.visibility }
            }
            hiddenForSidePanel.forEach { (view, _) ->
                view.visibility = View.INVISIBLE
            }
        } else {
            hiddenForSidePanel.forEach { (view, prevVisibility) ->
                view.visibility = prevVisibility
            }
            hiddenForSidePanel = emptyList()
            if (this::aniSkipManager.isInitialized) {
                aniSkipManager.buttonsSuppressed = false
            }
        }
    }
    private lateinit var exoPlay: ImageButton
    private lateinit var exoSource: ImageButton
    private lateinit var exoSettings: ImageButton
    private lateinit var exoSubtitle: ImageButton
    private lateinit var exoAudioTrack: ImageButton
    private lateinit var exoRotate: ImageButton
    private lateinit var exoSpeed: ImageButton
    private lateinit var exoScreen: ImageButton
    private lateinit var exoNext: ImageButton
    private lateinit var exoPrev: ImageButton
    private lateinit var exoSkipOpEd: ImageButton
    private lateinit var exoPip: ImageButton
    private lateinit var exoScreenshot: ImageButton
    private lateinit var exoSleepTimer: ImageButton
    private val sleepTimer = SleepTimer()

    /** Theme mode: what happens when a theme ends. */
    private enum class ThemeRepeat { OFF, ALL, ONE }
    private var themeRepeat = ThemeRepeat.OFF
    private val sleepTimerHandler = Handler(Looper.getMainLooper())
    private val sleepTimerFire = Runnable {
        if (sleepTimer.onDeadline(java.lang.System.currentTimeMillis())) {
            playerManager.playbackEngine?.let { engine ->
                // Themes have no resume position (and no media in theme mode).
                if (!themeMode) saveActivePosition()
                playerManager.playbackCoordinator?.pause() ?: engine.pause()
            }
            toast(getString(R.string.sleep_timer_paused))
            exoSleepTimer.alpha = 1f
        }
    }
    private lateinit var exoBrightness: Slider
    private lateinit var exoVolume: Slider
    private lateinit var exoBrightnessCont: View
    private lateinit var exoVolumeCont: View
    private lateinit var exoSkip: View
    private lateinit var skipTimeButton: View
    private lateinit var skipTimeText: TextView
    private lateinit var timeStampText: TextView
    private lateinit var animeTitle: TextView
    private lateinit var videoInfo: TextView
    private lateinit var episodeTitle: Spinner
    private lateinit var customCastButton: CustomCastButton
    private lateinit var castScreenView: CastScreenView
    private lateinit var timeline: ExtendedTimeBar
    private lateinit var exoPositionText: TextView
    private lateinit var exoDurationText: TextView
    private lateinit var exoBufferingIndicator: View

    private var orientationListener: OrientationEventListener? = null
    private var hasExtSubtitles = false

    /**
     * The media this player instance was opened for. The picker replaces the companion
     * [Companion.media] before it starts the next player, and this instance still saves its
     * position and clears its caches on the way out, so it must never read the companion
     * after onCreate.
     */
    private lateinit var media: Media

    private lateinit var episode: Episode
    private lateinit var episodes: MutableMap<String, Episode>
    private lateinit var episodeArr: List<String>
    private lateinit var episodeTitleArr: ArrayList<String>
    private var currentEpisodeIndex = 0
    private var epChanging = false

    private var extractor: VideoExtractor? = null
    private var video: Video? = null
    private var subtitle: Subtitle? = null

    private var playbackPosition: Long = 0
    private var torrentResolveJob: Job? = null

    private val playbackSession = EpisodePlaybackSession()
    private var isFullscreen: Int = 0

    // Theme mode: AnimeThemes openings/endings in this player. No episode list, resume,
    // AniList progress, AniSkip, Discord or source picker; only the themes queue.
    private var themeMode = false
    private var themeTracks: List<ThemeTrack> = emptyList()
    private var themeIndex = 0
    private var themeLastPositionMs = 0L

    // mpv clears time-pos and duration when the file unloads, often before it reports the end,
    // so the end handler falls back to the last values the episode actually reached.
    private var lastPositionMs = 0L
    private var lastDurationMs = 0L
    // Torrent read-ahead band: only active for PlaybackSourceClass.TORRENT_LOCALHOST.
    private var activeTorrentLink: TorrentRelayLink? = null
    private var lastTorrentBandMs = 0L
    private var lastTorrentBandPosMs = 0L
    private var torrentBandJob: Job? = null
    private var themeAnime = ""
    /** Every attempt for the current theme (saved copy, audio, video, other videos). */
    private var themePlan: List<ThemeQueue.Attempt> = emptyList()
    private var themeAttempt = 0
    private var themeJob: Job? = null
    /** Shuffle from completed shows: the queue grows from [ThemeRadioSession]. */
    private var themeRadio = false
    private var themeForceVideo = false
    private var themeRadioJob: Job? = null
    private lateinit var themeFailedPanel: View
    private lateinit var themeCenter: View
    private lateinit var themeFavourite: ImageButton
    private lateinit var themeAdapter: NoPaddingArrayAdapter<String>

    // Episodes: "now playing" chip for the opening/ending on screen (inside the controls).
    private var nowPlayingChoices: List<ani.dantotsu.animethemes.ThemeChoice> = emptyList()
    private var nowPlayingTrack: ThemeTrack? = null
    private var nowPlayingView: TextView? = null
    private var isPlayerPlaying = true
    // Discontinuity-based throttle: publishes only on seeks, scrub stops, and play/pause —
    // NOT during ordinary linear playback. Replaces the previous 2-second periodic approach
    // that could exhaust Discord's ~5 updates / 20 seconds rate limit.
    private val discordThrottle = DiscordPresenceThrottle()
    private var changingServer = false
    // True while the viewer touched the player within AutoplayPolicy.IDLE_TIMEOUT_MS.
    private var interacted = true
    private val autoplayIdleHandler = Handler(Looper.getMainLooper())
    private val autoplayIdleReset = Runnable { interacted = false }
    private val autoplayEndGate = AutoplayEndGate()
    private var pipEnabled = false
    private var aspectRatio = Rational(16, 9)
    private var isBuffering = true
    private var playerErrorRetryCount = 0
    private var rotation = 0
    private var wasPlaying = false

    private val handler = Handler(Looper.getMainLooper())
    val model: MediaDetailsViewModel by viewModels()
    private val client by lazy {
        runCatching { Injekt.get<eu.kanade.tachiyomi.network.NetworkHelper>().client }
            .getOrElse { OkHttpClient() }
    }

    /**
     * Set while the player opens one of its own screens (player settings, the subtitle file
     * picker), so onUserLeaveHint does not shrink the player into PiP. Cleared on resume.
     */
    private var launchingChildScreen = false
    /** Whether playback was running when player settings opened; only then it resumes. */
    private var playingBeforeSettings = false

    private val getContent = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { applyLocalSubtitle(it) }
    }

    private val onChangeSettings = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _: ActivityResult ->
        if (this::subtitleManager.isInitialized) {
            subtitleManager.applySubtitlePreferences()
        }
        if (playingBeforeSettings && this::playerManager.isInitialized && playerManager.isInitialized) {
            playerManager.playbackCoordinator?.play() ?: playerManager.playbackEngine?.play()
        }
        playingBeforeSettings = false
    }

    class ExtendedTimeBar @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null
    ) : DefaultTimeBar(context, attrs) {
        private var isForceDisabled: Boolean = false

        override fun onTouchEvent(event: MotionEvent): Boolean {
            return if (isForceDisabled) {
                false
            } else {
                super.onTouchEvent(event)
            }
        }

        fun setForceDisabled(forceDisabled: Boolean) {
            this.isForceDisabled = forceDisabled
        }
    }

    companion object {
        var initialized = false
        lateinit var media: Media

        /** Task of a player whose PiP window was closed; reopening the app returns to it. */
        @Volatile
        var hiddenPlayerTaskId: Int? = null
        const val EXTRA_RETURN_TO_PLAYER = "returnToPlayer"
        private const val MAX_PLAYER_ERROR_RETRIES = 1

        const val ACTION_PIP_PREV_EP = "ani.dantotsu.PIP_PREV_EP"
        const val ACTION_PIP_REWIND = "ani.dantotsu.PIP_REWIND"
        const val ACTION_PIP_PLAY_PAUSE = "ani.dantotsu.PIP_PLAY_PAUSE"
        const val ACTION_PIP_SKIP = "ani.dantotsu.PIP_SKIP"
        const val ACTION_PIP_NEXT_EP = "ani.dantotsu.PIP_NEXT_EP"

        private const val EXTRA_THEME_MODE = "themeMode"
        private const val EXTRA_THEMES = "themes"
        private const val EXTRA_THEME_START = "themeStart"
        private const val EXTRA_THEME_ANIME = "themeAnime"
        private const val EXTRA_THEME_RADIO = "themeRadio"
        private const val EXTRA_THEME_FORCE_VIDEO = "themeForceVideo"

        /**
         * Plays AnimeThemes openings/endings in this player, starting at [start]. With
         * [radio] the queue keeps growing from [ThemeRadioSession] when it runs out.
         */
        fun openThemes(
            context: Context,
            tracks: List<ThemeTrack>,
            start: Int,
            animeTitle: String,
            radio: Boolean = false,
            forceVideo: Boolean = false,
        ) {
            if (tracks.isEmpty()) return
            context.startActivity(
                Intent(context, PlayerActivity::class.java)
                    .putExtra(EXTRA_THEME_MODE, true)
                    .putExtra(EXTRA_THEMES, Mapper.json.encodeToString(ListSerializer(ThemeTrack.serializer()), tracks))
                    .putExtra(EXTRA_THEME_START, start)
                    .putExtra(EXTRA_THEME_ANIME, animeTitle)
                    .putExtra(EXTRA_THEME_RADIO, radio)
                    .putExtra(EXTRA_THEME_FORCE_VIDEO, forceVideo)
            )
        }
    }

    override fun onAttachedToWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val displayCutout = window.decorView.rootWindowInsets?.displayCutout
            if (displayCutout != null && displayCutout.boundingRects.size > 0) {
                val notch = min(
                    displayCutout.boundingRects[0].width(),
                    displayCutout.boundingRects[0].height()
                )
                if (this::gestureManager.isInitialized) {
                    gestureManager.updateNotchHeight(notch)
                }
            }
        }
        super.onAttachedToWindow()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ani.dantotsu.animethemes.ThemeAudioSession.stop(this)
        themeMode = intent.getBooleanExtra(EXTRA_THEME_MODE, false)

        if (!initialized && !themeMode) {
            startMainActivity(this)
            finish()
            return
        }

        ThemeManager(this).applyTheme()
        statusBarOverArtwork(true, scrim = false)
        binding = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        playerView = binding.playerView
        sidePanel = ani.dantotsu.media.anime.player.PlayerSidePanel(
            activity = this,
            panelView = binding.playerSidePanel.root,
            onOpened = {
                val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                setSidePanelChromeHidden(isLandscape)
                if (this::gestureManager.isInitialized) {
                    gestureManager.sidePanelOpen = true
                    sidePanel.setEndInset(if (isLandscape) gestureManager.notchHeight else 0)
                    gestureManager.checkNotch()
                }
            },
            onClosed = {
                setSidePanelChromeHidden(false)
                applySystemBarsForOrientation()
                if (this::gestureManager.isInitialized) {
                    gestureManager.sidePanelOpen = false
                    sidePanel.setEndInset(0)
                    gestureManager.checkNotch()
                }
                // Remove embedded panel fragments after close so stale instances do not linger.
                if (!sidePanel.isOpen && !isFinishing && !isDestroyed && !supportFragmentManager.isStateSaved) {
                    supportFragmentManager.findFragmentById(sidePanel.contentContainer.id)?.let { frag ->
                        if (frag is TrackGroupDialogFragment || frag is SelectorDialogFragment) {
                            supportFragmentManager.beginTransaction()
                                .remove(frag)
                                .commitAllowingStateLoss()
                        }
                    }
                }
            },
        )
        setupPortraitUi()
        applySystemBarsForOrientation()

        // Bind Views
        exoPlay = playerView.findViewById(androidx.media3.ui.R.id.exo_play)
        exoSource = playerView.findViewById(R.id.exo_source)
        exoSettings = playerView.findViewById(R.id.exo_settings)
        exoSubtitle = playerView.findViewById(R.id.exo_sub)
        exoAudioTrack = playerView.findViewById(R.id.exo_audio)

        exoRotate = playerView.findViewById(R.id.exo_rotate)
        exoSpeed = playerView.findViewById(androidx.media3.ui.R.id.exo_playback_speed)
        exoScreen = playerView.findViewById(R.id.exo_screen)
        exoBrightness = playerView.findViewById(R.id.exo_brightness)
        exoVolume = playerView.findViewById(R.id.exo_volume)
        exoBrightnessCont = playerView.findViewById(R.id.exo_brightness_cont)
        exoVolumeCont = playerView.findViewById(R.id.exo_volume_cont)
        exoPip = playerView.findViewById(R.id.exo_pip)
        exoScreenshot = playerView.findViewById(R.id.exo_screenshot)
        exoSleepTimer = playerView.findViewById(R.id.exo_sleep_timer)
        exoSkipOpEd = playerView.findViewById(R.id.exo_skip_op_ed)
        exoSkip = playerView.findViewById(R.id.exo_skip)
        skipTimeButton = playerView.findViewById(R.id.exo_skip_timestamp)
        skipTimeText = skipTimeButton.findViewById(R.id.exo_skip_timestamp_text)
        timeStampText = playerView.findViewById(R.id.exo_time_stamp_text)
        // The dot before the chapter name only shows when there is a name.
        val timeStampSep = playerView.findViewById<View>(R.id.exo_time_stamp_sep)
        timeStampText.doAfterTextChanged { timeStampSep.isVisible = !it.isNullOrEmpty() }
        animeTitle = playerView.findViewById(R.id.exo_anime_title)
        episodeTitle = playerView.findViewById(R.id.exo_ep_sel)
        customCastButton = playerView.findViewById(R.id.exo_cast)
        timeline = playerView.findViewById(androidx.media3.ui.R.id.exo_progress)
        exoPositionText = playerView.findViewById(androidx.media3.ui.R.id.exo_position)
        exoDurationText = playerView.findViewById(androidx.media3.ui.R.id.exo_duration)
        exoBufferingIndicator = playerView.findViewById(androidx.media3.ui.R.id.exo_buffering)
        exoPlay.visibility = if (exoBufferingIndicator.isVisible) View.INVISIBLE else View.VISIBLE

        exoSource.setOnClickListener { sourceClick() }

        // Setup Timeline Scrubber
        timeline.addListener(object : TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: TimeBar, position: Long) {}
            override fun onScrubMove(timeBar: TimeBar, position: Long) {
                exoPositionText.text = formatTime(position)
            }
            override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) {
                if (!canceled) {
                    if (activeTorrentLink != null) {
                        lastTorrentBandMs = 0L
                        lastTorrentBandPosMs = position
                    }
                    playerManager.playbackEngine?.seekTo(position)
                    // Use the scrub target directly — seekTo is async on mpv, so
                    // playbackEngine.positionMs may still return the pre-seek value.
                    if (this@PlayerActivity::episode.isInitialized && discordThrottle.onScrubStop(position)) {
                        discordManager.updatePresence(
                            media, this@PlayerActivity.episode,
                            position,
                            playerManager.playbackEngine?.durationMs ?: 0L,
                            isPlayerPlaying
                        )
                    }
                }
            }
        })

        // Initialize Managers
        subtitleManager = PlayerSubtitleManager(this, model) {
            playerManager.playbackEngine
        }
        playerManager = PlayerManager(this, playerView, subtitleManager, client)
        gestureManager = PlayerGestureManager(
            this, playerView, exoBrightnessCont, exoVolumeCont, exoBrightness, exoVolume,
            { playerManager.playbackEngine }, { playerManager.isInitialized },
            onSeekCommitted = { targetMs -> notifyDiscordSeek(targetMs) }
        )
        gestureManager.onTapWhileSidePanelOpen = {
            if (isSidePanelOpen) sidePanel.close()
        }
        playerView.autoHide = {
            if (!isSidePanelOpen) {
                gestureManager.handleController()
            }
        }
        aniSkipManager = PlayerAniSkipManager(
            this, timeline, model, exoSkipOpEd, exoSkip, skipTimeButton, skipTimeText, timeStampText,
            { playerManager.playbackEngine }
        )
        discordManager = PlayerDiscordManager(this)
        progressManager = PlayerProgressManager(
            this, model, { playbackSession.progress(selectedEpisodeKey()) }
        )

        castManager = PlayerCastFactory.create(this, playerView) { isPlaying ->
            isPlayerPlaying = isPlaying
            updatePipActions(isPlaying)
            playerView.keepScreenOn = isPlaying
            setPlayIcon(isPlaying)
            if (this::media.isInitialized && this::episode.isInitialized) {
                discordManager.updatePresence(
                    media, episode,
                    playerManager.playbackEngine?.positionMs ?: 0L,
                    playerManager.playbackEngine?.durationMs ?: 0L,
                    isPlaying
                )
            }
        }

        castScreenView = CastScreenView(
            activity = this,
            binding = binding.castScreenView,
            castManager = castManager,
            onPlayPauseClick = {
                castManager.togglePlayPause()
            },
            onPreviousClick = {
                if (currentEpisodeIndex > 0) {
                    changeEpisode(currentEpisodeIndex - 1)
                } else {
                    snackString(getString(R.string.first_episode), this)
                }
            },
            onNextClick = {
                progressManager.nextEpisode { i ->
                    changeEpisode(currentEpisodeIndex + i)
                }
            },
            onSeekTo = { posMs: Long ->
                castManager.seekTo(posMs)
            },
            onPlaylistClick = {
                episodeTitle.performClick()
            },
            onSpeedClick = {
                exoSpeed.performClick()
            },
            onSubtitlesClick = {
                exoSubtitle.performClick()
            },
            onAudioClick = {
                exoAudioTrack.performClick()
            },
            onQualityClick = {
                exoSource.performClick()
            },
            onCustomSkipClick = {
                exoSkip.performLongClick()
            },
            onSkipIntroClick = {
                aniSkipManager.skipCurrentInterval()
            }
        )
        castManager.castScreenView = castScreenView

        castManager.onSessionStartedListener = started@{ deviceName, owner ->
            if (!playbackSession.acceptsEngine(owner, selectedEpisodeKey())) return@started
            owner?.pause()
            if (this::media.isInitialized) {
                castScreenView.updateMediaInfo(media, if (this::episode.isInitialized) episode else null)
            }
            castScreenView.updateDeviceName(deviceName)
            castScreenView.show(true)
        }

        castManager.onSessionEndedListener = { owner, resumePositionMs, shouldPlay ->
            castScreenView.hide(true)
            owner?.takeIf { playbackSession.acceptsEngine(it, selectedEpisodeKey()) }?.let { engine ->
                engine.seekTo(resumePositionMs)
                if (shouldPlay) {
                    playerManager.playbackCoordinator?.play() ?: engine.play()
                } else {
                    playerManager.playbackCoordinator?.pause() ?: engine.pause()
                }
            }
        }

        // Sensor & Orientation
        if (System.getInt(contentResolver, System.ACCELEROMETER_ROTATION, 0) != 1) {
            if (PrefManager.getVal(PrefName.RotationPlayer)) {
                orientationListener = object : OrientationEventListener(this, SensorManager.SENSOR_DELAY_UI) {
                    override fun onOrientationChanged(orientation: Int) {
                        when (orientation) {
                            in 45..135 -> {
                                if (rotation != ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE) {
                                    exoRotate.visibility = View.VISIBLE
                                }
                                rotation = ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                            }
                            in 225..315 -> {
                                if (rotation != ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
                                    exoRotate.visibility = View.VISIBLE
                                }
                                rotation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            }
                        }
                    }
                }
                orientationListener?.enable()
            }
        }
        // Keep rotate/lock clickable regardless of system auto-rotate state.
        exoRotate.setOnClickListener {
            val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            requestedOrientation = if (isLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
        exoRotate.visibility = View.VISIBLE

        updateOrientationUi(resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)

        // UI Controls
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Close side panel first because it registers its back callback earlier (LIFO runs this first).
                if (this@PlayerActivity::sidePanel.isInitialized && sidePanel.isOpen) {
                    sidePanel.close()
                } else if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
        playerView.findViewById<ImageButton>(R.id.exo_back).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        // Theme mode plays OP/ED videos: no skip times to poll for.
        aniSkipManager.init(track = !themeMode)

        // Play/Pause
        exoPlay.setOnClickListener {
            if (this::playerManager.isInitialized && playerManager.isInitialized) {
                if (this::castManager.isInitialized && castManager.isCasting()) {
                    if (castManager.isRemotePlaying()) {
                        setPlayIcon(false)
                        castManager.pause()
                    } else {
                        setPlayIcon(true)
                        castManager.play()
                    }
                } else {
                    playerManager.playbackCoordinator?.togglePlayPause() ?: playerManager.play()
                }
            }
        }

        // PiP
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            pipEnabled = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) &&
                    PrefManager.getVal(PrefName.Pip)
            if (pipEnabled) {
                exoPip.visibility = View.VISIBLE
                exoPip.setOnClickListener { enterPipMode() }
            } else {
                exoPip.visibility = View.GONE
            }
        }

        // Screenshot button (bottom right): see takePlayerScreenshot.
        exoScreenshot.setOnClickListener {
            takePlayerScreenshot()
        }
        exoSleepTimer.setOnClickListener { showSleepTimerDialog() }

        // Lock button
        val container = playerView.findViewById<View>(R.id.exo_controller_cont)
        val screen = playerView.findViewById<View>(R.id.exo_black_screen)
        val lockButton = playerView.findViewById<ImageButton>(R.id.exo_unlock)
        val lockCard = playerView.findViewById<View>(R.id.exo_unlock_card)
        playerView.findViewById<ImageButton>(R.id.exo_lock).setOnClickListener {
            sidePanel.close()
            gestureManager.isLocked = true
            playerView.controlsLocked = true
            screen.visibility = View.GONE
            container.visibility = View.GONE
            lockCard?.visibility = View.VISIBLE
            lockButton.visibility = View.VISIBLE
            timeline.setForceDisabled(true)
        }
        lockButton.setOnClickListener {
            gestureManager.isLocked = false
            playerView.controlsLocked = false
            screen.visibility = View.VISIBLE
            container.visibility = View.VISIBLE
            it.visibility = View.GONE
            lockCard?.visibility = View.GONE
            timeline.setForceDisabled(false)
        }

        // Skip Time
        var skipTime = PrefManager.getVal<Int>(PrefName.SkipTime)
        if (skipTime > 0) {
            exoSkip.findViewById<TextView>(R.id.exo_skip_time).text = skipTime.toString()
            exoSkip.setOnClickListener {
                playerManager.playbackEngine?.seekRelative(skipTime * 1000L)
            }
            exoSkip.setOnLongClickListener {
                val dialog = Dialog(this, R.style.MyPopup)
                dialog.setContentView(R.layout.item_seekbar_dialog)
                dialog.setCancelable(true)
                dialog.setCanceledOnTouchOutside(true)
                dialog.window?.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                val slider = dialog.findViewById<Slider>(R.id.seekbar)
                // Same range and step as Settings > Player > Skip time.
                slider.valueFrom = 0f
                slider.valueTo = SKIP_TIME_MAX
                slider.stepSize = SKIP_TIME_STEP
                slider.value = snapSkipSliderValue(skipTime, step = SKIP_TIME_STEP, max = SKIP_TIME_MAX)
                slider.addOnChangeListener { _, value, _ ->
                    skipTime = value.toInt()
                    PrefManager.setVal(PrefName.SkipTime, skipTime)
                    playerView.findViewById<TextView>(R.id.exo_skip_time).text = skipTime.toString()
                    dialog.findViewById<TextView>(R.id.seekbar_value).text = skipTime.toString()
                }
                slider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                    override fun onStartTrackingTouch(s: Slider) {}
                    override fun onStopTrackingTouch(s: Slider) { dialog.dismiss() }
                })
                dialog.findViewById<TextView>(R.id.seekbar_title).text = getString(R.string.skip_time)
                dialog.findViewById<TextView>(R.id.seekbar_value).text = skipTime.toString()
                dialog.window?.decorView?.systemUiVisibility = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                dialog.show()
                true
            }
        } else {
            exoSkip.visibility = View.GONE
        }

        // Initialize Gestures
        gestureManager.initGestures()

        if (themeMode) {
            setupThemeMode()
            return
        }

        // Handle Media
        if (!initialized) return startMainActivity(this)
        media = Companion.media
        model.setMedia(media)
        setupNowPlaying()
        title = media.userPreferredName
        val eps = media.anime?.episodes
        if (eps.isNullOrEmpty()) {
            startMainActivity(this)
            finish()
            return
        }
        episodes = eps.toMutableMap()
        videoInfo = playerView.findViewById(R.id.exo_video_info)
        model.watchSources = if (media.isAdult) HAnimeSources else AnimeSources

        model.epChanged.observe(this) { epChanging = !it }
        animeTitle.text = media.userPreferredName

        val distinctEntries = episodes.entries.distinctBy { it.value.number }
        episodeArr = distinctEntries.map { it.key }
        val currentSelected = episodes.getEpisodeKey(media.anime?.selectedEpisode)
            ?: episodeArr.firstOrNull() ?: run {
                startMainActivity(this)
                finish()
                return
            }
        media.anime!!.selectedEpisode = currentSelected
        currentEpisodeIndex = max(0, episodeArr.indexOf(currentSelected))

        episodeTitleArr = arrayListOf()
        distinctEntries.forEach { entry ->
            val ep = entry.value
            val cleanedTitle = MediaNameAdapter.removeEpisodeNumberCompletely(ep.title ?: "")
            episodeTitleArr.add(
                "Episode ${PlayerDisplayFormat.episodeNumber(ep.number)}${if (ep.filler) " [Filler]" else ""}${if (cleanedTitle.isNotBlank() && cleanedTitle != "null") ": $cleanedTitle" else ""}"
            )
        }

        progressManager.media = media
        progressManager.episodes = episodes
        progressManager.episodeArr = episodeArr
        progressManager.episodeTitleArr = episodeTitleArr
        progressManager.currentEpisodeIndex = currentEpisodeIndex

        // Episode Spinner
        episodeTitle.adapter = NoPaddingArrayAdapter(this, R.layout.item_dropdown, episodeTitleArr)
        episodeTitle.setSelection(currentEpisodeIndex)
        episodeTitle.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, position: Int, p3: Long) {
                if (position != currentEpisodeIndex) {
                    changeEpisode(position)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>) {}
        }
        episodeTitle.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                sidePanel.openChoices(
                    title = getString(R.string.episodes),
                    options = episodeTitleArr.map { ani.dantotsu.settings.rows.ChoiceOption(it) },
                    selected = currentEpisodeIndex
                ) { index ->
                    if (index != currentEpisodeIndex) {
                        changeEpisode(index)
                        episodeTitle.setSelection(index)
                    }
                }
            }
            true
        }

        // Prev / Next Episode Buttons
        exoNext = playerView.findViewById(R.id.exo_next_ep)
        exoNext.setOnClickListener {
            if (this::playerManager.isInitialized && playerManager.isInitialized) {
                if (this::progressManager.isInitialized) {
                    progressManager.nextEpisode { i ->
                        changeEpisode(currentEpisodeIndex + i)
                    }
                }
            }
        }

        exoPrev = playerView.findViewById(R.id.exo_prev_ep)
        exoPrev.setOnClickListener {
            if (currentEpisodeIndex > 0) {
                changeEpisode(currentEpisodeIndex - 1)
            } else {
                snackString(getString(R.string.first_episode), this)
            }
        }

        // Episode Observer
        model.getEpisode().observe(this) { ep ->
            applySystemBarsForOrientation()
            if (ep != null && !epChanging) {
                val epKey = episodes.getEpisodeKey(ep.number)
                    ?: episodeArr.find { episodes[it] === ep || episodes[it]?.number == ep.number }
                    ?: return@observe
                // Reject a late load result from a previously selected episode.
                if (epKey != selectedEpisodeKey()) return@observe
                // Late-arriving server list for the already-playing episode: merge quietly without
                // releasing/reloading mpv or resetting position/duration tracking.
                if (!changingServer &&
                    playerManager.isInitialized &&
                    this::episode.isInitialized &&
                    episode.number == ep.number &&
                    playbackSession.acceptsEngine(playerManager.playbackEngine, epKey)
                ) {
                    val merged = episode.extractors.orEmpty().toMutableList()
                    val seenNames = merged.mapTo(HashSet()) { it.server.name.trim().lowercase() }
                    val seenUrls = merged.flatMap { e -> e.videos.map { it.file.url.trim().substringBefore('#').lowercase() } }
                        .filterTo(HashSet()) { it.isNotEmpty() }
                    var added = false
                    ep.extractors.orEmpty().forEach { fresh ->
                        val nameKey = fresh.server.name.trim().lowercase()
                        val primaryUrl = fresh.videos.firstOrNull()?.file?.url?.trim()?.substringBefore('#')?.lowercase().orEmpty()
                        val dupByName = nameKey in seenNames
                        val dupByUrl = primaryUrl.isNotEmpty() && primaryUrl in seenUrls
                        if (!dupByName && !dupByUrl) {
                            merged.add(fresh)
                            seenNames.add(nameKey)
                            if (primaryUrl.isNotEmpty()) seenUrls.add(primaryUrl)
                            added = true
                        }
                    }
                    if (added || ep.allStreams != episode.allStreams) {
                        episode.extractors = merged
                        episode.allStreams = episode.allStreams || ep.allStreams
                        if (resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
                            populatePortraitTrackLists()
                        }
                    }
                    return@observe
                }
                val savedPosition = savedEpisodePosition(epKey)
                val startPosition = playbackSession.resumePosition(epKey, savedPosition)
                // Server change: across an engine swap the
                // old trackers must not keep polling a released engine, and
                // the pre-release save must not re-fire mid-switch (the
                // explicit sourceClick save already captured it). Trackers
                // restart below after initPlayer.
                if (changingServer) {
                    if (this::progressManager.isInitialized) progressManager.stopTracking()
                    if (this::aniSkipManager.isInitialized) aniSkipManager.stopTracking()
                } else {
                    saveActivePosition()
                }
                releasePlayer()
                playbackPosition = startPosition
                episode = ep
                subtitleManager.setCurrentEpisodeNumber(ep.number)
                portraitLoadedEpKey = null
                refreshPortraitUi()
                media.selected = model.loadSelected(media)
                model.setMedia(media)
                currentEpisodeIndex = max(0, episodeArr.indexOf(epKey))
                progressManager.currentEpisodeIndex = currentEpisodeIndex
                if (currentEpisodeIndex in 0 until episodeTitleArr.size) {
                    episodeTitle.setSelection(currentEpisodeIndex)
                }
                if (this::aniSkipManager.isInitialized) {
                    aniSkipManager.resetForNewEpisode()
                }
                val wasLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                val prevRequestedOrientation = requestedOrientation
                val wasLockedLandscape = prevRequestedOrientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE ||
                    prevRequestedOrientation == ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE ||
                    prevRequestedOrientation == ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                if (changingServer && wasLandscape && !wasLockedLandscape) {
                    // Lock to sensor landscape across server switch when entered via tilt so reload cannot flip to portrait.
                    requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
                initPlayer()
                val switchedServer = changingServer
                changingServer = false
                if (switchedServer && wasLockedLandscape) {
                    requestedOrientation = prevRequestedOrientation
                }
                applySystemBarsForOrientation(wasLandscape)
                if (this::progressManager.isInitialized) {
                    progressManager.startTracking()
                }
                if (this::aniSkipManager.isInitialized) {
                    aniSkipManager.startTracking()
                }
            }
        }

        // FullScreen / Resize
        isFullscreen = PrefManager.getCustomVal("${media.id}_fullscreenInt", PrefManager.getVal<Int>(PrefName.Resize))
        applyResizeMode(isFullscreen)

        // Scaling button (bottom right): cycles fit -> zoom (crop) -> stretch, remembered per show.
        exoScreen.setOnClickListener {
            isFullscreen = if (isFullscreen < 2) isFullscreen + 1 else 0
            applyResizeMode(isFullscreen)
            val supported = playerManager.playbackEngine?.supportsResizeMode(resizeModeFor(isFullscreen)) != false
            val label = getString(when (isFullscreen) {
                1 -> R.string.player_scale_zoom
                2 -> R.string.player_scale_stretch
                else -> R.string.player_scale_original
            })
            snackString(if (supported) label else getString(R.string.player_mode_not_available_drm, label), this)
            PrefManager.setCustomVal("${media.id}_fullscreenInt", isFullscreen)
        }

        // Settings Button
        exoSettings.setOnClickListener {
            playingBeforeSettings = playerManager.playbackEngine?.isPlaying == true
            playerManager.playbackEngine?.let { engine ->
                saveActivePosition()
                playerManager.playbackCoordinator?.pause() ?: engine.pause()
            }
            val intent = Intent(this, PlayerSettingsActivity::class.java).apply {
                putExtra("subtitle", subtitle)
            }
            if (playerManager.playbackEngine?.supportsVideoPipeline == false) {
                toast(getString(R.string.player_filters_not_available_drm))
            }
            beginChildScreen()
            onChangeSettings.launch(intent)
        }

        // Speed Dialog
        val speeds = PlaybackSpeedSelection.values(PrefManager.getVal(PrefName.CursedSpeeds))
        val speedsName = speeds.map { PlayerDisplayFormat.speed(it) }.toTypedArray()
        val savedIndex = PrefManager.getCustomVal("${media.id}_speed", PrefManager.getVal<Int>(PrefName.DefaultSpeed))
        var curSpeed = savedIndex.coerceIn(0, speeds.size - 1)

        exoSpeed.setOnClickListener {
            playerView.hideController()
            sidePanel.openChoices(
                title = getString(R.string.speed),
                options = speedsName.map { ani.dantotsu.settings.rows.ChoiceOption(it) },
                selected = curSpeed,
            ) { i ->
                PrefManager.setCustomVal("${media.id}_speed", i)
                val speed = speeds.getOrNull(i) ?: 1f
                curSpeed = i
                playerManager.playbackEngine?.setPlaybackSpeed(speed)
                discordThrottle.onPlaybackSpeedChanged()
            }
        }

        // AutoPlay Interacted Tracking: opening the player counts as interaction,
        // every touch restarts the 1-hour idle window.
        markAutoplayInteraction()
        playerView.findViewById<View>(R.id.exo_touch_view).setOnTouchListener { _, _ ->
            markAutoplayInteraction()
            false
        }

        // Progress Dialog & Initial Episode
        val incognito = PrefManager.getVal<Boolean>(PrefName.Incognito)
        val showProgressDialog = if (PrefManager.getVal(PrefName.AskIndividualPlayer)) {
            PrefManager.getCustomVal("${media.id}_progressDialog", true)
        } else false
        val selectedEpKey = media.anime?.selectedEpisode ?: episodeArr.firstOrNull()
        val initialEp = selectedEpKey?.let { episodes[it] } ?: episodes.values.firstOrNull()
        if (initialEp == null) {
            startMainActivity(this)
            finish()
            return
        }

        if (!incognito && showProgressDialog && (Anilist.token != null || Anilist.userid != null) &&
            !media.isUnlinkedPlayback() &&
            (if (media.isAdult) PrefManager.getVal(PrefName.UpdateForHPlayer) else true)
        ) {
            customAlertDialog().apply {
                setTitle(getString(R.string.auto_update, media.userPreferredName))
                setCancelable(false)
                setPosButton(R.string.yes) {
                    PrefManager.setCustomVal("${media.id}_progressDialog", false)
                    PrefManager.setCustomVal("${media.id}_save_progress", true)
                    model.setEpisode(initialEp, "invoke")
                }
                setNegButton(R.string.no) {
                    PrefManager.setCustomVal("${media.id}_progressDialog", false)
                    PrefManager.setCustomVal("${media.id}_save_progress", false)
                    toast(getString(R.string.reset_auto_update))
                    model.setEpisode(initialEp, "invoke")
                }
                setOnCancelListener { applySystemBarsForOrientation() }
                show()
            }
        } else {
            model.setEpisode(initialEp, "invoke")
        }
    }

    private fun resizeModeFor(mode: Int): ResizeMode = when (mode) {
        0 -> ResizeMode.FIT
        1 -> ResizeMode.ZOOM
        2 -> ResizeMode.STRETCH
        else -> ResizeMode.FIT
    }

    private fun applyResizeMode(mode: Int) {
        playerManager.playbackEngine?.setResizeMode(resizeModeFor(mode))
    }

    /** Settings > Subtitle language as a name ("Polish"). */
    private fun settingsSubtitleLanguage(): String =
        SubtitleLanguageMatch.settingsLanguage(PrefManager.getVal<Int>(PrefName.SubLanguage))

    private fun selectedEpisodeKey(): String? =
        if (this::episodes.isInitialized) episodes.getEpisodeKey(media.anime?.selectedEpisode) else null

    private fun savedEpisodePosition(key: String): Long {
        val alias = EpisodeResumeKeys.compatibleAlias(key, episodes.keys)
        val fallback = if (alias != null && alias != key) PrefManager.getCustomVal(resumePositionKey(media.id, alias), 0L) else 0L
        return PrefManager.getCustomVal(resumePositionKey(media.id, key), fallback)
    }

    private fun saveActivePosition() {
        playbackSession.savePosition { key, position ->
            PrefManager.setCustomVal(resumePositionKey(media.id, key), position)
            val alias = EpisodeResumeKeys.compatibleAlias(key, episodes.keys)
            if (alias != null && alias != key) PrefManager.setCustomVal(resumePositionKey(media.id, alias), position)
        }
    }

    private fun changeEpisode(index: Int) {
        sidePanel.close()
        if (!this::episodeArr.isInitialized || index !in episodeArr.indices) return
        val newEpKey = episodeArr[index]
        val targetEpisode = episodes[newEpKey] ?: return
        val prevEpKey = playbackSession.binding?.episodeKey ?: selectedEpisodeKey()
        changingServer = false
        lastPositionMs = 0L
        lastDurationMs = 0L
        discordThrottle.onOwnershipChange()
        // Publish/save A while A still owns the engine, then retire it BEFORE selecting B.
        progressManager.updateAniProgress()
        saveActivePosition()
        releasePlayer()
        // releasePlayer() leaves the previous episode's position in playbackPosition; the
        // next episode starts from its own saved position (0 when never watched). The
        // episode observer resets it too, but it skips while epChanging is set, and the
        // auto-play path then built the player at the previous episode's time.
        playbackPosition = savedEpisodePosition(newEpKey)
        prevEpKey?.let { subtitleManager.clearTransientSubtitleCache("${media.id}-$it") }
        aniSkipManager.resetForNewEpisode()
        currentEpisodeIndex = index
        progressManager.currentEpisodeIndex = index
        media.anime?.selectedEpisode = newEpKey
        subtitleManager.setCurrentEpisodeNumber(targetEpisode.number)
        model.setMedia(media)
        model.epChanged.postValue(false)
        model.setEpisode(targetEpisode, "change")
        model.onEpisodeClick(media, newEpKey, supportFragmentManager, false, prevEpKey ?: "", false)
    }

    private fun initPlayer() {
        audioChoiceRestored = false
        gestureManager.checkNotch()
        aniSkipManager.resetForNewEpisode()
        val selEp = media.anime?.selectedEpisode ?: episodeArr.firstOrNull() ?: return
        media.anime!!.selectedEpisode = selEp
        // M7A G2: unlinked playback records no resume anchor and never
        // enters continue-watching — per-id prefs stay synthetic-free.
        if (!media.isUnlinkedPlayback()) {
            PrefManager.setCustomVal("${media.id}_current_ep", selEp)

            val list = (PrefManager.getNullableCustomVal("continueAnimeList", listOf<Int>(), List::class.java) as List<Int>).toMutableList()
            val updated = continueListWith(list, media.id)
            PrefManager.setCustomVal("continueAnimeList", updated)
        }

        val stoppedExtractor = extractor
        val stoppedVideo = video
        lifecycleScope.launch(Dispatchers.IO) { stoppedExtractor?.onVideoStopped(stoppedVideo) }

        // FINAL-PORT C4 correction (HOLD1-B): explicit selection first;
        // preferred wins only among playable extractors, then the first
        // playable nonpreferred choice. An empty preferred extractor can
        // never shadow playable video (or abort playback).
        val preferDub = effectivePreferDub()
        val ext = episode.extractors?.find { it.server.name == episode.selectedExtractor }
            ?: preferredPlayableFallback(episode.extractors, preferDub) ?: return
        extractor = ext
        video = ext.videos.getOrNull(episode.selectedVideo) ?: ext.videos.firstOrNull() ?: return

        val lang = settingsSubtitleLanguage()
        var savedSubLang: String? = PrefManager.getNullableCustomVal(legacySubLangKey(media.id, episode.number), null, String::class.java)
        if (savedSubLang?.startsWith("Online:") == true) {
            // The per-episode store is now the source of
            // truth for online choices; legacy keys migrate away.
            PrefManager.setCustomVal(legacySubLangKey(media.id, episode.number), null)
            savedSubLang = null
        }
        val intentSubtitle: ani.dantotsu.parsers.Subtitle? = intent.getSerialized("subtitle")
        // A validated
        // persisted record suppresses legacy selection here; the actual
        // attach happens after the engine exists, so a
        // restore is never reported without being attached-or-scheduled.
        // Explicit intent subtitle, Off, or embedded/local choice disables
        // restore entirely.
        val mayRestoreSaved = intentSubtitle == null &&
            savedSubLang != "None" &&
            savedSubLang?.startsWith("[Local]") != true &&
            savedSubLang?.startsWith("Embedded:") != true
        val pendingOnlineRestore = mayRestoreSaved &&
            subtitleManager.peekSavedOnlineSubtitle(media.id, episode.number) != null
        val playableExtSubs = ext.subtitles.filter { it.file.url.isNotBlank() }

        // Only attach/select a server or extension subtitle when explicitly requested via intent,
        // explicitly selected on the episode (>= 0), or already saved for this episode.
        subtitle = intentSubtitle
            ?: if (pendingOnlineRestore) {
                null
            } else when {
                savedSubLang == null -> episode.selectedSubtitle
                    ?.takeIf { it >= 0 }
                    ?.let { ext.subtitles.getOrNull(it) }
                    ?.takeIf { it.file.url.isNotBlank() }
                savedSubLang == "None" -> null
                savedSubLang.startsWith("Online:") -> null
                savedSubLang.startsWith("[Local]") -> null
                savedSubLang.startsWith("Embedded:") -> null
                else -> playableExtSubs.find { it.language == savedSubLang }
            }

        hasExtSubtitles = playableExtSubs.isNotEmpty()
        subtitleManager.initialSubtitleLabel = subtitle?.language ?: lang
        if (subtitle != null) {
            subtitleManager.setActiveServerSubtitle(subtitle)
        }

        exoSource.setOnClickListener { sourceClick() }

        if (isOnline(this)) {
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    if (media.idIMDB == null) media.idIMDB = IdMappers.getImdbId(media.id)
                    val selectedEpisodeStr = media.anime?.selectedEpisode ?: "1"
                    val epObj = if (this@PlayerActivity::episode.isInitialized) episode else media.anime?.episodes?.getEpisode(selectedEpisodeStr)
                    val episodeNum = MediaNameAdapter.findEpisodeNumber(epObj?.number ?: selectedEpisodeStr)?.toInt()
                        ?: epObj?.number?.filter { it.isDigit() }?.toIntOrNull()
                        ?: selectedEpisodeStr.toIntOrNull()
                        ?: 1
                    EpisodeMapper.mapEpisode(media, episodeNum, epObj)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        exoSubtitle.isVisible = true
        exoSubtitle.setOnClickListener { subClick() }

        val playingVideo = video
        lifecycleScope.launch(Dispatchers.IO) { ext.onVideoPlayed(playingVideo) }

        if (ext.server.offline) {
            val titleName = ext.server.name.split("/").first()
            val episodeName = ext.server.name.split("/").last()
            val directory = ani.dantotsu.download.DownloadsManager.getSubDirectory(this, ani.dantotsu.media.MediaType.ANIME, false, titleName, episodeName)
            if (directory != null) {
                val file = directory.listFiles()?.firstOrNull {
                    it.isFile && !it.name.orEmpty().contains("subtitle", ignoreCase = true) && !it.name.orEmpty().startsWith(".") &&
                    (it.name?.endsWith(".mp4", ignoreCase = true) == true ||
                     it.name?.endsWith(".mkv", ignoreCase = true) == true ||
                     it.name?.endsWith(".webm", ignoreCase = true) == true ||
                     it.name?.endsWith(".ts", ignoreCase = true) == true ||
                     it.type?.startsWith("video/") == true)
                } ?: directory.listFiles()?.firstOrNull {
                    it.isFile && !it.name.orEmpty().contains("subtitle", ignoreCase = true) && !it.name.orEmpty().startsWith(".")
                }
                if (file != null) {
                    video?.file?.url = file.uri.toString()
                }
            }
        }
        castManager.setupCastButton(
            customCastButton, media, video, subtitle, hasExtSubtitles,
            episodeTitleArr.getOrNull(currentEpisodeIndex) ?: episode.number
        )

        torrentResolveJob?.cancel()
        torrentResolveJob = null

        val currentVideo = video
        val relay = currentVideo?.let { TorrentRelayLink.parse(it.file.url) }
        if (currentVideo != null && (relay != null || ani.dantotsu.torrent.TorrentLinks.isTorrentSource(currentVideo.file.url))) {
            val torrentManager = Injekt.get<ani.dantotsu.torrent.TorrentServerManager>()
            if (torrentManager.isAvailable()) {
                // A relay link (set on this Video by the buffering dialog or the manual
                // torrent sheet) plays only while its torrent is in the session; it may
                // have been removed since, so the torrent is added again from its source.
                val url = relay?.let { torrentManager.sourceFor(it.hash) } ?: currentVideo.file.url
                val index = relay?.index ?: ani.dantotsu.torrent.TorrentLinks.fileIndex(url)
                val hash = relay?.hash ?: try {
                    if (url.startsWith("magnet:", ignoreCase = true)) torrentManager.parseMagnetHash(url) else ""
                } catch (_: Exception) { "" }

                if (hash.isNotBlank()) {
                    // Warmup in background
                    torrentManager.prebufferTorrent(url, index, currentVideo.quality.toString())

                    // Played through a copy: the episode's Video keeps its magnet, so a later
                    // play of it (replay, re-pick, copy link) still has the real source.
                    video = currentVideo.copy(file = currentVideo.file.copy(url = torrentManager.getLink(hash, index)))
                } else {
                    // http(s) .torrent or local .torrent source: resolve info-hash off the main
                    // thread so mpv gets a localhost relay URL instead of a raw .torrent file.
                    val expectedEpKey = selectedEpisodeKey()
                    torrentResolveJob = lifecycleScope.launch(Dispatchers.IO) {
                        val resolvedHash = try {
                            torrentManager.addTorrent(url, currentVideo.quality.toString(), "", "", false).hash.orEmpty()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Logger.log("PlayerActivity: failed to resolve .torrent source: ${e.message}")
                            ""
                        }
                        withContext(Dispatchers.Main) {
                            if (isFinishing || isDestroyed || selectedEpisodeKey() != expectedEpKey) return@withContext
                            if (resolvedHash.isBlank()) {
                                toast(R.string.torrent_buffering_failed)
                                return@withContext
                            }
                            torrentManager.prebufferTorrent(url, index, currentVideo.quality.toString())
                            video = currentVideo.copy(file = currentVideo.file.copy(url = torrentManager.getLink(resolvedHash, index)))
                            buildMpvPlayer(pendingOnlineRestore)
                            if (pendingOnlineRestore) {
                                subtitleManager.restoreSavedOnlineSubtitle(media.id, episode.number)
                            }
                            checkSmartDownloadAnime()
                        }
                    }
                    return
                }
            }
        }

        buildMpvPlayer(pendingOnlineRestore)
        // HOLD2 blocker 1: attach the pending restore only now that the
        // engine exists. Same Main-thread section as the peek — no
        // suspension between, so no interleave; the URL fallback path
        // captures a fresh generation inside applyOnlineSubtitleUrl.
        if (pendingOnlineRestore) {
            subtitleManager.restoreSavedOnlineSubtitle(media.id, episode.number)
        }
        // Smart-download hook. Fires per
        // playback start; the trigger itself is duplicate-guarded, so
        // re-entry (server changes, episode moves) is harmless.
        checkSmartDownloadAnime()
    }

    private fun buildMpvPlayer(pendingOnlineRestore: Boolean = false) {
        playerErrorRetryCount = 0
        applySystemBarsForOrientation()

        val selEp = media.anime?.selectedEpisode
        val cleanEp = selEp?.let { EpisodeResumeKeys.compatibleAlias(it, episodes.keys) }
        val savedMax = selEp?.let { PrefManager.getCustomVal("${media.id}_${it}_max", Long.MAX_VALUE) }
            ?.takeIf { it != Long.MAX_VALUE }
            ?: (cleanEp?.let { PrefManager.getCustomVal("${media.id}_${cleanEp}_max", Long.MAX_VALUE) }?.takeIf { it != Long.MAX_VALUE })

        val savedPosition = ani.dantotsu.media.anime.player.ResumeStart.startPosition(playbackPosition, savedMax)
        playbackPosition = savedPosition

        val speeds = PlaybackSpeedSelection.values(PrefManager.getVal(PrefName.CursedSpeeds))
        val savedSpeedIndex = PrefManager.getCustomVal("${media.id}_speed", PrefManager.getVal<Int>(PrefName.DefaultSpeed))
            .coerceIn(0, speeds.size - 1)
        val currentSpeed = speeds[savedSpeedIndex]

        // HOLD3 D4 + HOLD4 B5 fail-closed: explicit DRM signals (valid or
        // malformed) never reach MPV; only the total absence of DRM means
        // clear content.
        val drmDecision = ani.dantotsu.media.anime.player.DrmBackendPolicy.decideForVideo(
            video?.drm,
            video?.drmParseError
        ) { uuid ->
            runCatching { android.media.MediaDrm.isCryptoSchemeSupported(uuid) }.getOrDefault(false)
        }
        if (drmDecision is ani.dantotsu.media.anime.player.DrmBackendPolicy.BackendDecision.Unsupported) {
            // HOLD3 D4 fail-closed: an explicitly DRM-identified stream with
            // an unsupported/malformed configuration is NOT clear content —
            // never attempt MPV. Explicit error → toast + source picker.
            onPlayerError(
                PlaybackError(
                    category = ErrorCategory.SOURCE,
                    message = "DRM unavailable: ${drmDecision.reason}",
                    fatal = true,
                    retryable = false
                )
            )
            return
        }
        val preferDub = effectivePreferDub()
        val engine = playerManager.initPlayer(
            savedPosition,
            currentSpeed,
            object : PlaybackListener {},
            // DRM-tagged streams route to the narrow
            // Media3 DRM backend; everything else stays on MPV.
            preferDrmBackend = drmDecision is ani.dantotsu.media.anime.player.DrmBackendPolicy.BackendDecision.DrmReady,
            preferDub = preferDub
        )
        // Normalize the bound episode key to match selectedEpisodeKey() so EpisodePlaybackSession.owns()
        // never drops callbacks when an extension uses a different key format ("6" vs "06" / "6.0").
        val active = playbackSession.bind(selectedEpisodeKey() ?: selEp ?: episode.number, engine)
        engine.addListener(playbackSession.listener(active, { selectedEpisodeKey() }, this))
        videoInfo.text = video?.quality?.toString()?.takeIf { it.isNotBlank() && !it.equals("null", true) } ?: ""

        val episodeDisplayName = episodeTitleArr.getOrNull(currentEpisodeIndex) ?: episode.number
        val savedSubLang = PrefManager.getNullableCustomVal(legacySubLangKey(media.id, episode.number), null, String::class.java)
        // When restoring a saved online subtitle, skip extension subtitles and keep mpv sid=no
        // until the online subtitle attaches so both sources never dual-load.
        val request = playerManager.buildPlaybackRequest(
            video = video!!,
            subtitles = if (pendingOnlineRestore) emptyList() else extractor?.subtitles,
            startPositionMs = savedPosition,
            title = episodeDisplayName,
            seriesTitle = media.userPreferredName,
            episodeNumber = episode.number,
            coverUrl = media.cover,
            preferredSubLang = if (pendingOnlineRestore) "None" else savedSubLang,
            fallbackSubLang = if (pendingOnlineRestore) null else settingsSubtitleLanguage(),
            preferDub = preferDub,
            embedUrl = extractor?.server?.embed?.url,
            audioTracks = extractor?.audioTracks ?: emptyList(),
            // Beta03: validated extension mpv per-file options (SourceKay etc.).
            mpvFileOptions = extractor?.mpvFileOptions.orEmpty()
        )
        // Beta07 styling policy: classify playback ORIGIN (extension stream
        // vs torrent vs download vs local) and apply the resolved style
        // before loadMedia. extractor.server.offline marks download playback.
        val playbackOrigin = ani.dantotsu.media.anime.player.originFromSourceClass(
            request.sourceClass,
            isDownload = extractor?.server?.offline == true
        )
        subtitleManager.notePlaybackOrigin(playbackOrigin)
        subtitleManager.applySubtitlePreferences(playbackOrigin)
        engine.loadMedia(request)
        startTorrentBandPolling(
            if (request.sourceClass == PlaybackSourceClass.TORRENT_LOCALHOST) {
                TorrentRelayLink.parse(request.uri)
            } else {
                null
            }
        )

        // While casting, the new episode goes to the TV and the phone stays paused.
        val sentToCast = castManager.updateCurrentMedia(
            buildCastItem(episodeDisplayName), engine, video, playerManager.playbackCoordinator,
            startPositionMs = savedPosition,
        )

        // Request audio focus and start playback through the coordinator.
        // Without this, MPV auto-plays (pause=no default) but the coordinator
        // never requests audio focus, leaving the session unprotected and
        // potentially killed by Android's audio system.
        if (!sentToCast) playerManager.playbackCoordinator?.play() ?: engine.play()

        applyResizeMode(isFullscreen)
        progressManager.updateWidgetState(isExiting = false)
    }

    /**
     * The item internal cast sends to the receiver: the stream and, when the receiver can
     * show its format (WebVTT, TTML), the active server subtitle.
     */
    private fun buildCastItem(episodeDisplayName: String): androidx.media3.common.MediaItem {
        val sub = subtitle
        val subConfig = sub?.file?.url?.takeIf { it.isNotBlank() }?.let { url ->
            val mime = ani.dantotsu.media.anime.cast.CastSubtitles.mimeFor(sub.type.name, url) ?: return@let null
            androidx.media3.common.MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                .setMimeType(mime)
                .setLabel(sub.language)
                .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
                .build()
        }
        return androidx.media3.common.MediaItem.Builder()
            .setUri(video!!.file.url)
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle("${media.userPreferredName} : $episodeDisplayName")
                    .build()
            )
            .setSubtitleConfigurations(listOfNotNull(subConfig))
            .build()
    }

    private fun releasePlayer() {
        torrentResolveJob?.cancel()
        torrentResolveJob = null
        stopTorrentBandPolling()
        playerManager.playbackEngine?.let { engine ->
            isPlayerPlaying = engine.isPlaying
            playbackPosition = engine.positionMs
        }
        playbackSession.invalidate()
        gestureManager.stopTemporarySpeed()
        progressManager.resetForNewEpisode()
        aniSkipManager.stopTracking()
        progressManager.updateWidgetState(isExiting = true)
        discordManager.clear()
        playerManager.releasePlayer()
    }

    private fun sourceClick() {
        sidePanel.close()
        changingServer = true

        playerManager.playbackEngine?.let { engine ->
            saveActivePosition()
            engine.pause()
        }
        media.selected?.let { model.saveSelected(media.id, it) }
        val epNum = if (this::episode.isInitialized) episode.number else (media.anime?.selectedEpisode ?: "1")

        sidePanel.setHeaderTabs(null)
        sidePanel.contentContainer.removeAllViews()
        val selector = SelectorDialogFragment.newInstance(
            la = false,
            isDownload = false,
            episodes = arrayListOf(epNum),
            forcePicker = true
        )
        supportFragmentManager.beginTransaction()
            .replace(sidePanel.contentContainer.id, selector)
            .commit()
        sidePanel.open(getString(R.string.video), landscapeWidthDp = 300)
    }

    private fun subClick() {
        saveActivePosition()
        media.selected?.let { model.saveSelected(media.id, it) }
        sidePanel.setHeaderTabs(null)
        sidePanel.contentContainer.removeAllViews()
        supportFragmentManager.beginTransaction()
            .replace(sidePanel.contentContainer.id, SubtitleDialogFragment())
            .commit()
        sidePanel.open(getString(R.string.subtitles))
    }

    // Public contract methods
    fun requestLocalSubtitle() {
        beginChildScreen()
        getContent.launch(arrayOf("*/*"))
    }

    private fun logSubsDebug(source: String, uri: String? = null) {
        val engine = if (this::playerManager.isInitialized) playerManager.playbackEngine else null
        val engineName = engine?.javaClass?.simpleName ?: "null"
        val mime = uri?.let { ani.dantotsu.media.anime.player.DrmTransportPlan.subtitleMimeFor(it) } ?: "n/a"
        val textTracks = currentTracks.count { it.type == TrackType.SUBTITLE }
        val xmlSubViewVisible = if (this::playerView.isInitialized) {
            playerView.findViewById<View>(androidx.media3.ui.R.id.exo_subtitles)?.visibility == View.VISIBLE
        } else false
        val anySubVisible = if (this::playerView.isInitialized) playerView.isSubtitleViewVisible else false
        android.util.Log.d(
            "SubsDebug",
            "source=$source engine=$engineName uri=$uri mime=$mime textTracks=$textTracks subtitleViewVisible=$anySubVisible xmlExoSubtitlesVisible=$xmlSubViewVisible"
        )
    }

    fun applyLocalSubtitle(uri: Uri) {
        logSubsDebug("local", uri.toString())
        subtitleManager.applyLocalSubtitle(uri, media)
    }

    fun reApplyLocalSubtitle(uriString: String) {
        applyLocalSubtitle(Uri.parse(uriString))
    }

    private fun currentSubtitleEpisodeNumber(): String? =
        if (this::episode.isInitialized) episode.number else media.anime?.selectedEpisode

    fun applyOnlineSubtitle(subtitle: StremioSub, displayName: String = subtitle.lang, provider: String = "OpenSubtitles") {
        logSubsDebug("stremio/$provider", subtitle.url)
        subtitleManager.applyOnlineSubtitle(subtitle, displayName, provider, currentSubtitleEpisodeNumber())
    }

    fun applyWyzieSubtitle(subtitle: WyzieSub) {
        logSubsDebug("wyzie", subtitle.url)
        subtitleManager.applyWyzieSubtitle(subtitle, currentSubtitleEpisodeNumber())
    }

    fun applySubSourceSubtitle(sub: SubSourceSub) {
        logSubsDebug("subsource", sub.id)
        subtitleManager.applySubSourceSubtitle(sub, currentSubtitleEpisodeNumber())
    }

    fun applyOpenSubRestSubtitle(item: OpenSubRestItem) {
        logSubsDebug("opensub_rest", item.fileName.ifBlank { item.fileId.toString() })
        subtitleManager.applyOpenSubRestSubtitle(item, currentSubtitleEpisodeNumber())
    }

    fun onSelectTrack(track: PlayerTrack?, type: TrackType) {
        val engine = playerManager.playbackEngine ?: return
        when (type) {
            TrackType.AUDIO -> {
                engine.selectAudioTrack(track?.id)
                // Remembered per show; restored on the next episode, server or reopen.
                if (!themeMode && this::media.isInitialized && track != null) {
                    PrefManager.setCustomVal(audioChoiceKey(), AudioTrackChoice.encode(track))
                    PrefManager.setCustomVal(audioChoicePreferDubKey(), effectivePreferDub())
                    audioChoiceRestored = true
                }
                snackString("Audio: ${track?.name ?: "Off"}", this)
                if (resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
                    populatePortraitTrackLists()
                }
            }
            TrackType.SUBTITLE -> {
                engine.selectSubtitleTrack(track?.id)
                currentTracks = currentTracks.map { t ->
                    if (t.type == TrackType.SUBTITLE) {
                        t.copy(selected = track != null && t.id == track.id)
                    } else {
                        t
                    }
                }
                logSubsDebug("onSelectTrack(${track?.id ?: "off"})", track?.externalFilename)
                snackString("Subtitle: ${track?.name ?: "Off"}", this)
                if (resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
                    populatePortraitTrackLists()
                }
            }
            TrackType.VIDEO -> {}
        }
    }

    // PlaybackListener callbacks
    override fun onPositionChanged(positionMs: Long, durationMs: Long) {
        if (positionMs > 0L) lastPositionMs = positionMs
        if (durationMs > 0L) lastDurationMs = durationMs
        val effectiveDurationMs = if (durationMs > 0L) durationMs else lastDurationMs
        timeline.setPosition(positionMs)
        timeline.setDuration(effectiveDurationMs)
        // The loaded part of the bar: what the engine has read ahead of the playhead,
        // or the contiguous torrent pieces downloaded ahead of it when streaming a torrent.
        val engineBuffered = playerManager.playbackEngine?.bufferedPositionMs ?: positionMs
        val bufferedMs = if (activeTorrentLink != null) {
            if (positionMs < lastTorrentBandPosMs - 2_000L) {
                lastTorrentBandMs = 0L
                lastTorrentBandPosMs = positionMs
            }
            maxOf(engineBuffered, lastTorrentBandMs)
        } else {
            engineBuffered
        }
        timeline.setBufferedPosition(bufferedMs)
        exoPositionText.text = formatTime(positionMs)
        exoDurationText.text = formatTime(effectiveDurationMs)
        // Discontinuity-based Discord re-publish: only fires on real seeks, not during normal playback.
        val currentSpeed = playerManager.playbackEngine?.playbackSpeed ?: 1.0f
        if (this::episode.isInitialized && isPlayerPlaying && discordThrottle.onPlaybackPositionChanged(positionMs, currentSpeed)) {
            discordManager.updatePresence(media, episode, positionMs, durationMs, true)
        }
        if (!themeMode) updateNowPlaying(positionMs)
    }

    private fun notifyDiscordSeek(targetMs: Long) {
        if (!this::episode.isInitialized) return
        if (discordThrottle.onScrubStop(targetMs)) {
            discordManager.updatePresence(
                media,
                episode,
                targetMs,
                playerManager.playbackEngine?.durationMs ?: lastDurationMs,
                isPlayerPlaying
            )
        }
    }

    private var progressPillHideRunnable: Runnable? = null

    fun showProgressSavedBadge(episodeNumber: Int) {
        runOnUiThread {
            if (isFinishing || isDestroyed || !this::binding.isInitialized) return@runOnUiThread
            val pill = binding.progressSavedPill
            binding.progressSavedText.text = getString(R.string.progress_saved_episode, episodeNumber)
            progressPillHideRunnable?.let { pill.removeCallbacks(it) }
            pill.animate().cancel()
            pill.alpha = 0f
            pill.translationY = -24f
            pill.visibility = View.VISIBLE
            pill.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220L)
                .start()
            val hide = Runnable {
                pill.animate()
                    .alpha(0f)
                    .translationY(-16f)
                    .setDuration(200L)
                    .withEndAction { pill.visibility = View.GONE }
                    .start()
            }
            progressPillHideRunnable = hide
            pill.postDelayed(hide, 2200L)
        }
    }

    private fun stopTorrentBandPolling() {
        torrentBandJob?.cancel()
        torrentBandJob = null
        activeTorrentLink = null
        lastTorrentBandMs = 0L
        lastTorrentBandPosMs = 0L
    }

    private fun startTorrentBandPolling(link: TorrentRelayLink?) {
        stopTorrentBandPolling()
        activeTorrentLink = link
        if (link == null) return
        val torrentManager = Injekt.get<ani.dantotsu.torrent.TorrentServerManager>()
        torrentBandJob = lifecycleScope.launch {
            while (isActive) {
                if (playerView.isControllerFullyVisible &&
                    lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
                ) {
                    val engine = playerManager.playbackEngine
                    val posMs = engine?.positionMs ?: lastPositionMs
                    val durMs = engine?.durationMs?.takeIf { it > 0L } ?: lastDurationMs
                    if (durMs > 0L && posMs >= 0L) {
                        val bandMs = withContext(Dispatchers.IO) {
                            torrentManager.contiguousBufferedPositionMs(
                                hash = link.hash,
                                fileIndex = link.index,
                                positionMs = posMs,
                                durationMs = durMs,
                            )
                        }
                        val currentPos = playerManager.playbackEngine?.positionMs ?: lastPositionMs
                        if (activeTorrentLink == link && bandMs != null && kotlin.math.abs(currentPos - posMs) < 5_000L) {
                            lastTorrentBandMs = bandMs
                            lastTorrentBandPosMs = posMs
                            val engineBuffered = playerManager.playbackEngine?.bufferedPositionMs ?: currentPos
                            timeline.setBufferedPosition(maxOf(engineBuffered, bandMs))
                        }
                    }
                }
                delay(1_000L)
            }
        }
    }

    /** Looks up the show's themes (cache first) for the now-playing chip; no lookup offline. */
    private fun setupNowPlaying() {
        val view = playerView.findViewById<TextView>(R.id.exo_now_playing)
        nowPlayingView = view
        view.setOnClickListener {
            val track = nowPlayingTrack ?: return@setOnClickListener
            val fav = ThemeFavourites.toggle(media.id, media.userPreferredName, track)
            if (fav) toast(getString(R.string.theme_favourite_added))
            bindNowPlaying(track)
        }
        if (media.anime == null || PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return
        lifecycleScope.launch {
            val result = runCatching {
                ani.dantotsu.animethemes.AnimeThemes.repository.lookup(media.id, media.idMAL)
            }.getOrNull()
            val data = (result as? ani.dantotsu.animethemes.ThemesLookup.Found)?.data ?: return@launch
            nowPlayingChoices = ThemeQueue.choices(data, ani.dantotsu.animethemes.MediaThemesFragment.themePrefs())
                .map { ThemeQueue.withShow(it, media.id, media.userPreferredName) }
        }
    }

    private fun updateNowPlaying(positionMs: Long) {
        val view = nowPlayingView ?: return
        val ending = ani.dantotsu.animethemes.NowPlaying.kindAt(model.timeStamps.value, positionMs / 1000.0)
        val epNum = ani.dantotsu.animethemes.NowPlaying.episodeNumber(
            if (this::episode.isInitialized) episode.number else media.anime?.selectedEpisode
        )
        val track = if (ending == null || epNum == null || nowPlayingChoices.isEmpty()) null
        else ThemeQueue.nowPlaying(nowPlayingChoices, ending, epNum)
        if (track?.themeId != nowPlayingTrack?.themeId || (track == null) != (view.visibility != View.VISIBLE)) {
            nowPlayingTrack = track
            if (track == null) view.visibility = View.GONE else bindNowPlaying(track)
        }
    }

    private fun bindNowPlaying(track: ThemeTrack) {
        val view = nowPlayingView ?: return
        val fav = ThemeFavourites.isFavourite(track.themeId)
        view.text = ani.dantotsu.animethemes.NowPlaying.label(track)
        // Same hearts as the theme lists: tapping the chip toggles the favourite.
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(
            if (fav) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_border_24, 0, 0, 0,
        )
        view.contentDescription = view.text.toString() + ", " +
            getString(if (fav) R.string.theme_favourite_remove else R.string.theme_favourite_add)
        view.visibility = View.VISIBLE
    }

    /** The engine's current tracks, for sheets that are recreated without arguments. */
    var currentTracks: List<PlayerTrack> = emptyList()
        private set

    private fun effectivePreferDub(): Boolean =
        (if (this::media.isInitialized) {
            media.selected?.preferDub
                ?: PrefManager.getNullableCustomVal(
                    "Selected-${media.id}",
                    null,
                    ani.dantotsu.media.Selected::class.java
                )?.preferDub
        } else null) ?: PrefManager.getVal(PrefName.SettingsPreferDub)

    private fun audioChoiceKey() = "${media.id}_audio_track"
    private fun audioChoicePreferDubKey() = "${media.id}_audio_track_prefer_dub"

    /** The saved audio pick was applied (or the user picked) for the current engine. */
    private var audioChoiceRestored = false

    override fun onTracksChanged(tracks: List<PlayerTrack>) {
        currentTracks = tracks
        if (!themeMode && !audioChoiceRestored && this::media.isInitialized) {
            val saved = PrefManager.getNullableCustomVal(audioChoiceKey(), null, String::class.java)
            val preferDub = effectivePreferDub()
            // Do not let a stale manual pick saved under a different sub/dub preference override mpv alang.
            val savedPreferDub = PrefManager.getNullableCustomVal(audioChoicePreferDubKey(), null, Boolean::class.java)
            val allowRestore = savedPreferDub == preferDub || (!preferDub && savedPreferDub == null)
            if (allowRestore) {
                AudioTrackChoice.restore(tracks, saved)?.let { track ->
                    playerManager.playbackEngine?.selectAudioTrack(track.id)
                    audioChoiceRestored = true
                }
            }
        }
        val audioTracks = tracks.filter { it.type == TrackType.AUDIO }
        val subTracks = tracks.filter { it.type == TrackType.SUBTITLE }

        exoAudioTrack.isVisible = audioTracks.size > 1
        exoAudioTrack.setOnClickListener {
            sidePanel.setHeaderTabs(null)
            sidePanel.contentContainer.removeAllViews()
            supportFragmentManager.beginTransaction()
                .replace(sidePanel.contentContainer.id, TrackGroupDialogFragment.newInstance(TrackType.AUDIO))
                .commit()
            sidePanel.open(getString(R.string.audio_tracks), landscapeWidthDp = 280)
        }

        exoSubtitle.isVisible = true
        exoSubtitle.setOnClickListener {
            subClick()
        }
        if (resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT) {
            populatePortraitTrackLists()
        }
        refreshSubtitlePanels(if (this::episode.isInitialized) episode else null)
    }

    private fun refreshSubtitlePanels(currentEp: Episode?) {
        if (isFinishing || isDestroyed || supportFragmentManager.isStateSaved) return
        (supportFragmentManager.findFragmentById(R.id.portraitSubtitlesContainer) as? SubtitleDialogFragment)
            ?.refreshTracks(currentEp)
        (supportFragmentManager.findFragmentById(R.id.sidePanelContent) as? SubtitleDialogFragment)
            ?.refreshTracks(currentEp)
    }

    override fun onDurationKnown(generationId: Long, durationMs: Long) {
        if (progressManager.episodeLength <= 0f && durationMs > 0L) {
            progressManager.episodeLength = durationMs.toFloat()
            PrefManager.setCustomVal("${media.id}_${media.anime?.selectedEpisode}_max", durationMs)
        }
        checkAndLoadTimestamps()
    }

    private fun setBufferingState(buffering: Boolean) {
        isBuffering = buffering
        exoBufferingIndicator.visibility = if (buffering) View.VISIBLE else View.GONE
        exoPlay.visibility = if (buffering) View.INVISIBLE else View.VISIBLE
        if (!buffering && this::playerManager.isInitialized && playerManager.isInitialized &&
            (!this::castManager.isInitialized || !castManager.isCasting())
        ) {
            val enginePlaying = playerManager.playbackEngine?.isPlaying == true
            isPlayerPlaying = enginePlaying
            setPlayIcon(enginePlaying)
        }
    }

    override fun onPlaybackStateChanged(state: PlaybackState) {
        when (state) {
            is PlaybackState.Ready -> {
                setBufferingState(false)
                val engine = playerManager.playbackEngine
                if (engine != null && progressManager.episodeLength <= 0f && engine.durationMs > 0L) {
                    progressManager.episodeLength = engine.durationMs.toFloat()
                    PrefManager.setCustomVal("${media.id}_${media.anime?.selectedEpisode}_max", engine.durationMs)
                }
                checkAndLoadTimestamps()
                autoplayEndGate.rearm()
            }
            is PlaybackState.Buffering -> {
                setBufferingState(true)
                autoplayEndGate.rearm()
            }
            is PlaybackState.Ended -> {
                setBufferingState(false)
                val engine = playerManager.playbackEngine
                val dur = state.durationMs.takeIf { it > 0L }
                    ?: engine?.durationMs?.takeIf { it > 0L } ?: lastDurationMs
                val pos = maxOf(state.positionMs, engine?.positionMs ?: 0L, lastPositionMs)
                lastPositionMs = 0L
                lastDurationMs = 0L
                val watchThreshold = PrefManager.getVal<Float>(PrefName.WatchPercentage)

                val watchThresholdMet = dur > 0L && (pos >= (dur - 5000L) || (pos.toFloat() / dur.toFloat()) >= watchThreshold)
                // HLS playlists often report a duration longer than the media, so the file can
                // end short of it; within 5 s or the last 5 % still counts as the real end.
                val nearPhysicalEnd = dur > 0L && (pos >= (dur - 5000L) || pos.toFloat() / dur.toFloat() >= 0.95f)
                Logger.log("autoplay end: pos=$pos dur=$dur near=$nearPhysicalEnd interacted=$interacted")

                if (watchThresholdMet) {
                    progressManager.updateAniProgress(forceComplete = true)
                }
                if (nearPhysicalEnd && sleepTimer.onEpisodeEnded()) {
                    exoSleepTimer.alpha = 1f
                    toast(getString(R.string.sleep_timer_stopped))
                    return
                }
                val decision = AutoplayPolicy.decide(
                    autoPlayOn = PrefManager.getVal<Boolean>(PrefName.AutoPlay),
                    nearPhysicalEnd = nearPhysicalEnd,
                    interactedRecently = interacted
                )
                if (decision != AutoplayPolicy.Decision.NONE && autoplayEndGate.tryConsume()) {
                    if (decision == AutoplayPolicy.Decision.ADVANCE) {
                        progressManager.nextEpisode { i ->
                            changeEpisode(currentEpisodeIndex + i)
                        }
                    } else {
                        toast(getString(R.string.autoplay_cancelled))
                    }
                }
            }
            is PlaybackState.Error -> {
                setBufferingState(false)
                lastPositionMs = 0L
                lastDurationMs = 0L
                onPlayerError(state.error)
            }
            is PlaybackState.Idle -> {
                setBufferingState(false)
            }
        }
    }

    private fun checkAndLoadTimestamps() {
        val engine = playerManager.playbackEngine ?: return
        if (!aniSkipManager.isTimeStampsLoaded && PrefManager.getVal(PrefName.TimeStampsEnabled)) {
            val dur = engine.durationMs
            val extTimestamps = extractor?.server?.video?.timestamps ?: emptyList()
            // No duration gate here. Live AniSkip still
            // needs duration, but CSV/IntroDB bounded ranges may resolve
            // without it; the ViewModel dispatches per provider.
            val epString = if (this::episode.isInitialized) episode.number else (media.anime?.selectedEpisode ?: "1")
            val epNum = Regex("""\d+""").find(epString)?.value?.toIntOrNull()
                ?: epString.trim().toIntOrNull()
                ?: 1
            val epObj = if (this::episode.isInitialized) episode else null
            // One lookup per episode, and one more once the duration is known.
            val requestKey = "$epString:${dur > 0L}"
            if (aniSkipManager.timeStampsRequestKey == requestKey) return
            aniSkipManager.timeStampsRequestKey = requestKey
            lifecycleScope.launch(Dispatchers.IO) {
                model.loadTimeStamps(
                    media.idMAL,
                    epNum,
                    if (dur > 0L) dur / 1000L else 0L,
                    PrefManager.getVal(PrefName.UseProxyForTimeStamps),
                    extTimestamps,
                    episode = epObj
                )
            }
        }
    }

    /** Shown play/pause state; null until the first icon is set. */
    private var playIconPlaying: Boolean? = null

    /** Sets the play/pause icon on the main thread at once and morphs it; no-op when unchanged. */
    private fun setPlayIcon(playing: Boolean) {
        if (isDestroyed || !this::exoPlay.isInitialized || playIconPlaying == playing) return
        playIconPlaying = playing
        exoPlay.contentDescription = getString(
            if (playing) androidx.media3.ui.R.string.exo_controls_pause_description
            else androidx.media3.ui.R.string.exo_controls_play_description
        )
        val icon = AppCompatResources.getDrawable(
            this,
            if (playing) R.drawable.anim_play_to_pause else R.drawable.anim_pause_to_play
        ) ?: return
        exoPlay.setImageDrawable(icon)
        (icon as? Animatable)?.start()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        setPlayIcon(isPlaying)
        if (!isBuffering) {
            isPlayerPlaying = isPlaying
            updatePipActions(isPlaying)
            playerView.keepScreenOn = isPlaying
            if (this::episode.isInitialized && discordThrottle.onPlayPause()) {
                discordManager.updatePresence(
                    media, episode,
                    playerManager.playbackEngine?.positionMs ?: 0L,
                    playerManager.playbackEngine?.durationMs ?: 0L,
                    isPlaying
                )
            }
            updatePipParams()
        }
    }

    override fun onVideoSizeChanged(width: Int, height: Int) {
        if (width > 0 && height > 0) {
            aspectRatio = Rational(width, height)
            videoInfo.text = getString(R.string.video_quality, height)
            updatePipParams()
        }
    }

    private fun getClampedAspectRatio(ratio: Rational?): Rational {
        if (ratio == null || ratio.numerator <= 0 || ratio.denominator <= 0 || ratio.isZero || ratio.isNaN || ratio.isInfinite) {
            return Rational(16, 9)
        }
        val floatVal = ratio.toFloat()
        val minVal = 1000f / 2390f
        val maxVal = 2390f / 1000f
        return when {
            floatVal < minVal -> Rational(1000, 2390)
            floatVal > maxVal -> Rational(2390, 1000)
            else -> ratio
        }
    }

    /**
     * Picture-in-picture buttons (play/pause, seek, next).
     * Actions route strictly through stable seams — PlaybackCoordinator /
     * PlaybackEngine for transport, [changeEpisode] for episode moves. No
     * Exo internals, no Media3 session changes.
     */
    private var pipReceiver: BroadcastReceiver? = null

    private fun pipActionIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            this,
            requestCode,
            Intent(action).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun buildPipActions(isPlaying: Boolean): List<RemoteAction> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return emptyList()

        // One configured distance feeds both labels and seeks —
        // UI and behavior cannot diverge.
        val seekSec = pipSeekSeconds(PrefManager.getVal(PrefName.SeekTime))
        val rewindTitle = getString(R.string.pip_rewind, seekSec)
        val forwardTitle = getString(R.string.pip_forward, seekSec)

        val prevEpAction = RemoteAction(
            Icon.createWithResource(this, R.drawable.ic_round_skip_previous_24),
            "Previous Episode",
            "Previous Episode",
            pipActionIntent(ACTION_PIP_PREV_EP, 10)
        )
        val rewindAction = RemoteAction(
            Icon.createWithBitmap(SeekIcon.bitmap(this, seekSec, forward = false)),
            rewindTitle,
            rewindTitle,
            pipActionIntent(ACTION_PIP_REWIND, 1)
        )
        val playPauseIcon =
            if (isPlaying) R.drawable.ic_round_pause_24 else R.drawable.ic_round_play_arrow_24
        val playPauseTitle = if (isPlaying) "Pause" else "Play"
        val playPauseAction = RemoteAction(
            Icon.createWithResource(this, playPauseIcon),
            playPauseTitle,
            playPauseTitle,
            pipActionIntent(ACTION_PIP_PLAY_PAUSE, 2)
        )
        val skipAction = RemoteAction(
            Icon.createWithBitmap(SeekIcon.bitmap(this, seekSec, forward = true)),
            forwardTitle,
            forwardTitle,
            pipActionIntent(ACTION_PIP_SKIP, 3)
        )
        val nextEpAction = RemoteAction(
            Icon.createWithResource(this, R.drawable.ic_round_skip_next_24),
            "Next Episode",
            "Next Episode",
            pipActionIntent(ACTION_PIP_NEXT_EP, 20)
        )

        val maxActions = maxNumPictureInPictureActions
        return if (maxActions >= 5) {
            listOf(prevEpAction, rewindAction, playPauseAction, skipAction, nextEpAction)
        } else {
            listOf(rewindAction, playPauseAction, skipAction)
        }
    }

    /** Play state and aspect ratio last sent to the PiP window; null = send on next update. */
    private var sentPipState: Pair<Boolean, Rational>? = null

    /**
     * While in PiP, only the actions and aspect ratio change, and only when they differ from
     * what the window has: every params update makes the system re-apply the window, and a
     * pause/resume used to send three (one with a source-rect hint measured inside the small
     * window, and an auto-enter flip), which could show a broken frame on the paused surface.
     */
    private fun updatePipActions(isPlaying: Boolean = isPlayerPlaying) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode) {
            val ratio = getClampedAspectRatio(aspectRatio)
            val state = isPlaying to ratio
            if (sentPipState == state) return
            sentPipState = state
            try {
                val params = android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(ratio)
                    .setActions(buildPipActions(isPlaying))
                    .build()
                setPictureInPictureParams(params)
            } catch (e: Exception) {
                Logger.log("updatePipActions failed: ${e.message}")
            }
        }
    }

    private fun registerPipReceiver() {
        if (pipReceiver != null) return
        pipReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (!this@PlayerActivity::playerManager.isInitialized ||
                    !playerManager.isInitialized
                ) return
                val engine = playerManager.playbackEngine
                val coordinator = playerManager.playbackCoordinator
                when (intent?.action) {
                    ACTION_PIP_PREV_EP -> {
                        if (themeMode) playTheme(themeIndex - 1)
                        else if (currentEpisodeIndex > 0) changeEpisode(currentEpisodeIndex - 1)
                    }
                    ACTION_PIP_REWIND -> {
                        engine?.seekRelative(-pipSeekMs(PrefManager.getVal(PrefName.SeekTime)))
                    }
                    ACTION_PIP_PLAY_PAUSE -> {
                        // togglePlayPause posts async to the engine dispatcher,
                        // so isPlaying still reads pre-toggle here: the
                        // inversion predicts the post-toggle state and
                        // onIsPlayingChanged reconciles authoritatively.
                        coordinator?.togglePlayPause()
                        updatePipActions(!(engine?.isPlaying == true))
                    }
                    ACTION_PIP_SKIP -> {
                        engine?.seekRelative(pipSeekMs(PrefManager.getVal(PrefName.SeekTime)))
                    }
                    ACTION_PIP_NEXT_EP -> {
                        if (themeMode) playTheme(themeIndex + 1)
                        else if (this@PlayerActivity::progressManager.isInitialized) {
                            progressManager.nextEpisode { i ->
                                progressManager.updateAniProgress()
                                changeEpisode(currentEpisodeIndex + i)
                            }
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_PREV_EP)
            addAction(ACTION_PIP_REWIND)
            addAction(ACTION_PIP_PLAY_PAUSE)
            addAction(ACTION_PIP_SKIP)
            addAction(ACTION_PIP_NEXT_EP)
        }
        ContextCompat.registerReceiver(
            this,
            pipReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun unregisterPipReceiver() {
        pipReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: Exception) {
            }
            pipReceiver = null
        }
    }

    /** Before opening one of the player's own screens: no PiP for this leave. */
    private fun beginChildScreen() {
        launchingChildScreen = true
        updatePipParams()
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // The source-rect hint and auto-enter only matter for entering PiP.
            if (isInPictureInPictureMode) {
                updatePipActions(isPlayerPlaying)
                return
            }
            try {
                val clampedRatio = getClampedAspectRatio(aspectRatio)
                val builder = android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(clampedRatio)
                    .setActions(buildPipActions(isPlayerPlaying))

                val surfaceView = playerView.surfaceView
                if (surfaceView != null && surfaceView.isLaidOut) {
                    val rect = android.graphics.Rect()
                    if (surfaceView.getGlobalVisibleRect(rect) && rect.width() > 0 && rect.height() > 0) {
                        builder.setSourceRectHint(rect)
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val liveIsPlaying = if (this::playerManager.isInitialized && playerManager.isInitialized) {
                        playerManager.playbackEngine?.isPlaying == true
                    } else false
                    builder.setAutoEnterEnabled(
                        liveIsPlaying && pipEnabled && !launchingChildScreen && PrefManager.getVal(PrefName.Pip)
                    )
                }

                setPictureInPictureParams(builder.build())
            } catch (_: Exception) {}
        }
    }

    /**
     * While watching a downloaded
     * episode, queue the next one. OFF by default; duplicate-guarded
     * (downloaded check, in-progress check, queue check); enqueues through
     * [Helper.startAnimeDownloadService] so Wi-Fi gating, duplicate guards
     * and ownership semantics are inherited, never duplicated.
     */
    private fun checkSmartDownloadAnime() {
        if (!PrefManager.getVal<Boolean>(PrefName.SmartDownloadAnime)) return
        if (!this::episode.isInitialized || !this::episodeArr.isInitialized) return
        val downloadsManager = Injekt.get<DownloadsManager>()
        val isOffline = downloadsManager.queryDownload(media.mainName(), episode.number, MediaType.ANIME)
        if (!isOffline) return

        val currentIdx = episodeArr.indexOfFirst { key ->
            episodes[key]?.number == episode.number
        }
        if (currentIdx == -1 || currentIdx + 1 >= episodeArr.size) return
        val nextEpKey = episodeArr[currentIdx + 1]
        val nextEpNumber = episodes[nextEpKey]?.number ?: nextEpKey
        if (downloadsManager.queryDownload(media.mainName(), nextEpNumber, MediaType.ANIME)) return
        if (AnimeDownloader.isDownloading(media.id, nextEpNumber)) return

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val nextEpisode = episodes[nextEpKey]
                    ?: media.anime?.episodes?.getEpisode(nextEpKey) ?: return@launch
                val sourceIndex = media.selected?.sourceIndex ?: return@launch
                val serverName = media.selected?.server ?: ""
                val success = if (serverName.isNotBlank()) {
                    model.loadEpisodeSingleVideo(nextEpisode, media.selected!!, false, serverName)
                } else false

                val extractorToUse = if (success) {
                    nextEpisode.extractors?.find { it.server.name == serverName }
                        ?: nextEpisode.extractors?.firstOrNull { it.isPreferred && it.videos.isNotEmpty() }
                } else {
                    model.loadEpisodeVideos(nextEpisode, sourceIndex, false)
                    preferredPlayableFallback(nextEpisode.extractors, effectivePreferDub())
                } ?: return@launch

                val sourceName = model.watchSources?.get(sourceIndex)?.name
                val preferredResolutions = PrefManager.getPreferredDownloadResolutions(sourceName)
                val bestVideo = findBestVideoForDownload(extractorToUse.videos, preferredResolutions)
                    ?: return@launch

                val downloadVideo = if (ani.dantotsu.torrent.TorrentLinks.isTorrentSource(bestVideo.file.url)) {
                    val torrentManager = Injekt.get<ani.dantotsu.torrent.TorrentServerManager>()
                    if (!torrentManager.isAvailable()) return@launch
                    val torrentUrl = bestVideo.file.url
                    val index = ani.dantotsu.torrent.TorrentLinks.fileIndex(torrentUrl)
                    val added = torrentManager.addTorrent(
                        torrentUrl,
                        bestVideo.quality.toString(),
                        "",
                        "",
                        false,
                    )
                    val addedHash = added.hash ?: return@launch
                    val prebuf = torrentManager.prebufferWithResult(addedHash, index)
                    prebuf.lease?.close()
                    bestVideo.copy(file = bestVideo.file.copy(url = torrentManager.getLink(added, index)))
                } else {
                    bestVideo
                }

                withContext(Dispatchers.Main) {
                    Helper.startAnimeDownloadService(
                        this@PlayerActivity,
                        media.mainName(),
                        nextEpisode.number,
                        downloadVideo,
                        sourceMedia = media,
                        episodeImage = nextEpisode.thumb?.url ?: media.banner ?: media.cover
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("SmartDownloadAnime error: ${e.message}")
            }
        }
    }

    fun onPlayerError(error: PlaybackError) {
        Logger.log("Playback error: category=${error.category}, message=${error.message}")
        if (error.retryable && playerErrorRetryCount < MAX_PLAYER_ERROR_RETRIES) {
            playerErrorRetryCount++
            val engine = playerManager.playbackEngine
            val req = engine?.currentRequest
            if (req != null) {
                val currentPos = engine.positionMs
                val retryPos = if (currentPos > 0L) currentPos else req.startPositionMs
                engine.loadMedia(req.copy(startPositionMs = retryPos))
            }
        } else {
            playerErrorRetryCount = 0
            toast("Playback Error: ${error.message}")
            // The picker is a dialog fragment; after onSaveInstanceState (player in the
            // background) showing it throws. Open it when the player is back instead.
            if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                sourceClick()
            } else {
                sourcePickerPending = true
            }
        }
    }

    /** A playback error asked for the source picker while the player was not resumed. */
    private var sourcePickerPending = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode
        // Theme mode keeps playing in the background (as in onStop), so focus loss
        // (screen off, notification shade) must not pause it either.
        if (!themeMode && PrefManager.getVal(PrefName.FocusPause) && !epChanging && !inPip) {
            if (this::playerManager.isInitialized && playerManager.isInitialized) {
                playerManager.playbackCoordinator?.setLifecycleSuppressed(!hasFocus)
            }
        }
        super.onWindowFocusChanged(hasFocus)
    }

    /**
     * Screenshot button (bottom right): mpv writes the current frame, subtitles included,
     * to a temp file, which is then copied into the gallery under Pictures/Tsubaky.
     * Android 9 and older (no scoped storage) keep it in the app's own Pictures folder,
     * which needs no storage permission but doesn't show up in the gallery.
     * Names come from [ScreenshotName]: title, episode or theme, playback time.
     */
    private fun takePlayerScreenshot() {
        val engine = if (this::playerManager.isInitialized) playerManager.playbackEngine else null
        if (engine == null) {
            toast(getString(R.string.screenshot_not_ready))
            return
        }
        if (!engine.supportsScreenshot) {
            toast(getString(R.string.player_not_available_drm))
            return
        }
        val position = engine.positionMs
        val name = if (themeMode) {
            themeTracks.getOrNull(themeIndex).let { track ->
                // Radio mixes shows, so the show comes from the track when it has one.
                ani.dantotsu.media.anime.player.ScreenshotName.theme(
                    track?.showTitle?.ifBlank { null } ?: themeAnime,
                    track?.let { ThemeQueue.label(it) },
                    position,
                )
            }
        } else {
            ani.dantotsu.media.anime.player.ScreenshotName.episode(
                if (this::media.isInitialized) media.userPreferredName else null,
                if (this::episodeArr.isInitialized) episodeArr.getOrNull(currentEpisodeIndex) else null,
                position,
            )
        }
        val toGallery = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val dir = if (toGallery) java.io.File(cacheDir, "screenshots")
        else getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES)?.let { java.io.File(it, "Tsubaky") }
        if (dir == null) {
            toast(getString(R.string.screenshot_failed))
            return
        }
        val file = java.io.File(dir, name)
        engine.captureScreenshot(file) { written ->
            if (isDestroyed) return@captureScreenshot
            if (!written) {
                toast(getString(R.string.screenshot_failed))
                return@captureScreenshot
            }
            if (!toGallery) {
                toast(getString(R.string.screenshot_saved_app, file.absolutePath))
                return@captureScreenshot
            }
            lifecycleScope.launch(Dispatchers.IO) {
                val saved = copyScreenshotToGallery(file, name)
                file.delete()
                withContext(Dispatchers.Main) {
                    toast(getString(if (saved) R.string.screenshot_saved else R.string.screenshot_failed))
                }
            }
        }
    }

    /** Inserts [file] into MediaStore under Pictures/Tsubaky; the gallery renames duplicates itself. */
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun copyScreenshotToGallery(file: java.io.File, name: String): Boolean {
        val resolver = contentResolver
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Tsubaky")
            put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        } catch (e: Exception) {
            Logger.log("screenshot insert failed: ${e.message}")
            null
        } ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: throw java.io.IOException("no output stream")
            values.clear()
            values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } catch (e: Exception) {
            Logger.log("screenshot copy failed: ${e.message}")
            try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            false
        }
    }

    /** Lists only the gestures that are switched on in player settings. */
    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                sidePanel.close()
                playerView.hideController()
                val clampedRatio = getClampedAspectRatio(aspectRatio)
                val builder = android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(clampedRatio)
                    .setActions(buildPipActions(isPlayerPlaying))
                val surfaceView = playerView.surfaceView
                if (surfaceView != null && surfaceView.isLaidOut) {
                    val rect = android.graphics.Rect()
                    if (surfaceView.getGlobalVisibleRect(rect) && rect.width() > 0 && rect.height() > 0) {
                        builder.setSourceRectHint(rect)
                    }
                }
                enterPictureInPictureMode(builder.build())
            } catch (e: Exception) {
                Logger.log("enterPipMode failed: ${e.message}")
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            @Suppress("DEPRECATION")
            try {
                sidePanel.close()
                playerView.hideController()
                enterPictureInPictureMode()
            } catch (e: Exception) {
                Logger.log("enterPipMode legacy failed: ${e.message}")
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (launchingChildScreen) return
        if (pipEnabled && PrefManager.getVal(PrefName.Pip)) {
            enterPipMode()
        }
    }

    override fun onPictureInPictureUiStateChanged(pipState: android.app.PictureInPictureUiState) {
        super.onPictureInPictureUiStateChanged(pipState)
        if (Build.VERSION.SDK_INT >= 35) { // Android 15+ (VanillaIceCream)
            if (pipState.isTransitioningToPip) {
                if (this::sidePanel.isInitialized) sidePanel.close()
                playerView.hideController()
                if (this::aniSkipManager.isInitialized) {
                    aniSkipManager.hideSkipButtons()
                }
            }
        }
    }

    private var portraitTopInset = 0
    private var portraitServerLoadJob: Job? = null
    private var portraitLoadedEpKey: String? = null

    private fun applySystemBarsForOrientation(
        isLandscape: Boolean = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    ) {
        if (isLandscape) {
            hideSystemBars()
        } else {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
                show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    private fun setupPortraitUi() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.playerRootLayout) { _, insets ->
            val sysBars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            portraitTopInset = sysBars.top
            val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            if (!isLandscape) {
                binding.playerContainer.updateLayoutParams<LinearLayout.LayoutParams> {
                    topMargin = portraitTopInset
                }
            }
            binding.portraitContentContainer.setPadding(
                binding.portraitContentContainer.paddingLeft,
                binding.portraitContentContainer.paddingTop,
                binding.portraitContentContainer.paddingRight,
                navBars.bottom
            )
            insets
        }

        binding.portraitEpisodeList.layoutManager = LinearLayoutManager(this)
        binding.portraitTabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                val pos = tab?.position ?: 0
                binding.portraitEpisodeList.isVisible = pos == 0
                binding.portraitLanguagesList.isVisible = pos == 1
                binding.portraitSubtitlesContainer.isVisible = pos == 2
                if (pos == 2) ensurePortraitSubtitlesFragment()
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
        binding.portraitTabLayout.getTabAt(0)?.view?.setOnLongClickListener { v ->
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            if (binding.portraitTabLayout.selectedTabPosition != 0) {
                binding.portraitTabLayout.getTabAt(0)?.select()
            }
            showPortraitEpisodeOptions()
            true
        }
    }

    private fun ensurePortraitSubtitlesFragment() {
        if (isFinishing || isDestroyed || supportFragmentManager.isStateSaved) return
        val existing = supportFragmentManager.findFragmentById(R.id.portraitSubtitlesContainer) as? SubtitleDialogFragment
        if (existing != null) {
            existing.refreshTracks(if (this::episode.isInitialized) episode else null)
            return
        }
        supportFragmentManager.beginTransaction()
            .replace(R.id.portraitSubtitlesContainer, SubtitleDialogFragment())
            .commitAllowingStateLoss()
    }

    private fun refreshPortraitUi() {
        if (isFinishing || isDestroyed || !this::binding.isInitialized) return
        if (!this::media.isInitialized || !this::episode.isInitialized) return

        binding.portraitTitleText.text = media.userPreferredName
        binding.portraitSubTitleText.text = getString(R.string.episode_num, episode.number)

        refreshPortraitEpisodes()

        populatePortraitTrackLists()

        if (!themeMode && (episode.extractors.isNullOrEmpty() || !episode.allStreams)) {
            loadEpisodeStreamsInParallel(episode)
        }
    }

    private fun refreshPortraitEpisodes(scrollToCurrent: Boolean = false) {
        if (isFinishing || isDestroyed || !this::binding.isInitialized) return
        if (!this::media.isInitialized || !this::episode.isInitialized) return

        val selected = media.selected ?: model.loadSelected(media).also { media.selected = it }
        val layoutStyle = selected.recyclerStyle ?: PrefManager.getVal(PrefName.AnimeDefaultView)
        val reversed = selected.recyclerReversed

        // Match the landscape spinner (L873) by deduplicating episodes sharing the same number.
        val rawList = if (this::episodes.isInitialized) episodes.values.distinctBy { it.number }
        else media.anime?.episodes?.values?.distinctBy { it.number }.orEmpty()
        val epList = if (reversed) rawList.reversed() else rawList

        val screenWidthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val maxGridSize = max(4, (screenWidthDp / 100f).roundToInt().let { it - (it % 2) })
        val spanCount = when (layoutStyle) {
            1 -> 2
            2 -> maxGridSize
            else -> 1
        }

        binding.portraitEpisodeList.layoutManager = GridLayoutManager(this, spanCount)
        binding.portraitEpisodeList.adapter = PortraitEpisodeAdapter(
            episodes = epList,
            currentEpKey = episode.number,
            userProgress = media.userProgress ?: 0,
            media = media,
            layoutType = layoutStyle
        ) { selectedEp ->
            val idx = if (this::episodeArr.isInitialized) {
                episodeArr.indexOfFirst { episodes[it]?.number == selectedEp.number || it == selectedEp.number }
            } else -1
            if (idx >= 0) {
                binding.portraitTabLayout.getTabAt(1)?.select()
                changeEpisode(idx)
            }
        }

        if (scrollToCurrent) {
            val currentIdx = epList.indexOfFirst { it.number == episode.number }
            if (currentIdx >= 0) {
                binding.portraitEpisodeList.post {
                    binding.portraitEpisodeList.scrollToPosition(currentIdx)
                }
            }
        }
    }

    private fun showPortraitEpisodeOptions() {
        if (isFinishing || isDestroyed || !this::media.isInitialized || !this::episode.isInitialized) return
        val selected = media.selected ?: model.loadSelected(media).also { media.selected = it }
        if (model.watchSources == null) {
            model.watchSources = if (media.isAdult) HAnimeSources else AnimeSources
        }
        val watchSources = model.watchSources!!
        val source = selected.sourceIndex
        var metadataApi = PrefManager.getVal<Int>(PrefName.EpisodeMetadataSource)

        SourcePicker.showSourceOptionsDialog(
            context = this,
            inflater = layoutInflater,
            initialStyle = selected.recyclerStyle ?: PrefManager.getVal(PrefName.AnimeDefaultView),
            initialReversed = selected.recyclerReversed,
            supportsGrid = true,
            isLocal = media.format == "LOCAL",
            multiDownloadTitle = "Multi Episode Downloader",
            multiDownloadMessage = "Enter the number of episodes to download",
            resetProgressLabel = getString(R.string.clear_stored_episode),
            metadataApiLabel = { if (metadataApi == 0) "Kitsu" else "AniZip" },
            onToggleMetadataApi = {
                metadataApi = if (metadataApi == 0) 1 else 0
                PrefManager.setVal(PrefName.EpisodeMetadataSource, metadataApi)
                lifecycleScope.launch(Dispatchers.IO) {
                    if (metadataApi == 0 && media.anime?.kitsuEpisodes.isNullOrEmpty()) {
                        model.loadKitsuEpisodes(media)
                    } else if (metadataApi == 1 && media.anime?.anifyEpisodes.isNullOrEmpty()) {
                        model.loadAnifyEpisodes(media)
                    }
                    withContext(Dispatchers.Main) {
                        applyPortraitEpisodeMetadata(metadataApi)
                        refreshPortraitEpisodes()
                    }
                }
                if (metadataApi == 0) "Kitsu" else "AniZip"
            },
            webViewTarget = {
                if (watchSources.names.isNotEmpty() && source in 0 until watchSources.names.size) {
                    val sourceParser = watchSources[source] as? DynamicAnimeParser
                    val sourceHttp = sourceParser?.extension?.sources?.firstOrNull() as? AnimeHttpSource
                    val url = sourceHttp?.baseUrl
                    url?.let {
                        val headersMap = try {
                            sourceHttp.headers.toMultimap().mapValues { entry -> entry.value.getOrNull(0) ?: "" }
                        } catch (_: Exception) {
                            emptyMap()
                        }
                        it to headersMap
                    }
                } else null
            },
            onResetProgress = {
                SourcePicker.confirmClearLocalProgress(
                    context = this,
                    title = "Delete progress for all episodes of ${media.nameRomaji}",
                    message = "This will delete all the locally stored progress for all episodes",
                ) {
                    val prefix = "${media.id}_"
                    val regex = Regex("^${prefix}\\d+$")
                    PrefManager.getAllCustomValsForMedia(prefix)
                        .keys
                        .filter { it.matches(regex) }
                        .onEach { key -> PrefManager.removeCustomVal(key) }
                    snackString("Deleted the progress of all Episodes for ${media.nameRomaji}")
                    refreshPortraitEpisodes()
                }
            },
            onApplyLayout = { style, reversed ->
                selected.recyclerStyle = style
                selected.recyclerReversed = reversed
                media.selected = selected
                model.saveSelected(media.id, selected, media)
                refreshPortraitEpisodes(scrollToCurrent = true)
            },
            onMultiDownload = { count ->
                if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(this)) {
                    snackString(getString(R.string.download_wifi_only_warning))
                } else if (!hasDirAccess(this)) {
                    snackString(getString(R.string.download_permission_required))
                } else {
                    val allEps = media.anime?.episodes?.values?.toList().orEmpty()
                    val startIndex = ((allEps.indexOfFirst {
                        MediaNameAdapter.findEpisodeNumber(it.number)?.toInt() == media.userProgress
                    }.takeIf { it >= 0 }) ?: -1) + 1
                    val endIndex = minOf(startIndex + count, allEps.size)
                    if (startIndex in 0 until endIndex) {
                        val toDownload = ArrayList(allEps.subList(startIndex, endIndex).map { it.number })
                        model.onEpisodeClick(
                            media = media,
                            manager = supportFragmentManager,
                            isDownload = true,
                            episodes = toDownload,
                        )
                    }
                }
            },
            onRefresh = {
                applyPortraitEpisodeMetadata(metadataApi)
                refreshPortraitEpisodes()
            },
        )
    }

    private fun applyPortraitEpisodeMetadata(metadataPriority: Int) {
        if (!this::media.isInitialized || !this::episodes.isInitialized) return
        val kitsuMap = media.anime?.kitsuEpisodes ?: model.getKitsuEpisodes().value
        val anifyMap = media.anime?.anifyEpisodes ?: model.getAnifyEpisodes().value
        episodes.values.forEach { ep ->
            val applyKitsu = {
                val kitsuEp = kitsuMap?.get(ep.number) ?: kitsuMap?.getEpisode(ep.number)
                if (kitsuEp != null) {
                    ep.desc = kitsuEp.desc ?: ep.desc
                    ep.thumb = kitsuEp.thumb ?: ep.thumb
                }
            }
            val applyAniZip = {
                val anifyEp = anifyMap?.get(ep.number) ?: anifyMap?.getEpisode(ep.number)
                if (anifyEp != null) {
                    ep.desc = anifyEp.desc ?: ep.desc
                    ep.thumb = anifyEp.thumb ?: ep.thumb
                    ep.rating = anifyEp.extra?.get("rating") ?: ep.rating
                    val airDate = anifyEp.extra?.get("airDate")
                    if (!airDate.isNullOrBlank()) ep.date = airDate.substringBefore("T")
                }
            }
            if (metadataPriority == 0) {
                applyAniZip()
                applyKitsu()
            } else {
                applyKitsu()
                applyAniZip()
            }
        }
    }

    private fun populatePortraitTrackLists() {
        if (isFinishing || isDestroyed || !this::binding.isInitialized || !this::episode.isInitialized) return

        val audioServerItems = mutableListOf<PortraitTrackItem>()

        val audioTracks = currentTracks
            .filter { it.type == TrackType.AUDIO }
            // Display-only stable sort: English/Dub audio tracks first.
            .sortedBy { if (TrackGroupDialogFragment.isEnglishAudio(it.language, it.name)) 0 else 1 }
        if (audioTracks.isNotEmpty()) {
            audioServerItems.add(PortraitTrackItem.Header("Embedded Audio"))
            audioTracks.forEach { track ->
                val label = track.name?.takeIf { it.isNotBlank() }
                    ?: track.language?.takeIf { it.isNotBlank() }
                    ?: "Track #${track.id}"
                audioServerItems.add(PortraitTrackItem.EmbeddedTrack(track, label, track.selected))
            }
        }

        val extractors = episode.extractors.orEmpty()
        if (extractors.isNotEmpty()) {
            audioServerItems.add(PortraitTrackItem.Header("Available Servers & Qualities"))
            val grouped = extractors.groupBy { it.server.name.substringBefore(" - ").trim() }
            val sortedGroups = grouped.entries.sortedBy { (groupName, exts) ->
                val isEng = TrackGroupDialogFragment.isEnglishAudio(null, groupName) ||
                    exts.any { TrackGroupDialogFragment.isEnglishAudio(null, it.server.name) }
                if (isEng) 0 else 1
            }
            for ((groupName, exts) in sortedGroups) {
                val isGroupSel = exts.any { it.server.name == episode.selectedExtractor }
                val selectedVideoIdx = if (isGroupSel) episode.selectedVideo else null
                audioServerItems.add(
                    PortraitTrackItem.ServerLanguageGroup(
                        serverName = groupName,
                        extractors = exts,
                        selectedExtractor = if (isGroupSel) episode.selectedExtractor else null,
                        selectedVideoIndex = selectedVideoIdx
                    )
                )
            }
        }

        binding.portraitLanguagesList.layoutManager = GridLayoutManager(this, 2).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    val item = audioServerItems.getOrNull(position)
                    return if (item is PortraitTrackItem.Header || item is PortraitTrackItem.ServerLanguageGroup) 2 else 1
                }
            }
        }
        binding.portraitLanguagesList.adapter = PortraitLanguageAdapter(
            items = audioServerItems,
            onSelectTrack = { track -> onSelectTrack(track, TrackType.AUDIO) },
            onSelectStream = { ext, vIdx ->
                episode.selectedExtractor = ext.server.name
                episode.selectedVideo = vIdx
                PrefManager.setVal(PrefName.PreferredWatchServer, ext.server.name)
                val pos = if (this::playerManager.isInitialized) {
                    playerManager.playbackEngine?.positionMs?.takeIf { it > 0L } ?: playbackPosition
                } else playbackPosition
                saveActivePosition()
                playbackPosition = pos
                changingServer = true
                releasePlayer()
                subtitleManager.setCurrentEpisodeNumber(episode.number)
                initPlayer()
                changingServer = false
                populatePortraitTrackLists()
            },
            onSubOff = {}
        )

        refreshSubtitlePanels(episode)
    }

    private fun loadEpisodeStreamsInParallel(ep: Episode) {
        if (portraitLoadedEpKey == ep.number) return
        val link = ep.link ?: return
        val sEp = ep.sEpisode ?: return
        val sourceIndex = media.selected?.sourceIndex ?: 0
        val sourcesList = if (media.isAdult) HAnimeSources.list else AnimeSources.list
        val parser = sourcesList.getOrNull(sourceIndex)?.get?.value as? ani.dantotsu.parsers.AnimeParser ?: return

        portraitLoadedEpKey = ep.number
        portraitServerLoadJob?.cancel()
        portraitServerLoadJob = lifecycleScope.launch(Dispatchers.IO) {
            try {
                val servers = parser.loadVideoServers(link, ep.extra, sEp)
                val loadedExtractors = coroutineScope {
                    servers.map { srv ->
                        async {
                            withTimeoutOrNull(8000L) {
                                val ext = parser.getVideoExtractor(srv)
                                ext?.load()
                                ext?.takeIf { it.videos.isNotEmpty() }
                            }
                        }
                    }.awaitAll().filterNotNull()
                }
                if (loadedExtractors.isNotEmpty()) {
                    val existing = ep.extractors.orEmpty().toMutableList()
                    val seenNames = existing.mapTo(HashSet()) { it.server.name.trim().lowercase() }
                    val seenUrls = existing.flatMap { e -> e.videos.map { it.file.url.trim().substringBefore('#').lowercase() } }
                        .filterTo(HashSet()) { it.isNotEmpty() }
                    var addedAny = false
                    loadedExtractors.forEach { fresh ->
                        val nameKey = fresh.server.name.trim().lowercase()
                        val primaryUrl = fresh.videos.firstOrNull()?.file?.url?.trim()?.substringBefore('#')?.lowercase().orEmpty()
                        val dupByName = nameKey in seenNames
                        val dupByUrl = primaryUrl.isNotEmpty() && primaryUrl in seenUrls
                        if (!dupByName && !dupByUrl) {
                            existing.add(fresh)
                            seenNames.add(nameKey)
                            if (primaryUrl.isNotEmpty()) seenUrls.add(primaryUrl)
                            addedAny = true
                        }
                    }
                    ep.extractors = existing
                    ep.allStreams = true
                    if (!playerManager.isInitialized && ep.selectedExtractor.isNullOrBlank()) {
                        val prefServer = PrefManager.getVal<String>(PrefName.PreferredWatchServer)
                        val pick = existing.find { it.server.name == prefServer && it.videos.isNotEmpty() }
                            ?: preferredPlayableFallback(existing, effectivePreferDub())
                            ?: existing.firstOrNull()
                        if (pick != null) {
                            ep.selectedExtractor = pick.server.name
                            ep.selectedVideo = 0
                        }
                    }
                    if (addedAny) {
                        withContext(Dispatchers.Main) {
                            if (!isFinishing && !isDestroyed && this@PlayerActivity::episode.isInitialized && episode.number == ep.number) {
                                populatePortraitTrackLists()
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("PlayerActivity portrait server load error: ${e.message}")
            }
        }
    }

    private var landscapeTimeRow: LinearLayout? = null
    private var landscapeRotateParent: LinearLayout? = null
    private var landscapeRotateIndex: Int = 1

    private fun applyBottomRowForOrientation(isLandscape: Boolean) {
        if (!this::exoPositionText.isInitialized || !this::exoDurationText.isInitialized ||
            !this::timeline.isInitialized || !this::exoRotate.isInitialized
        ) return
        val timelineCont = playerView.findViewById<LinearLayout>(R.id.exo_timeline_cont) ?: return

        if (landscapeTimeRow == null) {
            landscapeTimeRow = exoPositionText.parent as? LinearLayout
        }
        if (landscapeRotateParent == null) {
            val parent = exoRotate.parent as? LinearLayout
            if (parent != null && parent !== timelineCont) {
                landscapeRotateParent = parent
                landscapeRotateIndex = parent.indexOfChild(exoRotate).coerceAtLeast(0)
            }
        }

        val timeRow = landscapeTimeRow
        val rotateParent = landscapeRotateParent

        if (!isLandscape) {
            if (exoPositionText.parent === timelineCont) {
                exoRotate.isVisible = true
                return
            }
            (exoPositionText.parent as? ViewGroup)?.removeView(exoPositionText)
            (exoDurationText.parent as? ViewGroup)?.removeView(exoDurationText)
            (timeline.parent as? ViewGroup)?.removeView(timeline)
            (exoRotate.parent as? ViewGroup)?.removeView(exoRotate)

            timeRow?.isVisible = false
            timelineCont.orientation = LinearLayout.HORIZONTAL
            timelineCont.gravity = Gravity.CENTER_VERTICAL
            timelineCont.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                marginStart = 8.toPx
                marginEnd = 4.toPx
                bottomMargin = 4.toPx
            }

            exoPositionText.textSize = 12f
            exoPositionText.setPadding(0, 0, 6.toPx, 0)
            timelineCont.addView(
                exoPositionText,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            timelineCont.addView(
                timeline,
                LinearLayout.LayoutParams(0, 24.toPx, 1f)
            )
            exoDurationText.textSize = 12f
            exoDurationText.setPadding(6.toPx, 0, 2.toPx, 0)
            timelineCont.addView(
                exoDurationText,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            exoRotate.setPadding(8.toPx, 8.toPx, 8.toPx, 8.toPx)
            exoRotate.isVisible = true
            timelineCont.addView(
                exoRotate,
                LinearLayout.LayoutParams(40.toPx, 40.toPx)
            )
        } else {
            if (exoPositionText.parent === timeRow && exoRotate.parent === rotateParent) {
                exoRotate.isVisible = true
                exoRotate.setPadding(6.toPx, 6.toPx, 6.toPx, 6.toPx)
                return
            }
            (exoPositionText.parent as? ViewGroup)?.removeView(exoPositionText)
            (exoDurationText.parent as? ViewGroup)?.removeView(exoDurationText)
            (timeline.parent as? ViewGroup)?.removeView(timeline)
            (exoRotate.parent as? ViewGroup)?.removeView(exoRotate)

            timelineCont.orientation = LinearLayout.VERTICAL
            timelineCont.gravity = Gravity.NO_GRAVITY
            timelineCont.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                marginStart = 8.toPx
                marginEnd = 8.toPx
                bottomMargin = 36.toPx
            }

            if (timeRow != null) {
                exoPositionText.textSize = 14f
                exoPositionText.setPadding(0, 0, 0, 0)
                timeRow.addView(
                    exoPositionText,
                    0,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )
                exoDurationText.textSize = 14f
                exoDurationText.setPadding(0, 0, 0, 0)
                val durIdx = 2.coerceAtMost(timeRow.childCount)
                timeRow.addView(
                    exoDurationText,
                    durIdx,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )
                timeRow.isVisible = true
            }
            timelineCont.addView(
                timeline,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 24.toPx)
            )
            if (rotateParent != null) {
                exoRotate.setPadding(6.toPx, 6.toPx, 6.toPx, 6.toPx)
                exoRotate.isVisible = true
                val rotIdx = landscapeRotateIndex.coerceAtMost(rotateParent.childCount)
                rotateParent.addView(
                    exoRotate,
                    rotIdx,
                    LinearLayout.LayoutParams(48.toPx, 48.toPx)
                )
            }
        }
    }

    private fun updateOrientationUi(isLandscape: Boolean) {
        val playCard = if (this::exoPlay.isInitialized) exoPlay.parent as? View else null
        val prevCard = playerView.findViewById<View>(R.id.exo_prev_ep)?.parent as? View
        val nextCard = playerView.findViewById<View>(R.id.exo_next_ep)?.parent as? View
        val skipCard = playerView.findViewById<View>(R.id.exo_skip)
        val backBtn = playerView.findViewById<ImageButton>(R.id.exo_back)
        val videoInfo = playerView.findViewById<View>(R.id.exo_video_info)
        val lockBtn = playerView.findViewById<View>(R.id.exo_lock)
        val topCont = playerView.findViewById<LinearLayout>(R.id.exo_top_cont)
        val topActions = playerView.findViewById<View>(R.id.exo_top_actions)
        val bottomCont = playerView.findViewById<View>(R.id.exo_bottom_cont)
        val controllerMargin = playerView.findViewById<View>(R.id.exo_controller_margin)
        val epSpinner = playerView.findViewById<View>(R.id.exo_ep_sel)
        val titleView = playerView.findViewById<TextView>(R.id.exo_anime_title)

        if (!isLandscape) {
            val h = resources.displayMetrics.widthPixels * 9 / 16
            binding.playerContainer.updateLayoutParams<LinearLayout.LayoutParams> {
                width = ViewGroup.LayoutParams.MATCH_PARENT
                height = h
                weight = 0f
                topMargin = portraitTopInset
            }
            binding.portraitContentContainer.isVisible = true
            if (this::sidePanel.isInitialized && sidePanel.isOpen) {
                sidePanel.close()
            }
            applySystemBarsForOrientation(false)

            controllerMargin?.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = 0
                marginStart = 0
                marginEnd = 0
            }
            topCont?.setPadding(4.toPx, 4.toPx, 4.toPx, 0)
            topCont?.gravity = Gravity.CENTER_VERTICAL
            backBtn?.updateLayoutParams<ViewGroup.LayoutParams> { width = 40.toPx; height = 40.toPx }
            epSpinner?.isVisible = false
            titleView?.apply {
                isSingleLine = true
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                textSize = 14f
                alpha = 1f
                updateLayoutParams<ViewGroup.MarginLayoutParams> { marginEnd = 8.toPx }
            }
            playerView.findViewById<View>(R.id.exo_now_playing)?.isVisible = false
            topActions?.isVisible = false
            videoInfo?.isVisible = false
            prevCard?.isVisible = false
            nextCard?.isVisible = false
            playCard?.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                width = 56.toPx
                height = 56.toPx
                marginStart = 0
                marginEnd = 0
            }
            applyBottomRowForOrientation(false)
            bottomCont?.isVisible = false
            refreshPortraitUi()
            return
        }

        binding.playerContainer.updateLayoutParams<LinearLayout.LayoutParams> {
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = 0
            weight = 1f
            topMargin = 0
        }
        binding.portraitContentContainer.isVisible = false
        applySystemBarsForOrientation(true)

        bottomCont?.isVisible = true
        applyBottomRowForOrientation(true)
        topCont?.setPadding(8.toPx, 8.toPx, 8.toPx, 8.toPx)
        topCont?.gravity = Gravity.TOP
        epSpinner?.isVisible = true
        titleView?.apply {
            isSingleLine = false
            maxLines = Int.MAX_VALUE
            ellipsize = null
            textSize = 12f
            alpha = 0.75f
            updateLayoutParams<ViewGroup.MarginLayoutParams> { marginEnd = 48.toPx }
        }
        topActions?.isVisible = true
        prevCard?.isVisible = true
        nextCard?.isVisible = true

        playerView.findViewById<View>(R.id.exo_cast)?.isVisible = true
        if (this::exoPip.isInitialized) exoPip.isVisible = true
        if (this::exoSleepTimer.isInitialized) exoSleepTimer.isVisible = true
        playerView.findViewById<View>(R.id.exo_theme_repeat)?.isVisible = true
        if (this::exoScreenshot.isInitialized) exoScreenshot.isVisible = true
        if (this::exoSkipOpEd.isInitialized) exoSkipOpEd.isVisible = true
        if (this::exoScreen.isInitialized) exoScreen.isVisible = true
        lockBtn?.isVisible = true
        videoInfo?.isVisible = true

        if (this::exoSettings.isInitialized) exoSettings.isVisible = true
        if (this::exoSource.isInitialized) exoSource.isVisible = true
        if (this::exoSubtitle.isInitialized) exoSubtitle.isVisible = true
        if (this::exoSpeed.isInitialized) exoSpeed.isVisible = true
        if (this::exoRotate.isInitialized) {
            exoRotate.isVisible = true
            exoRotate.setPadding(6.toPx, 6.toPx, 6.toPx, 6.toPx)
        }

        backBtn?.updateLayoutParams<ViewGroup.LayoutParams> { width = 48.toPx; height = ViewGroup.LayoutParams.MATCH_PARENT }
        playCard?.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            width = 80.toPx
            height = 80.toPx
            marginStart = 48.toPx
            marginEnd = 48.toPx
        }
        prevCard?.updateLayoutParams<ViewGroup.LayoutParams> { width = 64.toPx; height = 64.toPx }
        nextCard?.updateLayoutParams<ViewGroup.LayoutParams> { width = 64.toPx; height = 64.toPx }
        skipCard?.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = 0 }
        if (this::exoSettings.isInitialized) exoSettings.updateLayoutParams<ViewGroup.LayoutParams> { width = 48.toPx; height = 48.toPx }
        if (this::exoSource.isInitialized) exoSource.updateLayoutParams<ViewGroup.LayoutParams> { width = 48.toPx; height = 48.toPx }
        if (this::exoSubtitle.isInitialized) exoSubtitle.updateLayoutParams<ViewGroup.LayoutParams> { width = 48.toPx; height = 48.toPx }
        if (this::exoRotate.isInitialized) exoRotate.updateLayoutParams<ViewGroup.LayoutParams> { width = 48.toPx; height = 48.toPx }
        if (this::gestureManager.isInitialized) gestureManager.checkNotch()
    }

    // configChanges includes orientation, so rotation does not recreate the
    // activity: re-read the cutout and redo the notch margins here, otherwise
    // the portrait margins from start-up stay until the controls are toggled.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        updateOrientationUi(isLandscape)
        if (this::sidePanel.isInitialized && sidePanel.isOpen) {
            setSidePanelChromeHidden(isLandscape)
        }
        if (!this::gestureManager.isInitialized) return
        window.decorView.post {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val rect = window.decorView.rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull()
                if (rect != null) {
                    gestureManager.updateNotchHeight(min(rect.width(), rect.height()))
                    return@post
                }
            }
            gestureManager.checkNotch()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        sentPipState = null
        if (isInPictureInPictureMode) {
            if (this::sidePanel.isInitialized) sidePanel.close()
            if (this::playerManager.isInitialized && playerManager.isInitialized) {
                playerManager.playbackCoordinator?.setLifecycleSuppressed(false)
            }
            playerView.hideController()
            registerPipReceiver()
            updatePipActions(isPlayerPlaying)
            // Auto-skip and progress tracking keep running in PiP; only the skip button
            // is kept off the small window.
            if (this::aniSkipManager.isInitialized) {
                aniSkipManager.hideSkipButtons()
                aniSkipManager.buttonsSuppressed = true
            }
        } else {
            // PiP closed while the activity is no longer visible: the user swiped the window
            // away (or tapped its close button), not "expand". Pause and keep the player, like
            // YouTube: opening the app again shows it paused where it was. Before, the sound
            // kept going with no window, because onStop ran while still in PiP and skipped its pause.
            if (this::aniSkipManager.isInitialized) aniSkipManager.buttonsSuppressed = false
            if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                unregisterPipReceiver()
                if (this::playerManager.isInitialized && playerManager.isInitialized) {
                    // through the coordinator, so coming back doesn't resume by itself
                    playerManager.playbackCoordinator?.pause() ?: playerManager.playbackEngine?.pause()
                }
                // The player now sits in its own task behind everything; the next time the
                // app is opened, App brings that task forward instead of the details page.
                if (!isFinishing && ani.dantotsu.App.instance?.mFTActivityLifecycleCallbacks?.inBackground == true) {
                    hiddenPlayerTaskId = taskId
                    showControlsOnResume = true
                }
                return
            }
            unregisterPipReceiver()
            applySystemBarsForOrientation()
            if (!themeMode && this::aniSkipManager.isInitialized && PrefManager.getVal(PrefName.TimeStampsEnabled)) {
                aniSkipManager.startTracking()
            }
            if (!themeMode && this::progressManager.isInitialized) {
                progressManager.startTracking()
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        if (themeMode) return
        if (this::aniSkipManager.isInitialized) {
            aniSkipManager.startTracking()
        }
        if (this::progressManager.isInitialized) {
            progressManager.startTracking()
        }
    }

    override fun onResume() {
        super.onResume()
        launchingChildScreen = false
        if (sourcePickerPending) {
            sourcePickerPending = false
            if (!themeMode) sourceClick()
        }
        applySystemBarsForOrientation()
        if (this::playerManager.isInitialized && playerManager.isInitialized) {
            playerManager.playbackCoordinator?.setLifecycleSuppressed(false)
        }
        // onPause stopped these, and a pause without a stop (split screen, a dialog activity
        // on top) never reaches onStart.
        if (!themeMode) {
            if (this::aniSkipManager.isInitialized) aniSkipManager.startTracking()
            if (this::progressManager.isInitialized) progressManager.startTracking()
        }
        updatePipParams()
        if (showControlsOnResume) {
            showControlsOnResume = false
            playerView.showController()
        }
    }

    private var showControlsOnResume = false

    override fun onPause() {
        super.onPause()
        // Entering PiP pauses the activity, but playback goes on in the small window.
        val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode
        if (inPip) return
        // Leaving the player: stop the sound now, not after the exit animation (onStop).
        if (isFinishing) {
            // a theme still loading must not start once the screen is gone
            themeJob?.cancel()
            themeRadioJob?.cancel()
            if (this::playerManager.isInitialized && playerManager.isInitialized) {
                playerManager.playbackEngine?.pause()
            }
        }
        if (this::aniSkipManager.isInitialized) {
            aniSkipManager.stopTracking()
        }
        if (this::progressManager.isInitialized) {
            progressManager.stopTracking()
        }
    }

    override fun onStop() {
        super.onStop()
        val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode
        // Closing the PiP window skips onPause; the trackers stop here (onStart restarts them).
        if (!inPip) {
            if (this::sidePanel.isInitialized) sidePanel.close()
            if (this::aniSkipManager.isInitialized) aniSkipManager.stopTracking()
            if (this::progressManager.isInitialized) progressManager.stopTracking()
            if (!themeMode && this::discordManager.isInitialized) {
                discordManager.clear()
            }
        }
        // Theme mode keeps playing in the background (AnimePlayerService); episodes pause.
        if (!themeMode && this::playerManager.isInitialized && playerManager.isInitialized && !inPip) {
            playerManager.playbackCoordinator?.setLifecycleSuppressed(true)
        }
        if (!themeMode && this::playerManager.isInitialized && playerManager.isInitialized) {
            saveActivePosition()
            if (this::progressManager.isInitialized) {
                progressManager.updateAniProgress()
            }
        }
    }


    @SuppressLint("UnsafeIntentLaunch")
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // back from a closed PiP: keep this player as it is
        if (intent.getBooleanExtra(EXTRA_RETURN_TO_PLAYER, false)) return
        finishAndRemoveTask()
        startActivity(intent)
    }

    private fun markAutoplayInteraction() {
        interacted = true
        autoplayIdleHandler.removeCallbacks(autoplayIdleReset)
        autoplayIdleHandler.postDelayed(autoplayIdleReset, AutoplayPolicy.IDLE_TIMEOUT_MS)
    }

    private fun showSleepTimerDialog() {
        val now = java.lang.System.currentTimeMillis()
        val choices = SleepTimer.CHOICES_MINUTES
        val labels = choices.map {
            when {
                it == 0 -> getString(R.string.sleep_timer_off)
                it < 0 -> getString(R.string.sleep_timer_end_of_episode)
                else -> getString(R.string.sleep_timer_minutes, it)
            }
        }
        val current = sleepTimer.checkedChoice()
        val title = when (sleepTimer.mode) {
            SleepTimer.Mode.Off -> getString(R.string.sleep_timer)
            SleepTimer.Mode.EndOfEpisode -> getString(R.string.sleep_timer_title_episode)
            is SleepTimer.Mode.At -> getString(R.string.sleep_timer_title_remaining, sleepTimer.remainingMinutes(now) ?: 0)
        }
        sidePanel.openChoices(
            title = title,
            options = labels.map { ani.dantotsu.settings.rows.ChoiceOption(it) },
            selected = current
        ) { i ->
            val minutes = choices[i]
            sleepTimerHandler.removeCallbacks(sleepTimerFire)
            when {
                minutes == 0 -> {
                    sleepTimer.cancel()
                    toast(getString(R.string.sleep_timer_cancelled))
                }
                minutes < 0 -> {
                    sleepTimer.setEndOfEpisode()
                    toast(getString(R.string.sleep_timer_set_episode))
                }
                else -> {
                    sleepTimer.setMinutes(minutes, java.lang.System.currentTimeMillis())
                    sleepTimerHandler.postDelayed(sleepTimerFire, minutes * 60_000L)
                    toast(getString(R.string.sleep_timer_set_minutes, minutes))
                }
            }
            exoSleepTimer.alpha = if (sleepTimer.mode == SleepTimer.Mode.Off) 1f else 0.6f
        }
    }

    override fun onDestroy() {
        if (hiddenPlayerTaskId == taskId) hiddenPlayerTaskId = null
        if (isFinishing) {
            ani.dantotsu.animethemes.ThemeRadioSession.stop()
            // Leaving the player: torrents nothing streams any more are removed after a
            // short grace (an immediate reopen keeps its torrent), instead of downloading
            // and uploading in the background service until the app is swiped away.
            val torrentManager = Injekt.get<ani.dantotsu.torrent.TorrentServerManager>()
            if (torrentManager.isRunning()) {
                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    kotlinx.coroutines.delay(25_000L)
                    torrentManager.removeIdleTorrents()
                }
            }
        }
        sleepTimerHandler.removeCallbacks(sleepTimerFire)
        autoplayIdleHandler.removeCallbacks(autoplayIdleReset)
        unregisterPipReceiver()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        orientationListener?.disable()
        val stoppedExtractor = extractor
        val stoppedVideo = video
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                stoppedExtractor?.onVideoStopped(stoppedVideo)
            } catch (_: Exception) {}
        }
        themeJob?.cancel()
        themeRadioJob?.cancel()
        stopTorrentBandPolling()
        if (themeMode) {
            AnimePlayerService.stop(this)
            if (this::playerManager.isInitialized && playerManager.isInitialized) playerManager.releasePlayer()
        } else if (this::playerManager.isInitialized && playerManager.isInitialized) {
            if (this::progressManager.isInitialized) {
                progressManager.updateAniProgress()
            }
            val episodeId = "${if (this::media.isInitialized) media.id else ""}-${if (this::media.isInitialized) media.anime?.selectedEpisode ?: "" else ""}"
            if (this::subtitleManager.isInitialized) {
                subtitleManager.clearTransientSubtitleCache(episodeId)
            }
            releasePlayer()
        }
        if (this::castManager.isInitialized) {
            castManager.release()
        }
        super.onDestroy()
    }

    private fun setupThemeMode() {
        themeTracks = intent.getStringExtra(EXTRA_THEMES)?.let { json ->
            runCatching { Mapper.json.decodeFromString(ListSerializer(ThemeTrack.serializer()), json) }.getOrNull()
        }.orEmpty()
        if (themeTracks.isEmpty()) {
            finish()
            return
        }
        themeRadio = intent.getBooleanExtra(EXTRA_THEME_RADIO, false)
        themeForceVideo = intent.getBooleanExtra(EXTRA_THEME_FORCE_VIDEO, false)
        themeAnime = intent.getStringExtra(EXTRA_THEME_ANIME).orEmpty()
        title = themeAnime
        animeTitle.text = themeAnime
        videoInfo = playerView.findViewById(R.id.exo_video_info)
        // Episode-only controls.
        listOf<View>(
            exoSource, exoSubtitle, exoAudioTrack, exoSettings,
            exoSkipOpEd, customCastButton, skipTimeButton, exoSkip
        ).forEach { it.visibility = View.GONE }
        // The sleep timer stays (wired before theme mode branches off): useful with
        // background theme audio; "end of episode" stops after the current theme.

        // Repeat: tap cycles off -> repeat the list -> repeat this theme. Dimmed when off.
        playerView.findViewById<ImageButton>(R.id.exo_theme_repeat).apply {
            visibility = View.VISIBLE
            fun show() {
                setImageResource(
                    if (themeRepeat == ThemeRepeat.ONE) R.drawable.ic_round_repeat_one_24
                    else R.drawable.ic_round_repeat_24
                )
                alpha = if (themeRepeat == ThemeRepeat.OFF) 0.6f else 1f
                contentDescription = getString(
                    when (themeRepeat) {
                        ThemeRepeat.OFF -> R.string.theme_repeat_off
                        ThemeRepeat.ALL -> R.string.theme_repeat_all
                        ThemeRepeat.ONE -> R.string.theme_repeat_one
                    }
                )
            }
            show()
            setOnClickListener {
                themeRepeat = ThemeRepeat.entries[(themeRepeat.ordinal + 1) % ThemeRepeat.entries.size]
                show()
                snackString(contentDescription.toString())
            }
        }

        // Playback speed works for themes too. The episode setup that normally wires it
        // is skipped in theme mode, so it gets its own handler; the speed holds for the queue.
        val speeds = PlaybackSpeedSelection.values(PrefManager.getVal(PrefName.CursedSpeeds))
        // Themes start at 1x (the episode default speed is not applied to them).
        var themeSpeed = speeds.indexOf(1f).coerceAtLeast(0)
        exoSpeed.visibility = View.VISIBLE
        exoSpeed.setOnClickListener {
            playerView.hideController()
            sidePanel.openChoices(
                title = getString(R.string.speed),
                options = speeds.map { ani.dantotsu.settings.rows.ChoiceOption(PlayerDisplayFormat.speed(it)) },
                selected = themeSpeed,
            ) { i ->
                themeSpeed = i
                playerManager.playbackEngine?.setPlaybackSpeed(speeds.getOrNull(i) ?: 1f)
            }
        }

        themeFailedPanel = playerView.findViewById(R.id.exo_theme_failed)
        themeCenter = playerView.findViewById(R.id.exo_center_cont)
        playerView.findViewById<View>(R.id.exo_theme_retry).setOnClickListener { playTheme(themeIndex) }
        playerView.findViewById<View>(R.id.exo_theme_skip).setOnClickListener { playTheme(themeIndex + 1) }

        themeFavourite = playerView.findViewById(R.id.exo_theme_favourite)
        themeFavourite.visibility = View.VISIBLE
        themeFavourite.setOnClickListener {
            val track = themeTracks.getOrNull(themeIndex) ?: return@setOnClickListener
            ThemeFavourites.toggle(track.mediaId, track.showTitle.ifBlank { themeAnime }, track)
            bindThemeButtons(animate = true)
        }

        themeAdapter = NoPaddingArrayAdapter(this, R.layout.item_dropdown, ArrayList(themeTracks.map { ThemeQueue.label(it) }))
        episodeTitle.adapter = themeAdapter
        episodeTitle.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, position: Int, p3: Long) {
                if (position != themeIndex) playTheme(position)
            }
            override fun onNothingSelected(parent: AdapterView<*>) {}
        }
        exoNext = playerView.findViewById(R.id.exo_next_ep)
        exoNext.setOnClickListener { playTheme(themeIndex + 1) }
        exoPrev = playerView.findViewById(R.id.exo_prev_ep)
        exoPrev.setOnClickListener { playTheme(themeIndex - 1) }

        isFullscreen = PrefManager.getVal(PrefName.Resize)
        exoScreen.setOnClickListener {
            isFullscreen = (isFullscreen + 1) % 3
            applyResizeMode(isFullscreen)
        }
        // The session lists the themes, so the notification and lock screen get previous/next.
        playerManager.mediaQueue = object : ani.dantotsu.media.anime.player.MediaQueue {
            override val titles get() = themeTracks.map { ThemeQueue.label(it) }
            override val currentIndex get() = themeIndex
            override fun skipTo(index: Int) = playTheme(index)
        }
        playTheme(intent.getIntExtra(EXTRA_THEME_START, 0).coerceIn(0, themeTracks.lastIndex))
    }

    /**
     * Theme mode keeps playing with the screen off or the app in the background: the
     * session goes to [AnimePlayerService], which shows the media notification. Tapping
     * it brings the app's task back without a new intent (onNewIntent restarts the player).
     */
    private fun startThemeService() {
        val session = playerManager.mediaSession ?: return
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            session.setSessionActivity(
                android.app.PendingIntent.getActivity(
                    this, 0, launch,
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
        }
        AnimePlayerService.start(this, session)
    }

    /** Where the queue goes when a theme ends on its own; past the end means stop. */
    private fun nextThemeIndex(): Int = when (themeRepeat) {
        ThemeRepeat.ONE -> themeIndex
        // Radio keeps adding themes past the end, so "repeat all" only wraps a fixed list.
        ThemeRepeat.ALL -> if (themeIndex >= themeTracks.lastIndex && !themeRadio) 0 else themeIndex + 1
        ThemeRepeat.OFF -> themeIndex + 1
    }

    private fun bindThemeButtons(animate: Boolean = false) {
        val track = themeTracks.getOrNull(themeIndex) ?: return
        val fav = ThemeFavourites.isFavourite(track.themeId)
        ani.dantotsu.others.applyFavouriteHeart(
            view = themeFavourite,
            fav = fav,
            animate = animate,
            inactiveColor = android.graphics.Color.WHITE,
        )
        getString(if (fav) R.string.theme_favourite_remove else R.string.theme_favourite_add).let {
            themeFavourite.contentDescription = it
            themeFavourite.tooltipText = it
        }
    }

    private fun showThemeFailed(show: Boolean) {
        themeFailedPanel.visibility = if (show) View.VISIBLE else View.GONE
        themeCenter.visibility = if (show) View.INVISIBLE else View.VISIBLE
        if (show) playerView.showController()
    }

    /**
     * Starts theme [index] at its first attempt, or at [attempt] when retrying it.
     * Network attempts are checked with a one-byte request first, so a dead or
     * rate-limiting CDN shows up in seconds instead of after mpv's 20 s timeout.
     */
    private fun playTheme(index: Int, attempt: Int = 0, startMs: Long = 0L) {
        sidePanel.close()
        if (index == themeTracks.size && themeRadio) return radioNext(play = true)
        if (index !in themeTracks.indices) return
        themeJob?.cancel()
        showThemeFailed(false)
        val newTheme = attempt == 0 && (index != themeIndex || themePlan.isEmpty() || startMs == 0L)
        themeIndex = index
        themeAttempt = attempt
        if (attempt == 0) themeLastPositionMs = startMs
        val track = themeTracks[index]
        if (episodeTitle.selectedItemPosition != index) episodeTitle.setSelection(index)
        animeTitle.text = track.showTitle.ifBlank { themeAnime }
        bindThemeButtons()
        if (themeRadio && index >= themeTracks.lastIndex) radioNext(play = false)
        themeJob = lifecycleScope.launch {
            if (attempt == 0) {
                // Audio only is chosen in the theme lists (Themes tab, Themes screen),
                // unless the user explicitly tapped "Watch video" from the audio player.
                val audioOnly = !themeForceVideo && PrefManager.getVal<Boolean>(PrefName.AnimeThemesAudioOnly)
                val (savedAudio, savedVideo) = withContext(Dispatchers.IO) {
                    runCatching {
                        val downloads = ThemeDownloads(this@PlayerActivity)
                        downloads.savedUri(track, ThemeFileKind.AUDIO)?.toString() to
                            downloads.savedUri(track, ThemeFileKind.VIDEO)?.toString()
                    }.getOrDefault(null to null)
                }
                val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode) || !isOnline(this@PlayerActivity)
                val sources = ThemeQueue.sources(track, audioOnly, savedAudio, savedVideo, offline)
                if (newTheme && ThemeQueue.audioMissing(audioOnly, sources, savedAudio)) {
                    toast(getString(R.string.theme_no_audio, track.tag))
                }
                Logger.log("AnimeThemes: ${track.tag} audioOnly=$audioOnly first=${sources.firstOrNull()?.substringAfterLast('/')} of ${sources.size}")
                themePlan = ThemeQueue.attempts(sources)
            }
            val next = themePlan.getOrNull(attempt) ?: return@launch showThemeFailed(true)
            setThemeStatus(next, null)
            if (ThemeReach.needsCheck(next.url)) {
                val reach = ThemeReach.check(next.url, defaultHeaders)
                if (reach != ThemeReachResult.Ok) return@launch onThemeFailed("check: $reach", reach)
            }
            if (!(this@PlayerActivity::playerManager.isInitialized && playerManager.isInitialized)) {
                // Nothing plays yet: when the player was left while the first theme was still
                // loading, the media service can't start from the background, so it would play
                // with no notification to stop it. Start once the player is on screen again.
                lifecycle.withStarted { }
            }
            // Back while the theme was still loading: the screen is closing but still "started"
            // until its exit ends, and a theme started now would keep playing with no screen.
            if (isFinishing || isDestroyed) return@launch
            loadTheme(track, next.url, themeLastPositionMs)
        }
    }

    private fun setThemeStatus(attempt: ThemeQueue.Attempt, reach: ThemeReachResult?) {
        val n = themePlan.indexOf(attempt).coerceAtLeast(0) + 1
        val total = themePlan.size
        videoInfo.text = when {
            reach is ThemeReachResult.RateLimited -> getString(R.string.theme_status_rate_limited, reach.retryAfterS)
            reach is ThemeReachResult.HttpError && reach.code > 0 -> getString(R.string.theme_status_http, reach.code, n, total)
            reach == ThemeReachResult.Unreachable -> getString(R.string.theme_status_unreachable, n, total)
            !ThemeReach.needsCheck(attempt.url) -> getString(R.string.theme_status_saved)
            else -> getString(R.string.theme_status_connecting, n, total)
        }
    }

    private fun loadTheme(track: ThemeTrack, url: String, startMs: Long) {
        // One player for the whole queue: the next theme loads into the running engine,
        // so the media session (and its notification) stays the same.
        val running = playerManager.playbackEngine.takeIf { playerManager.isInitialized }
        val engine = running ?: playerManager.initPlayer(startMs, 1f, themeListener)
        if (running == null) startThemeService()
        val audio = ThemeQueue.isAudio(url)
        videoInfo.text = when {
            !ThemeReach.needsCheck(url) -> getString(R.string.theme_status_saved)
            audio -> getString(R.string.theme_status_audio)
            else -> ""
        }
        engine.loadMedia(
            PlaybackRequest(
                uri = url,
                startPositionMs = startMs,
                headers = defaultHeaders,
                title = ThemeQueue.label(track),
                seriesTitle = track.showTitle.ifBlank { themeAnime },
                mimeType = if (audio) "audio/ogg" else "video/webm",
                sourceClass = if (url.startsWith("content://")) PlaybackSourceClass.CONTENT_FD else PlaybackSourceClass.DIRECT_HTTP,
            )
        )
        playerManager.playbackCoordinator?.play() ?: engine.play()
        playerManager.media3PlayerAdapter?.refresh()
        applyResizeMode(isFullscreen)
    }

    /** Next attempt for the current theme, or the failure panel when none is left. */
    private fun onThemeFailed(reason: String?, reach: ThemeReachResult? = null) {
        val track = themeTracks.getOrNull(themeIndex) ?: return
        val index = themeIndex
        val nextAttempt = themeAttempt + 1
        val next = themePlan.getOrNull(nextAttempt)
        Logger.log("AnimeThemes: ${track.tag} failed (${reason ?: "unknown"}), attempt $nextAttempt of ${themePlan.size}")
        themeJob?.cancel()
        if (next == null) {
            videoInfo.text = ""
            showThemeFailed(true)
            // In a queue, move on after a moment; Retry stays on screen until then.
            if (index < themeTracks.lastIndex || themeRadio) {
                themeJob = lifecycleScope.launch {
                    delay(5_000L)
                    if (themeIndex == index && !isDestroyed) playTheme(index + 1)
                }
            }
            return
        }
        setThemeStatus(next, reach)
        val resumeAt = themeLastPositionMs
        themeJob = lifecycleScope.launch {
            delay(ThemeQueue.delayFor(next, reach))
            if (themeIndex == index && !isDestroyed) playTheme(index, nextAttempt, resumeAt)
        }
    }

    /** Shuffle: looks up the next theme; plays it when [play] (the queue ran out). */
    private fun radioNext(play: Boolean) {
        if (themeRadioJob?.isActive == true && !play) return
        if (!ThemeRadioSession.active) {
            if (play) showThemeFailed(true)
            return
        }
        if (play) videoInfo.text = getString(R.string.themes_finding)
        themeRadioJob?.cancel()
        themeRadioJob = lifecycleScope.launch {
            val track = runCatching { ThemeRadioSession.next() }.getOrNull()
            if (track == null) {
                if (play) {
                    videoInfo.text = ""
                    toast(getString(R.string.themes_none_found))
                }
                return@launch
            }
            themeTracks = themeTracks + track
            themeAdapter.add(ThemeQueue.label(track))
            playerManager.media3PlayerAdapter?.refresh()
            if (play) playTheme(themeTracks.lastIndex)
        }
    }

    private val themeListener = object : PlaybackListener {
        override fun onPositionChanged(positionMs: Long, durationMs: Long) {
            if (positionMs > 0L) themeLastPositionMs = positionMs
            this@PlayerActivity.onPositionChanged(positionMs, durationMs)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) = this@PlayerActivity.onIsPlayingChanged(isPlaying)

        override fun onVideoSizeChanged(width: Int, height: Int) = this@PlayerActivity.onVideoSizeChanged(width, height)

        override fun onPlaybackStateChanged(state: PlaybackState) {
            setBufferingState(state is PlaybackState.Buffering)
            when (state) {
                is PlaybackState.Ended -> {
                    val dur = state.durationMs.takeIf { it > 0L } ?: (playerManager.playbackEngine?.durationMs ?: 0L)
                    val pos = maxOf(state.positionMs, themeLastPositionMs)
                    // mpv reports a dropped connection as an early end of file.
                    if (ThemeQueue.endedEarly(pos, dur)) onThemeFailed("ended at $pos of $dur ms")
                    // Sleep timer "end of episode" means end of the current theme here.
                    else if (sleepTimer.onEpisodeEnded()) {
                        exoSleepTimer.alpha = 1f
                        toast(getString(R.string.sleep_timer_stopped))
                    }
                    else playTheme(nextThemeIndex())
                }
                is PlaybackState.Error -> onThemeFailed(state.error.message)
                else -> Unit
            }
        }
    }

    private fun formatTime(timeMs: Long): String {
        val totalSeconds = (timeMs / 1000).coerceAtLeast(0)
        val seconds = totalSeconds % 60
        val minutes = (totalSeconds / 60) % 60
        val hours = totalSeconds / 3600
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }
}

/** Skip time range shared with the settings stepper (0..300 s in 5 s steps). */
const val SKIP_TIME_MAX = 300f
const val SKIP_TIME_STEP = 5f

/**
 * Clamps a user-typed skip time into the dialog
 * range and snaps it to the slider step grid, so assigning
 * `Slider.value` can never throw IllegalArgumentException. Step/max mirror
 * `item_seekbar_dialog.xml` (stepSize 1 since upstream 55501e6e, 0..120); player
 * behavior otherwise unchanged (long-press still writes the snapped value back to prefs).
 */
fun snapSkipSliderValue(skipTime: Int, step: Float = 1f, max: Float = 120f): Float {
    // The player dialog passes SKIP_TIME_STEP / SKIP_TIME_MAX (the settings stepper's grid).
    val clamped = skipTime.toFloat().coerceIn(0f, max)
    return kotlin.math.round(clamped / step) * step
}

