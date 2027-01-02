package data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

@Serializable
data class DesktopPlayerSettings(
    // Playback
    val defaultSpeed: Float = 1.0f,
    val seekTimeSec: Int = 10,
    val skipTimeSec: Int = 85,
    val watchPercentage: Float = 0.8f,
    val autoPlayNext: Boolean = true,
    val autoSkipOpEd: Boolean = false,
    val autoSkipRecap: Boolean = false,
    val autoSkipFiller: Boolean = false,
    val resizeMode: String = "FIT",
    val hardwareDecode: Boolean = true,
    val preferDub: Boolean = false,
    // Audio & Sync
    val volume: Int = 100,
    val volumeBoostCap: Int = 130,
    val audioNightMode: Boolean = false,
    val audioDelayMs: Int = 0,
    val subtitleDelayMs: Int = 0,
    val subtitleSpeed: Float = 1.0f,
    // Video Pipeline
    val colorPreset: String = "Default",
    val brightness: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
    val gamma: Int = 0,
    val hue: Int = 0,
    val sharpen: Float = 0f,
    val debandMode: String = "None",
    // Subtitles
    val subFontSize: Int = 44,
    val subBottomMargin: Float = 1.0f,
    val subScale: Float = 1.0f,
    val subStylingMode: String = "AUTO_BY_SOURCE",
    val subOutlineStroke: Float = 8f,
    val subColorHex: String = "#FFFFFF",
    val subFontName: String = "Manrope",
    val customStreamUseSource: Boolean = false,
    val customLocalUseSource: Boolean = true,
    // Network & Privacy
    val bufferLevel: Int = 0,
    val incognitoMode: Boolean = false,
)

object DesktopConfigStore {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val writerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val pendingLock = Any()
    private var pendingConfig: DesktopConfig? = null
    private var writeScheduled = false

    private val legacyConfigFile: File by lazy {
        File(System.getProperty("user.home"), ".tsubaky-media/config.json")
    }

    val configDir: File by lazy {
        val osName = System.getProperty("os.name").orEmpty()
        val dir = if (osName.startsWith("Windows", ignoreCase = true)) {
            val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
            if (appData != null) {
                File(appData, "Tsubaky-Media")
            } else {
                File(System.getProperty("user.home"), ".tsubaky-media")
            }
        } else {
            File(System.getProperty("user.home"), ".tsubaky-media")
        }
        runCatching { dir.mkdirs() }
        dir
    }

    val configFile: File by lazy {
        File(configDir, "config.json")
    }

    val logFile: File by lazy {
        File(configDir, "desktop.log")
    }

    private fun log(message: String, error: Throwable? = null) {
        val line = buildString {
            append('[')
            append(Instant.now())
            append("] [DesktopConfigStore] ")
            append(message)
            if (error != null) {
                append(" :: ")
                append(error::class.simpleName)
                append(": ")
                append(error.message)
            }
        }
        System.err.println(line)
        runCatching {
            logFile.parentFile?.mkdirs()
            logFile.appendText(line + System.lineSeparator(), Charsets.UTF_8)
        }
    }

    fun load(): DesktopConfig {
        log("Resolved config path: ${configFile.absolutePath}")
        return try {
            val sourceFile = when {
                configFile.isFile -> configFile
                legacyConfigFile.isFile && legacyConfigFile.canonicalPath != configFile.canonicalPath -> {
                    log("Migrating legacy config from ${legacyConfigFile.absolutePath}")
                    legacyConfigFile
                }
                else -> return DesktopConfig()
            }

            val raw = sourceFile.readText(Charsets.UTF_8)
            val parsed = json.decodeFromString<DesktopConfig>(raw)

            // Persist migrated legacy config into the new OS data directory
            if (sourceFile === legacyConfigFile) {
                save(parsed)
            }
            parsed
        } catch (e: Exception) {
            log("Failed to load config", e)
            DesktopConfig()
        }
    }

    fun save(config: DesktopConfig) {
        val shouldLaunch = synchronized(pendingLock) {
            pendingConfig = config
            if (writeScheduled) {
                false
            } else {
                writeScheduled = true
                true
            }
        }
        if (shouldLaunch) {
            writerScope.launch {
                while (true) {
                    val toWrite = synchronized(pendingLock) {
                        val next = pendingConfig
                        pendingConfig = null
                        if (next == null) {
                            writeScheduled = false
                        }
                        next
                    } ?: break
                    writeConfigToDisk(toWrite)
                }
            }
        }
    }

    private fun writeConfigToDisk(config: DesktopConfig) {
        try {
            configFile.parentFile?.mkdirs()
            val encoded = json.encodeToString(config)
            val tmpFile = File(configDir, "config.json.tmp")
            tmpFile.writeText(encoded, Charsets.UTF_8)
            try {
                Files.move(
                    tmpFile.toPath(),
                    configFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tmpFile.toPath(),
                    configFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } catch (e: Exception) {
            log("Failed to save config to ${configFile.absolutePath}", e)
        }
    }
}
