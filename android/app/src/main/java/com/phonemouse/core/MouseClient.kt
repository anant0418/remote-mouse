package com.phonemouse.core

import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.GeneralSecurityException
import java.util.ArrayDeque
import javax.crypto.Cipher
import kotlin.concurrent.thread

/** A Mac seen on the network. */
data class FoundMac(val id: String, val name: String, val host: String, val port: Int)

/** A Mac this phone has paired with. */
data class SavedMac(val id: String, val name: String, val host: String, val port: Int, val key: ByteArray)

enum class Refusal { UnknownPhone, NotPairing, WrongCode, WrongMac }
class RefusedException(val why: Refusal) : IOException(why.name)

fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

/** An open, encrypted link to one Mac. Callbacks come on the reader's thread. */
class MouseLink private constructor(
    private val socket: Socket,
    private val input: DataInputStream,
    private val seal: Sealer,
    private val open: Sealer,
    val mac: SavedMac,
) {
    interface Listener {
        fun onStatus(allowed: Boolean, macName: String)
        fun onClipboard(text: String)
        fun onSettings(speed: Int, tap: Boolean, natural: Boolean)
        fun onClosed()
    }

    private val queue = ArrayDeque<Command>()
    private val lock = Object()
    @Volatile private var closed = false

    fun start(phoneName: String, listener: Listener) {
        socket.soTimeout = 6000 // the Mac answers a ping every two seconds
        send(Command.Name(phoneName))
        thread(name = "mouse-write", isDaemon = true) {
            try {
                while (true) {
                    val next = synchronized(lock) {
                        if (queue.isEmpty() && !closed) lock.wait(2000)
                        if (closed) return@thread
                        queue.pollFirst() ?: Command.Ping
                    }
                    writeFrame(socket.getOutputStream(), seal.run(next.bytes()))
                    pingIfDue()
                }
            } catch (_: Exception) { close() }
        }
        thread(name = "mouse-read", isDaemon = true) {
            try { while (true) handle(open.run(readFrame(input)), listener) } catch (_: Exception) {}
            close()
            listener.onClosed()
        }
    }

    private var lastPing = System.nanoTime()
    /** While the finger keeps moving the queue is never idle, so pings have to go in between. */
    private fun pingIfDue() {
        val now = System.nanoTime()
        if (now - lastPing > 1_500_000_000L) { lastPing = now; send(Command.Ping) }
    }

    private fun handle(m: ByteArray, l: Listener) {
        when (m[0].toInt()) {
            3 -> l.onStatus(m[1] == 1.toByte(), String(m, 2, m.size - 2))
            0x17 -> l.onClipboard(String(m, 1, m.size - 1))
            0x20 -> l.onSettings(m[1].toInt(), m[2].toInt() and 1 != 0, m[2].toInt() and 2 != 0)
        }
    }

    /** Never blocks. Movement that hasn't gone out yet is added together, so a slow network can't build up a lag. */
    fun send(c: Command): Unit = synchronized(lock) {
        if (closed) return
        val last = queue.peekLast()
        when {
            c is Command.Move && last is Command.Move -> { queue.pollLast(); queue.addLast(Command.Move(last.dx + c.dx, last.dy + c.dy)) }
            c is Command.Scroll && last is Command.Scroll -> { queue.pollLast(); queue.addLast(Command.Scroll(last.dx + c.dx, last.dy + c.dy)) }
            else -> queue.addLast(c)
        }
        lock.notifyAll()
    }

    /** Safe on the main thread: closing a plain TCP socket sends nothing of its own. */
    fun close() {
        synchronized(lock) { closed = true; lock.notifyAll() }
        try { socket.close() } catch (_: Exception) {}
    }

    companion object {
        private fun dial(host: String, port: Int, timeout: Int) = Socket().apply {
            try {
                tcpNoDelay = true
                connect(InetSocketAddress(host, port), timeout)
                soTimeout = 5000
            } catch (e: Exception) { close(); throw e }
        }

        /** Asks whatever is at this address whether it is a Mac running Phone Mouse. */
        fun probe(host: String, port: Int = MOUSE_PORT, timeout: Int = 900): FoundMac? = try {
            dial(host, port, timeout).use { s ->
                s.soTimeout = 1500
                writeFrame(s.getOutputStream(), byteArrayOf(9))
                val r = readFrame(DataInputStream(s.getInputStream()))
                if (r.size >= 17 && r[0] == 9.toByte()) FoundMac(r.copyOfRange(1, 17).hex(), String(r, 17, r.size - 17), host, port) else null
            }
        } catch (_: Exception) { null }

        /** Asks the Mac to show its code. */
        fun knock(host: String, port: Int) {
            try { dial(host, port, 1500).use { writeFrame(it.getOutputStream(), byteArrayOf(8)) } } catch (_: Exception) {}
        }

        fun pair(found: FoundMac, phoneId: ByteArray, code: String): MouseLink = open(found.host, found.port, phoneId, found.id, found.name, null, code)
        fun resume(saved: SavedMac, phoneId: ByteArray): MouseLink = open(saved.host, saved.port, phoneId, saved.id, saved.name, saved.key, null)

        private fun open(host: String, port: Int, phoneId: ByteArray, macId: String, macName: String, savedKey: ByteArray?, code: String?): MouseLink {
            val socket = dial(host, port, 2500)
            try {
                val input = DataInputStream(socket.getInputStream()); val out = socket.getOutputStream()
                val mine = Crypto.newKey()
                val hello = byteArrayOf(1, if (code != null) 1 else 2) + Crypto.encode(mine) + Crypto.random(16) + phoneId
                writeFrame(out, hello)
                val reply = readFrame(input)
                if (reply.size != 99 || reply[0] != 1.toByte()) throw IOException("unexpected answer")
                when (reply[1].toInt()) { 1 -> throw RefusedException(Refusal.UnknownPhone); 2 -> throw RefusedException(Refusal.NotPairing) }
                if (reply.copyOfRange(83, 99).hex() != macId) throw RefusedException(Refusal.WrongMac)
                val t = Crypto.sha256(hello, reply)
                val shared = Crypto.shared(mine, reply.copyOfRange(2, 67))
                val key = savedKey ?: run {
                    val n1 = Crypto.random(32)
                    writeFrame(out, byteArrayOf(2) + Crypto.proof(n1, "P", t, code!!))
                    val m = readFrame(input)
                    if (m.size != 65 || m[0] != 3.toByte() || !Crypto.same(m.copyOfRange(33, 65), Crypto.proof(m.copyOfRange(1, 33), "M", t, code)))
                        throw RefusedException(Refusal.WrongCode)
                    writeFrame(out, byteArrayOf(4) + n1)
                    Crypto.pairKey(shared, t)
                }
                val keys = Crypto.sessionKeys(shared, key, t)
                return MouseLink(socket, input, Sealer(keys.copyOfRange(0, 32), Cipher.ENCRYPT_MODE), Sealer(keys.copyOfRange(32, 64), Cipher.DECRYPT_MODE),
                    SavedMac(macId, macName, host, port, key))
            } catch (e: Exception) {
                socket.close()
                throw if (e is GeneralSecurityException || e is IllegalArgumentException) IOException(e) else e
            }
        }
    }
}
