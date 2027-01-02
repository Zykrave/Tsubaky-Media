package player

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import data.DesktopConfigStore
import java.io.File

/**
 * Minimal JNA binding for the core `libmpv` C API (`mpv-2.dll` / `libmpv-2.dll`).
 */
interface LibMpvNative : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_destroy(ctx: Pointer)
    fun mpv_terminate_destroy(ctx: Pointer)
    fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_command_async(ctx: Pointer, replyUserdata: Long, args: Array<String?>): Int
    fun mpv_command(ctx: Pointer, args: Array<String?>): Int
    fun mpv_request_log_messages(ctx: Pointer, minLevel: String): Int
    fun mpv_free(data: Pointer?)

    companion object {
        const val MPV_ERROR_SUCCESS = 0
    }
}

sealed class LibMpvLoadResult {
    data class Loaded(
        val library: LibMpvNative,
        val source: String,
    ) : LibMpvLoadResult()

    data class Missing(
        val searchedLocations: List<String>,
        val message: String,
    ) : LibMpvLoadResult()
}

object LibMpvLoader {
    private val dllFileNames = listOf("mpv-2.dll", "libmpv-2.dll")
    private val systemLibraryNames = listOf("libmpv-2", "mpv-2")

    @Volatile
    private var cached: LibMpvLoadResult? = null

    fun clearCache() {
        cached = null
    }

    fun load(forceRetry: Boolean = false): LibMpvLoadResult {
        if (!forceRetry) {
            cached?.let { return it }
        }

        val searched = mutableListOf<String>()
        val resourcesDirProp = System.getProperty("compose.application.resources.dir")?.takeIf { it.isNotBlank() }
        val exeDir = runCatching {
            val appPath = System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }
                ?: ProcessHandle.current().info().command().orElse(null)
            appPath?.let { File(it).parentFile }
        }.getOrNull()

        val candidateDirs = buildList {
            // 1. Compose Desktop bundled resources dir (<installDir>\app\resources)
            if (resourcesDirProp != null) {
                val resDir = File(resourcesDirProp)
                add(File(resDir, "libs"))
                add(resDir)
            }
            // 2. Executable directory (<exeDir>\libs, <exeDir>\app\libs, <exeDir>\app\resources\libs)
            if (exeDir != null) {
                add(File(exeDir, "libs"))
                add(File(exeDir, "app/libs"))
                add(File(exeDir, "app/resources/libs"))
            }
            // 3. Dev working directory & user config fallbacks
            val userDirProp = System.getProperty("user.dir")?.takeIf { it.isNotBlank() }
            if (userDirProp != null) {
                val userDir = File(userDirProp)
                add(File(userDir, "desktop/libs"))
                add(File(userDir, "libs"))
            }
            add(File(DesktopConfigStore.configDir, "libs"))
        }.distinctBy { dir -> runCatching { dir.canonicalPath }.getOrElse { dir.absolutePath } }

        // 1. Check explicit local DLL folders first
        for (dir in candidateDirs) {
            for (dllName in dllFileNames) {
                val file = File(dir, dllName)
                searched.add(file.absolutePath)
                if (file.isFile) {
                    val loaded = runCatching {
                        Native.load(file.absolutePath, LibMpvNative::class.java)
                    }
                    if (loaded.isSuccess) {
                        return LibMpvLoadResult.Loaded(
                            library = loaded.getOrThrow(),
                            source = file.absolutePath,
                        ).also { cached = it }
                    }
                }
            }
        }

        // 2. Fall back to system PATH / JNA search path
        for (libName in systemLibraryNames) {
            searched.add("PATH: $libName.dll")
            val loaded = runCatching {
                Native.load(libName, LibMpvNative::class.java)
            }
            if (loaded.isSuccess) {
                return LibMpvLoadResult.Loaded(
                    library = loaded.getOrThrow(),
                    source = "System PATH ($libName)",
                ).also { cached = it }
            }
        }

        val dropFolder = when {
            resourcesDirProp != null -> File(resourcesDirProp, "libs").absolutePath
            exeDir != null -> File(exeDir, "libs").absolutePath
            else -> File(DesktopConfigStore.configDir, "libs").absolutePath
        }
        val result = LibMpvLoadResult.Missing(
            searchedLocations = searched,
            message = "libmpv (mpv-2.dll / libmpv-2.dll) was not found. " +
                "Download the Windows x64 libmpv build (e.g. from shinchiro/mpv-winbuild-cmake) " +
                "and drop mpv-2.dll into:\n$dropFolder\nor add it to your system PATH.",
        )
        cached = result
        return result
    }
}

internal fun LibMpvNative.getPropertyStringSafe(ctx: Pointer, name: String): String? {
    val ptr = runCatching { mpv_get_property_string(ctx, name) }.getOrNull() ?: return null
    return try {
        ptr.getString(0, "UTF-8")
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { mpv_free(ptr) }
    }
}

internal fun LibMpvNative.commandSync(ctx: Pointer, vararg args: String): Int {
    val nullTerminated = arrayOfNulls<String>(args.size + 1)
    for (i in args.indices) {
        nullTerminated[i] = args[i]
    }
    return mpv_command(ctx, nullTerminated)
}

internal fun LibMpvNative.commandAsync(ctx: Pointer, replyId: Long = 0L, vararg args: String): Int {
    val nullTerminated = arrayOfNulls<String>(args.size + 1)
    for (i in args.indices) {
        nullTerminated[i] = args[i]
    }
    return mpv_command_async(ctx, replyId, nullTerminated)
}
