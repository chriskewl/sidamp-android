package org.sidamp.player.cast

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.InetAddress

/** A Chromecast or Google speaker found on the local network. */
data class CastDevice(
    val id: String,
    val name: String,
    val model: String,
    val host: InetAddress,
    val port: Int
) {
    /** Speakers and speaker groups have no screen: the picker shows them with a speaker icon. */
    val isSpeaker: Boolean
        get() = model.contains("Audio", true) || model.contains("Home", true) ||
            model.contains("Nest Mini", true) || model.contains("Group", true) || model.contains("Speaker", true)
}

/**
 * Finds Cast devices with Android's own network service discovery (mDNS, `_googlecast._tcp`):
 * no Google library and nothing sent beyond the home network. Runs only while [start]ed.
 */
class CastDiscovery(context: Context) {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val main = Handler(Looper.getMainLooper())
    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices.asStateFlow()

    private var listener: NsdManager.DiscoveryListener? = null
    // Older Androids resolve one service at a time: queue them.
    private val toResolve = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    fun start() {
        if (listener != null) return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "Cast discovery failed to start: $errorCode")
                main.post { listener = null }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post {
                    toResolve.addLast(info)
                    resolveNext()
                }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                main.post {
                    _devices.value = _devices.value.filterNot { it.id == info.serviceName }
                }
            }
        }
        listener = l
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
            .onFailure { Log.w(TAG, "Cast discovery unavailable", it); listener = null }
    }

    fun stop() {
        val l = listener ?: return
        listener = null
        runCatching { nsd.stopServiceDiscovery(l) }
        toResolve.clear()
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (resolving || listener == null) return
        val info = toResolve.removeFirstOrNull() ?: return
        resolving = true
        val done = { main.post { resolving = false; resolveNext() } }
        runCatching {
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) { done() }
                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    val host = resolved.host
                    if (host != null) {
                        val attrs = resolved.attributes
                        fun attr(k: String) = attrs[k]?.let { String(it, Charsets.UTF_8) }.orEmpty()
                        val device = CastDevice(
                            id = resolved.serviceName,
                            name = attr("fn").ifBlank { resolved.serviceName },
                            model = attr("md"),
                            host = host,
                            port = resolved.port
                        )
                        main.post {
                            _devices.value = (_devices.value.filterNot { it.id == device.id } + device).sortedBy { it.name.lowercase() }
                        }
                    }
                    done()
                }
            })
        }.onFailure { done() }
    }

    companion object {
        private const val TAG = "SIDAmpCast"
        const val SERVICE_TYPE = "_googlecast._tcp"
    }
}
