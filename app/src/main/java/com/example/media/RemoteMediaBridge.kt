package com.example.media

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.example.data.network.WindowsControlTransport
import com.example.model.ConnectionState
import com.example.model.PairedPcCredential
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** All calls occur on the main thread. Only one owner of the existing socket at a time. */
internal object RemoteMediaBridge {
    internal class Lease(
        val credential: PairedPcCredential,
        val transport: WindowsControlTransport,
        var uiOwner: Any?
    )

    private var retained: Lease? = null
    private val _active = MutableStateFlow(false)
    val active = _active.asStateFlow()

    fun start(context: Context, credential: PairedPcCredential, transport: WindowsControlTransport, owner: Any): Boolean {
        if (transport.isSimulated || transport.connectionState.value != ConnectionState.CONNECTED) return false
        if (retained != null) return retained?.transport === transport
        val lease = Lease(credential, transport, owner)
        retained = lease
        _active.value = true
        return try {
            ContextCompat.startForegroundService(context, Intent(context, RemoteMediaService::class.java))
            true
        } catch (_: IllegalStateException) {
            finish(lease)
            false
        } catch (_: SecurityException) {
            finish(lease)
            false
        }
    }

    fun currentLease(): Lease? = retained

    fun attachUi(credential: PairedPcCredential, owner: Any): WindowsControlTransport? =
        retained?.takeIf { it.credential == credential }?.apply { uiOwner = owner }?.transport

    /** If retained, the service owns the socket until the next UI or service stop. */
    fun detachUi(transport: WindowsControlTransport, owner: Any): Boolean {
        val lease = retained ?: return false
        if (lease.transport !== transport) return false
        if (lease.uiOwner === owner) lease.uiOwner = null
        return true
    }

    fun stop(context: Context) {
        retained?.let(::finish)
        context.stopService(Intent(context, RemoteMediaService::class.java))
    }

    fun finish(lease: Lease) {
        if (retained !== lease) return
        retained = null
        _active.value = false
        if (lease.uiOwner == null) lease.transport.disconnect()
    }
}
