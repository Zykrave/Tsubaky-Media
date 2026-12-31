package data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

object DesktopConfigStore {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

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
