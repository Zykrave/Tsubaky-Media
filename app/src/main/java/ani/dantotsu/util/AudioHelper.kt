package ani.dantotsu.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.util.Log
import androidx.annotation.RawRes

/**
 * Plays a short raw audio clip once through the user's current audio output.
 *
 * Uses application context and process-scoped state so playback finishes even if the
 * calling Activity refreshes or restarts. Media volume is capped at 25% of max (or kept
 * at the user's current volume if already lower) and restored after playback ends.
 */
class AudioHelper(context: Context) {

    private val appContext: Context = context.applicationContext
    private val audioManager: AudioManager =
        appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun playOnce(@RawRes audio: Int) {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener {}
            .build()

        val token = synchronized(lock) {
            cleanupLocked(restoreVolume = false)
            if (savedVolume == null) {
                savedVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
            ++playbackToken
        }

        val focusResult = runCatching { audioManager.requestAudioFocus(focusRequest) }
            .onFailure { Log.w(TAG, "Failed to request audio focus", it) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        if (focusResult != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            Log.w(TAG, "Audio focus not granted (result=$focusResult); skipping playback")
            synchronized(lock) {
                if (token == playbackToken) cleanupLocked(restoreVolume = true)
            }
            return
        }

        synchronized(lock) {
            if (token != playbackToken) {
                runCatching { audioManager.abandonAudioFocusRequest(focusRequest) }
                return
            }
            activeFocusRequest = focusRequest
            val originalVolume = savedVolume ?: audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val cappedVolume = (maxVolume * MAX_VOLUME_PERCENT) / 100
            val targetVolume = minOf(originalVolume, cappedVolume)
            if (targetVolume != originalVolume) {
                val changed = runCatching {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVolume, 0)
                }.onFailure {
                    Log.w(TAG, "Unable to lower media volume before playback", it)
                }.isSuccess
                volumeAdjusted = volumeAdjusted || changed
            }
        }

        val sessionId = audioManager.generateAudioSessionId()
            .takeIf { it != AudioManager.ERROR } ?: 0
        val player = runCatching {
            MediaPlayer.create(appContext, audio, attributes, sessionId)
        }.onFailure {
            Log.w(TAG, "MediaPlayer.create threw for raw res $audio", it)
        }.getOrNull()

        if (player == null) {
            Log.w(TAG, "MediaPlayer.create returned null for raw res $audio")
            synchronized(lock) {
                if (token == playbackToken) cleanupLocked(restoreVolume = true)
            }
            return
        }

        player.isLooping = false
        player.setOnCompletionListener {
            synchronized(lock) {
                if (token == playbackToken) cleanupLocked(restoreVolume = true)
            }
        }
        player.setOnErrorListener { _, what, extra ->
            Log.w(TAG, "MediaPlayer error during playback (what=$what, extra=$extra)")
            synchronized(lock) {
                if (token == playbackToken) cleanupLocked(restoreVolume = true)
            }
            true
        }

        synchronized(lock) {
            if (token != playbackToken) {
                runCatching { player.release() }
                return
            }
            activeAudioManager = audioManager
            activePlayer = player
        }

        runCatching {
            // MediaPlayer.create() returns an already-prepared player; start immediately.
            player.start()
        }.onFailure {
            Log.w(TAG, "MediaPlayer.start failed", it)
            synchronized(lock) {
                if (token == playbackToken) cleanupLocked(restoreVolume = true)
            }
        }
    }

    private fun cleanupLocked(restoreVolume: Boolean) {
        activePlayer?.let { player ->
            runCatching {
                if (player.isPlaying) player.stop()
            }
            runCatching { player.release() }
        }
        activePlayer = null

        val manager = activeAudioManager ?: audioManager
        activeFocusRequest?.let { req ->
            runCatching { manager.abandonAudioFocusRequest(req) }
        }
        activeFocusRequest = null

        if (restoreVolume) {
            val previous = savedVolume
            if (volumeAdjusted && previous != null) {
                runCatching {
                    manager.setStreamVolume(AudioManager.STREAM_MUSIC, previous, 0)
                }.onFailure {
                    Log.w(TAG, "Unable to restore previous media volume", it)
                }
            }
            savedVolume = null
            volumeAdjusted = false
            activeAudioManager = null
        } else {
            activeAudioManager = manager
        }
    }

    companion object {
        private const val TAG = "AudioHelper"
        private const val MAX_VOLUME_PERCENT = 25

        private val lock = Any()
        private var playbackToken = 0L
        private var activeAudioManager: AudioManager? = null
        private var activePlayer: MediaPlayer? = null
        private var activeFocusRequest: AudioFocusRequest? = null
        private var savedVolume: Int? = null
        private var volumeAdjusted = false

        fun run(context: Context, @RawRes audio: Int) {
            AudioHelper(context).playOnce(audio)
        }
    }
}
