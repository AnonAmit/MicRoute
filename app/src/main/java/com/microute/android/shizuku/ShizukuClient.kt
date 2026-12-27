package com.microute.android.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.microute.android.BuildConfig
import com.microute.android.IMicRouteUserService
import com.microute.android.model.ShizukuState
import com.microute.android.service.MicRouteUserService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

/**
 * Tracks Shizuku availability/permission state and executes short-lived one-shot
 * calls against [MicRouteUserService], unbinding with remove=true immediately after
 * each call so no privileged process lingers during gameplay.
 */
class ShizukuClient(
    private val context: Context,
) {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(computeState())
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        refreshState()
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                refreshState()
            }
        }

    private var listenersRegistered = false

    fun registerListeners() {
        if (listenersRegistered) return
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionResultListener)
        listenersRegistered = true
        refreshState()
    }

    fun unregisterListeners() {
        if (!listenersRegistered) return
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        listenersRegistered = false
    }

    fun refreshState(): ShizukuState {
        val current = computeState()
        _state.value = current
        return current
    }

    fun requestPermission() {
        val current = refreshState()
        if (current !is ShizukuState.PermissionDenied) return
        try {
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
        } catch (_: Throwable) {
            refreshState()
        }
    }

    private fun computeState(): ShizukuState {
        val binderAlive = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
        if (!binderAlive) {
            return if (isShizukuInstalled()) {
                ShizukuState.NotRunning
            } else {
                ShizukuState.NotInstalled
            }
        }

        val isPreV11 = try {
            Shizuku.isPreV11()
        } catch (_: Throwable) {
            return ShizukuState.Unsupported("Could not query Shizuku API version.")
        }
        if (isPreV11) {
            return ShizukuState.Unsupported("Shizuku v11 or newer is required.")
        }

        return try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                ShizukuState.Ready
            } else {
                ShizukuState.PermissionDenied(
                    shouldShowRationale = Shizuku.shouldShowRequestPermissionRationale(),
                )
            }
        } catch (_: Throwable) {
            ShizukuState.NotRunning
        }
    }

    fun isShizukuInstalledPublic(): Boolean = isShizukuInstalled()

    fun getShizukuVersionLabel(): String {
        val pkgVersion = try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0).versionName.orEmpty()
        } catch (_: Throwable) {
            ""
        }
        val apiVersion = try {
            if (Shizuku.pingBinder()) "API ${Shizuku.getVersion()}" else ""
        } catch (_: Throwable) {
            ""
        }
        return listOf(pkgVersion, apiVersion).filter { it.isNotBlank() }.joinToString(" · ")
    }

    private fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    /**
     * Binds [MicRouteUserService] with daemon=false, executes [block] on Dispatchers.IO,
     * and unbinds with remove=true so the privileged process terminates immediately.
     */
    suspend fun <T> withUserService(block: (IMicRouteUserService) -> T): Result<T> =
        mutex.withLock {
            val current = refreshState()
            if (current != ShizukuState.Ready) {
                return@withLock Result.failure(
                    IllegalStateException("Shizuku is not ready ($current)."),
                )
            }

            val args = Shizuku.UserServiceArgs(
                ComponentName(context.packageName, MicRouteUserService::class.java.name),
            )
                .daemon(false)
                .processNameSuffix("routing")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)

            val connected = CompletableDeferred<IMicRouteUserService>()
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    if (service == null || !service.pingBinder()) {
                        connected.completeExceptionally(
                            IllegalStateException("Shizuku UserService binder is null or dead."),
                        )
                        return
                    }
                    val stub = IMicRouteUserService.Stub.asInterface(service)
                    if (stub == null) {
                        connected.completeExceptionally(
                            IllegalStateException("Failed to wrap IMicRouteUserService binder."),
                        )
                        return
                    }
                    connected.complete(stub)
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    if (!connected.isCompleted) {
                        connected.completeExceptionally(
                            IllegalStateException("Shizuku UserService disconnected before call."),
                        )
                    }
                }
            }

            try {
                withContext(Dispatchers.Main.immediate) {
                    Shizuku.bindUserService(args, connection)
                }
                val service = withTimeoutOrNull(BIND_TIMEOUT_MS) {
                    connected.await()
                } ?: return@withLock Result.failure(
                    IllegalStateException("Timed out connecting to Shizuku UserService."),
                )
                val value = withContext(Dispatchers.IO) {
                    block(service)
                }
                Result.success(value)
            } catch (t: Throwable) {
                Result.failure(t)
            } finally {
                try {
                    withContext(Dispatchers.Main.immediate) {
                        Shizuku.unbindUserService(args, connection, true)
                    }
                } catch (_: Throwable) {
                    // Binder may already be dead after daemon=false removal or Shizuku stop.
                }
            }
        }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val REQUEST_CODE_SHIZUKU = 4107
        private const val BIND_TIMEOUT_MS = 8_000L
    }
}
