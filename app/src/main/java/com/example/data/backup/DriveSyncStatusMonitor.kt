package com.example.data.backup

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

enum class DriveSyncVisualState {
    LOCAL_ONLY,
    SYNCED,
    SYNCING,
    PENDING_OFFLINE,
    OFFLINE_PAUSED,
    ERROR
}

data class DriveSyncStatusSnapshot(
    val isOnline: Boolean = true,
    val isDriveConnected: Boolean = false,
    val isAutoSyncEnabled: Boolean = true,
    val hasPendingSync: Boolean = false,
    val isSyncingNow: Boolean = false,
    val lastSyncTimestamp: Long = 0L,
    val lastSyncSuccess: Boolean = true,
    val lastSyncMessage: String = "",
    val lastLocalBackupTimestamp: Long = 0L,
    val accountEmail: String = "",
    val visualState: DriveSyncVisualState = DriveSyncVisualState.LOCAL_ONLY
)

/**
 * Observes real-time device network connectivity (Online / Offline) alongside
 * Room database backup and Google Drive synchronization state.
 */
object DriveSyncStatusMonitor {

    private const val PREFS_NAME = "smart_accountant_gdrive_backup_prefs"
    private const val KEY_PENDING_SYNC = "gdrive_pending_local_sync"

    private val callbackRegistered = AtomicBoolean(false)
    private val syncingInProgress = AtomicBoolean(false)

    @Volatile
    private var onlineOverrideForTest: Boolean? = null

    private val _status = MutableStateFlow(DriveSyncStatusSnapshot())
    val status: StateFlow<DriveSyncStatusSnapshot> = _status.asStateFlow()

    private val _reconnectSignal = MutableStateFlow(0L)
    val reconnectSignal: StateFlow<Long> = _reconnectSignal.asStateFlow()

    fun startObserving(context: Context) {
        val appContext = context.applicationContext ?: context
        refresh(appContext)
        if (!callbackRegistered.compareAndSet(false, true)) return

        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val wasOffline = !_status.value.isOnline
                    refresh(appContext, explicitOnline = true)
                    if (wasOffline) {
                        _reconnectSignal.value = _reconnectSignal.value + 1L
                    }
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val wasOffline = !_status.value.isOnline
                    refresh(appContext, explicitOnline = hasInternet)
                    if (wasOffline && hasInternet) {
                        _reconnectSignal.value = _reconnectSignal.value + 1L
                    }
                }

                override fun onLost(network: Network) {
                    refresh(appContext, explicitOnline = checkNetworkOnline(appContext))
                }

                override fun onUnavailable() {
                    refresh(appContext, explicitOnline = false)
                }
            })
        } catch (_: Throwable) {
            callbackRegistered.set(false)
        }
    }

    @Suppress("DEPRECATION")
    fun checkNetworkOnline(context: Context): Boolean {
        onlineOverrideForTest?.let { return it }
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork
            if (network != null) {
                val caps = cm.getNetworkCapabilities(network)
                if (caps != null) {
                    val hasTransport = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    return hasTransport && validated
                }
            }
            cm.activeNetworkInfo?.isConnected == true
        } catch (_: Throwable) {
            true
        }
    }

    fun hasPendingSync(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PENDING_SYNC, false)
    }

    fun markPendingSync(context: Context, pending: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PENDING_SYNC, pending)
            .apply()
        refresh(context)
    }

    fun setSyncing(context: Context, isSyncing: Boolean) {
        syncingInProgress.set(isSyncing)
        refresh(context)
    }

    fun refresh(context: Context, explicitOnline: Boolean? = null): DriveSyncStatusSnapshot {
        val online = onlineOverrideForTest ?: explicitOnline ?: checkNetworkOnline(context)
        val config = GoogleDriveBackupManager.getConfig(context)
        val pending = hasPendingSync(context)
        val syncing = syncingInProgress.get()
        val lastLocalTs = LocalDatabaseBackupManager.getLastBackupTime(context)

        val visual = computeVisualState(
            isOnline = online,
            isDriveConnected = config.isConnected,
            isSyncingNow = syncing,
            hasPendingSync = pending,
            lastSyncTimestamp = config.lastSyncTimestamp,
            lastSyncSuccess = config.lastSyncSuccess
        )

        val snapshot = DriveSyncStatusSnapshot(
            isOnline = online,
            isDriveConnected = config.isConnected,
            isAutoSyncEnabled = config.autoUploadEnabled,
            hasPendingSync = pending,
            isSyncingNow = syncing,
            lastSyncTimestamp = config.lastSyncTimestamp,
            lastSyncSuccess = config.lastSyncSuccess,
            lastSyncMessage = config.lastSyncMessage,
            lastLocalBackupTimestamp = lastLocalTs,
            accountEmail = config.accountEmail,
            visualState = visual
        )
        _status.value = snapshot
        return snapshot
    }

    fun computeVisualState(
        isOnline: Boolean,
        isDriveConnected: Boolean,
        isSyncingNow: Boolean,
        hasPendingSync: Boolean,
        lastSyncTimestamp: Long,
        lastSyncSuccess: Boolean
    ): DriveSyncVisualState {
        if (!isDriveConnected) return DriveSyncVisualState.LOCAL_ONLY
        if (isSyncingNow) return DriveSyncVisualState.SYNCING
        if (!isOnline) {
            return if (hasPendingSync) DriveSyncVisualState.PENDING_OFFLINE
            else DriveSyncVisualState.OFFLINE_PAUSED
        }
        if (hasPendingSync) return DriveSyncVisualState.PENDING_OFFLINE
        if (lastSyncTimestamp > 0L && !lastSyncSuccess) return DriveSyncVisualState.ERROR
        return DriveSyncVisualState.SYNCED
    }

    internal fun setOnlineOverrideForTesting(context: Context, online: Boolean?) {
        val wasOffline = !_status.value.isOnline
        onlineOverrideForTest = online
        val updated = refresh(context)
        if (wasOffline && updated.isOnline) {
            _reconnectSignal.value = _reconnectSignal.value + 1L
        }
    }

    internal fun resetForTesting(context: Context) {
        onlineOverrideForTest = null
        syncingInProgress.set(false)
        callbackRegistered.set(false)
        _reconnectSignal.value = 0L
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PENDING_SYNC)
            .apply()
        refresh(context)
    }
}
