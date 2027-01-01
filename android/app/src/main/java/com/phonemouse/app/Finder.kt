package com.phonemouse.app

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.phonemouse.core.FoundMac
import com.phonemouse.core.MouseLink
import com.phonemouse.core.Scan
import java.util.ArrayDeque
import kotlin.concurrent.thread

/** Looks for Macs by Bonjour and by trying every address on the network, both at once. [found] comes on any thread. */
class Finder(context: Context, private val found: (FoundMac) -> Unit, private val finished: () -> Unit) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val waiting = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    @Volatile private var stopped = false
    private var listening = false

    private val discovery = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(type: String) {}
        override fun onDiscoveryStopped(type: String) {}
        override fun onStartDiscoveryFailed(type: String, error: Int) { listening = false }
        override fun onStopDiscoveryFailed(type: String, error: Int) {}
        override fun onServiceLost(info: NsdServiceInfo) {}
        override fun onServiceFound(info: NsdServiceInfo) { synchronized(waiting) { waiting.add(info) }; resolveNext() }
    }

    fun start() {
        try { listening = true; nsd.discoverServices("_phonemouse._tcp", NsdManager.PROTOCOL_DNS_SD, discovery) } catch (_: Exception) { listening = false }
        thread(isDaemon = true) {
            try { Scan.run { if (!stopped) found(it) } } catch (_: Exception) {}
            if (!stopped) finished()
        }
    }

    fun stop() {
        stopped = true
        if (listening) try { nsd.stopServiceDiscovery(discovery) } catch (_: Exception) {}
        listening = false
    }

    /** Android resolves one service at a time. */
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val next = synchronized(waiting) {
            if (resolving || stopped) return
            (waiting.pollFirst() ?: return).also { resolving = true }
        }
        val done = { synchronized(waiting) { resolving = false }; resolveNext() }
        try {
            nsd.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done()
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress; val port = info.port
                    if (host != null) thread(isDaemon = true) { MouseLink.probe(host, port, 2000)?.let { if (!stopped) found(it) } }
                    done()
                }
            })
        } catch (_: Exception) { done() }
    }
}
