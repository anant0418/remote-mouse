package com.phonemouse.core

import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Tries every address on this network. Bonjour is quicker, but some routers and phones block it. */
object Scan {
    fun neighbours(): List<String> {
        val out = LinkedHashSet<String>()
        for (nic in NetworkInterface.getNetworkInterfaces()) {
            if (!nic.isUp || nic.isLoopback || nic.isPointToPoint) continue
            for (a in nic.interfaceAddresses) {
                val ip = a.address as? Inet4Address ?: continue
                if (!ip.isSiteLocalAddress) continue
                val base = ip.hostAddress!!.substringBeforeLast('.')
                for (i in 1..254) "$base.$i".let { if (it != ip.hostAddress) out += it }
            }
        }
        return out.toList()
    }

    fun run(hosts: List<String> = neighbours(), port: Int = MOUSE_PORT, found: (FoundMac) -> Unit) {
        val pool = Executors.newFixedThreadPool(48)
        for (h in hosts) pool.execute { MouseLink.probe(h, port, 700)?.let(found) }
        pool.shutdown()
        pool.awaitTermination(12, TimeUnit.SECONDS)
        pool.shutdownNow()
    }
}
