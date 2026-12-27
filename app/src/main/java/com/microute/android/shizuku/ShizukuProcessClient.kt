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

    data class BtHfpDevice(
        val address: String,
        val name: String,
        val isActive: Boolean,
        val audioState: Int,
    )

    data class CliResult(
        val code: Int,
        val error: String = "",
        val presets: List<PresetRoute> = emptyList(),
        val btHfpDevices: List<BtHfpDevice> = emptyList(),
        val scoStarted: Boolean = false,
        val scoAudioState: Int = 0,
        val pinnedOutput: String = "",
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

    suspend fun applyBtSplit(
        btAddress: String,
        capturePresets: IntArray,
        pinOutputType: Int? = null,
        pinOutputAddress: String = "",
    ): CliResult {
        val args = mutableListOf(
            "apply-bt-split",
            btAddress,
            capturePresets.joinToString(","),
        )
        if (pinOutputType != null && pinOutputType > 0) {
            args.add(pinOutputType.toString())
            args.add(pinOutputAddress)
        }
        return runCli(*args.toTypedArray())
    }

    suspend fun listBtHfpDevices(): CliResult = runCli("list-bt-hfp")

    suspend fun clearPreferredInputs(
        capturePresets: IntArray,
        stopBtSplit: Boolean = false,
    ): CliResult = runCli(
        "reset",
        capturePresets.joinToString(","),
        if (stopBtSplit) "true" else "false",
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
            val btDevices = mutableListOf<BtHfpDevice>()
            var scoStarted = false
            var scoState = 0
            var pinnedOut = ""

            for (rawLine in stdout.lineSequence()) {
                val line = rawLine.trim()
                when {
                    line.startsWith("CODE|") -> code = line.removePrefix("CODE|").toIntOrNull()
                    line.startsWith("ERR|") -> errMsg = line.removePrefix("ERR|")
                    line.startsWith("PRESET|") -> presetLines.add(line.removePrefix("PRESET|"))
                    line.startsWith("BT_HFP|") -> {
                        val parts = line.removePrefix("BT_HFP|").split('|', limit = 4)
                        if (parts.size >= 4) {
                            btDevices.add(
                                BtHfpDevice(
                                    address = parts[0],
                                    name = parts[1],
                                    isActive = parts[2].equals("true", ignoreCase = true),
                                    audioState = parts[3].toIntOrNull() ?: 0,
                                ),
                            )
                        }
                    }
                    line.startsWith("SCO|") -> {
                        val parts = line.removePrefix("SCO|").split('|', limit = 2)
                        if (parts.size >= 2) {
                            scoStarted = parts[0].equals("true", ignoreCase = true)
                            scoState = parts[1].toIntOrNull() ?: 0
                        }
                    }
                    line.startsWith("OUT|") -> {
                        val parts = line.removePrefix("OUT|").split('|', limit = 2)
                        if (parts.size >= 2) {
                            pinnedOut = parts[1]
                        }
                    }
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
                btHfpDevices = btDevices,
                scoStarted = scoStarted,
                scoAudioState = scoState,
                pinnedOutput = pinnedOut,
            )
        }
    }
}
