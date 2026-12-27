package com.microute.android.shizuku

import android.content.Context
import android.os.ParcelFileDescriptor
import com.microute.android.model.PresetRoute
import com.microute.android.routing.InputDeviceCatalog
import com.microute.android.service.MicRouteUserService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.shizuku.server.IRemoteProcess
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Runs [com.microute.android.cli.MicRouteCli] directly from this app's base.apk via
 * Shizuku's [IShizukuService.newProcess] + /system/bin/app_process (no shell quoting,
 * no LoadedApk.makeApplication(), exits immediately via System.exit()).
 */
class ShizukuProcessClient(
    private val context: Context,
) {
    private val mutex = Mutex()

    data class CliResult(
        val code: Int,
        val error: String = "",
        val presets: List<PresetRoute> = emptyList(),
    )

    suspend fun applyPreferredInput(
        deviceType: Int,
        address: String,
        capturePresets: IntArray,
    ): CliResult = runCli(
        "apply",
        deviceType.toString(),
        address,
        capturePresets.joinToString(","),
    )

    suspend fun clearPreferredInputs(capturePresets: IntArray): CliResult = runCli(
        "reset",
        capturePresets.joinToString(","),
    )

    suspend fun getPreferredPresets(capturePresets: IntArray): CliResult = runCli(
        "list",
        capturePresets.joinToString(","),
    )

    /**
     * Captures a read-only dumpsys snapshot for an allowlisted audio service via Shizuku.
     */
    suspend fun captureDumpsys(serviceName: String): Result<String> = mutex.withLock {
        if (serviceName !in ALLOWED_DUMPSYS_SERVICES) {
            return@withLock Result.failure(IllegalArgumentException("Unsupported service: $serviceName"))
        }
        withContext(Dispatchers.IO) {
            val binder = Shizuku.getBinder()
                ?: return@withContext Result.failure(IllegalStateException("Shizuku binder is null."))
            val service = IShizukuService.Stub.asInterface(binder)
                ?: return@withContext Result.failure(IllegalStateException("Failed to bind IShizukuService interface."))

            val cmd = arrayOf("/system/bin/dumpsys", serviceName)
            var process: IRemoteProcess? = null
            try {
                process = service.newProcess(cmd, null, null)
                    ?: return@withContext Result.failure(IllegalStateException("Shizuku newProcess returned null."))
                val (stdout, stderr, finished) = coroutineScope {
                    val outDeferred = async(Dispatchers.IO) { readAll(process.inputStream) }
                    val errDeferred = async(Dispatchers.IO) { readAll(process.errorStream) }
                    val done = process.waitForTimeout(DUMPSYS_TIMEOUT_MS, TimeUnit.MILLISECONDS.name)
                    if (!done) {
                        runCatching { process.destroy() }
                    }
                    Triple(outDeferred.await(), errDeferred.await(), done)
                }
                if (!finished) {
                    Result.failure(IllegalStateException("Timed out reading dumpsys $serviceName."))
                } else if (stdout.isBlank() && stderr.isNotBlank()) {
                    Result.failure(IllegalStateException(stderr.trim().take(300)))
                } else {
                    Result.success(stdout)
                }
            } catch (t: Throwable) {
                Result.failure(t)
            } finally {
                if (process != null) {
                    runCatching {
                        if (process.alive()) {
                            process.destroy()
                        }
                    }
                }
            }
        }
    }

    private suspend fun runCli(vararg args: String): CliResult = mutex.withLock {
        withContext(Dispatchers.IO) {
            val binder = Shizuku.getBinder()
                ?: return@withContext CliResult(
                    code = MicRouteUserService.ERR_UNEXPECTED,
                    error = "Shizuku binder is null.",
                )
            val service = IShizukuService.Stub.asInterface(binder)
                ?: return@withContext CliResult(
                    code = MicRouteUserService.ERR_UNEXPECTED,
                    error = "Failed to bind IShizukuService interface.",
                )

            val apkPath = context.applicationInfo.sourceDir
            // Pass env=null so Runtime.exec inherits BOOTCLASSPATH / ANDROID_ROOT / etc.
            // Passing a non-null env replaces the entire environment and makes app_process exit 0 silently.
            // All arguments flow through positional parameters ("$1", "$@") with no string interpolation.
            val cmd = arrayOf(
                "/system/bin/sh",
                "-c",
                "CLASSPATH=\"\$1\"; export CLASSPATH; shift; exec /system/bin/app_process /system/bin \"\$@\"",
                "microute",
                apkPath,
                CLI_CLASS_NAME,
                *args,
            )

            var process: IRemoteProcess? = null
            try {
                process = service.newProcess(cmd, null, null)
                    ?: return@withContext CliResult(
                        code = MicRouteUserService.ERR_UNSUPPORTED,
                        error = "Shizuku newProcess returned null.",
                    )

                val (stdout, stderr, finished) = coroutineScope {
                    val outDeferred = async(Dispatchers.IO) { readAll(process.inputStream) }
                    val errDeferred = async(Dispatchers.IO) { readAll(process.errorStream) }
                    val done = process.waitForTimeout(PROCESS_TIMEOUT_MS, TimeUnit.MILLISECONDS.name)
                    if (!done) {
                        runCatching { process.destroy() }
                    }
                    Triple(outDeferred.await(), errDeferred.await(), done)
                }

                if (!finished) {
                    return@withContext CliResult(
                        code = MicRouteUserService.ERR_UNEXPECTED,
                        error = "Timed out waiting for app_process routing helper.",
                    )
                }

                parseCliOutput(stdout, stderr, process.exitValue())
            } catch (t: Throwable) {
                val detail = "${t.javaClass.simpleName}: ${t.message.orEmpty()}"
                val code = when (t) {
                    is SecurityException -> MicRouteUserService.ERR_PERMISSION_DENIED
                    is NoSuchMethodError,
                    is UnsupportedOperationException,
                    -> MicRouteUserService.ERR_UNSUPPORTED
                    else -> MicRouteUserService.ERR_UNEXPECTED
                }
                CliResult(code = code, error = detail)
            } finally {
                if (process != null) {
                    runCatching {
                        if (process.alive()) {
                            process.destroy()
                        }
                    }
                }
            }
        }
    }

    private fun readAll(pfd: ParcelFileDescriptor?): String {
        if (pfd == null) return ""
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { stream ->
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        }
    }

    companion object {
        const val CLI_CLASS_NAME = "com.microute.android.cli.MicRouteCli"
        private const val PROCESS_TIMEOUT_MS = 10_000L
        private const val DUMPSYS_TIMEOUT_MS = 10_000L
        private val ALLOWED_DUMPSYS_SERVICES = setOf(
            "audio",
            "media.audio_policy",
            "media.audio_flinger",
        )

        internal fun parseCliOutput(stdout: String, stderr: String, exitValue: Int): CliResult {
            var code: Int? = null
            var errMsg: String? = null
            val presetLines = mutableListOf<String>()

            for (rawLine in stdout.lineSequence()) {
                val line = rawLine.trim()
                when {
                    line.startsWith("CODE|") -> code = line.removePrefix("CODE|").toIntOrNull()
                    line.startsWith("ERR|") -> errMsg = line.removePrefix("ERR|")
                    line.startsWith("PRESET|") -> presetLines.add(line.removePrefix("PRESET|"))
                }
            }

            if (code == null) {
                val detail = stderr.trim().ifBlank { stdout.trim() }
                    .ifBlank { "app_process exited with code $exitValue and no output." }
                return CliResult(
                    code = MicRouteUserService.ERR_UNEXPECTED,
                    error = detail.take(300),
                )
            }

            val presets = InputDeviceCatalog.parsePresetEntries(presetLines.toTypedArray())
            return CliResult(
                code = code,
                error = errMsg.orEmpty().ifBlank {
                    if (code != MicRouteUserService.AUDIO_SYSTEM_SUCCESS) stderr.trim().take(300) else ""
                },
                presets = presets,
            )
        }
    }
}
