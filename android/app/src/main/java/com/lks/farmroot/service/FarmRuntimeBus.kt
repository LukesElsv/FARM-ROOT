package com.lks.farmroot.service

import androidx.compose.runtime.Immutable
import com.lks.farmroot.core.FarmEvent
import com.lks.farmroot.core.FarmSnapshot
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow

@Immutable
data class LinkStatus(
    val connected: Boolean = false,
    val transportLabel: String = "",
    val peerName: String = "",
    val error: String = "",
    val adminDisconnectedAlert: Boolean = false,
    val lastPingMs: Long = -1L
)

@Immutable
data class PopupMessage(
    val id: Long,
    val event: FarmEvent,
    val exiting: Boolean = false
)

@Immutable
data class VersionSyncOffer(
    val offerId: String,
    val fromRoleLabel: String,
    val appVersion: String,
    val appVersionCode: Long,
    val scriptVersion: String,
    val apkSizeBytes: Long,
    val scriptBytes: Int,
    val isFromFarm: Boolean,
    val sourceSessionId: String = ""
)

@Immutable
data class PendingAdminJoin(
    val requestId: String,
    val deviceName: String,
    val romLine: String,
    val transportLabel: String,
    val endpoint: String,
    val appVersion: String,
    val isDesktop: Boolean
)

@Immutable
data class VersionSyncProgress(
    val active: Boolean = false,
    val label: String = "",
    val percent: Int = 0
)

object FarmRuntimeBus {
    val snapshot = MutableStateFlow(FarmSnapshot())
    val linkStatus = MutableStateFlow(LinkStatus())
    val activeServerClients = MutableStateFlow(0)
    val connectedAdmins = MutableStateFlow<List<com.lks.farmroot.core.PeerDeviceInfo>>(emptyList())
    val pendingVersionSync = MutableStateFlow<VersionSyncOffer?>(null)
    val pendingAdminJoin = MutableStateFlow<PendingAdminJoin?>(null)
    val syncProgress = MutableStateFlow(VersionSyncProgress())

    private val _popups = MutableSharedFlow<PopupMessage>(extraBufferCapacity = 32)
    val popups = _popups.asSharedFlow()

    private val mutationSeq = java.util.concurrent.atomic.AtomicLong(0L)

    fun currentMutationSeq(): Long = mutationSeq.get()

    fun beginOptimisticMutation(): Long = mutationSeq.incrementAndGet()

    fun publishSnapshotIfChanged(snap: FarmSnapshot, expectedSeq: Long = -1L): Boolean {
        if (expectedSeq >= 0L && mutationSeq.get() != expectedSeq) {
            return false
        }
        val cur = snapshot.value
        if (cur.copy(timestampMs = snap.timestampMs) == snap) {
            return false
        }
        snapshot.value = snap
        return true
    }

    fun emitPopup(event: FarmEvent) {
        _popups.tryEmit(PopupMessage(System.nanoTime(), event))
    }
}

