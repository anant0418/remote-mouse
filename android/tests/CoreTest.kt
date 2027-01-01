import com.phonemouse.core.*
import java.io.DataInputStream
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import kotlin.concurrent.thread
import kotlin.system.exitProcess

var failed = 0
fun ok(name: String, x: Boolean) { println((if (x) "ok   " else "FAIL ") + name); if (!x) failed++ }

/** A Mac written from PROTOCOL.md, for tests. */
class FakeMac(val code: String, at: Int = 0) {
    val id = Crypto.random(16); val keys = HashMap<String, ByteArray>(); val got = CopyOnWriteArrayList<ByteArray>()
    val server = ServerSocket(at); val port get() = server.localPort
    @Volatile var pairing = true
    init { thread(isDaemon = true) { while (true) { val s = server.accept(); thread(isDaemon = true) { try { serve(s) } catch (_: Exception) {} finally { s.close() } } } } }
    private fun serve(s: java.net.Socket) {
        val i = DataInputStream(s.getInputStream()); val o = s.getOutputStream(); val h = readFrame(i)
        if (h[0] == 9.toByte()) { writeFrame(o, byteArrayOf(9) + id + "Test Mac".toByteArray()); return }
        val phone = h.copyOfRange(83, 99).hex(); val pair = h[1] == 1.toByte()
        val status = if (pair && !pairing) 2 else if (!pair && phone !in keys) 1 else 0
        val k = Crypto.newKey(); val r = byteArrayOf(1, status.toByte()) + Crypto.encode(k) + Crypto.random(16) + id
        writeFrame(o, r); if (status != 0) return
        val t = Crypto.sha256(h, r); val shared = Crypto.shared(k, h.copyOfRange(2, 67))
        if (pair) {
            val c = readFrame(i); val n = Crypto.random(32)
            writeFrame(o, byteArrayOf(3) + n + Crypto.proof(n, "M", t, code))
            val rev = readFrame(i)
            if (!Crypto.same(c.copyOfRange(1, 33), Crypto.proof(rev.copyOfRange(1, 33), "P", t, code))) return
            keys[phone] = Crypto.pairKey(shared, t)
        }
        val ks = Crypto.sessionKeys(shared, keys.getValue(phone), t)
        val dec = Sealer(ks.copyOfRange(0, 32), Cipher.DECRYPT_MODE); val enc = Sealer(ks.copyOfRange(32, 64), Cipher.ENCRYPT_MODE)
        while (true) {
            val m = dec.run(readFrame(i)); got += m
            when (m[0].toInt()) { 1 -> writeFrame(o, enc.run(byteArrayOf(1))); 2 -> writeFrame(o, enc.run(byteArrayOf(3, 1) + "Test Mac".toByteArray())); 0x18 -> writeFrame(o, enc.run(byteArrayOf(0x17) + "नमस्ते".toByteArray())) }
        }
    }
}

class Ears : MouseLink.Listener {
    val status = CountDownLatch(1); val clip = CountDownLatch(1); val closed = CountDownLatch(1); var text = ""
    override fun onStatus(allowed: Boolean, macName: String) { if (allowed && macName == "Test Mac") status.countDown() }
    override fun onClipboard(text: String) { this.text = text; clip.countDown() }
    override fun onSettings(speed: Int, tap: Boolean, natural: Boolean) {}
    override fun onClosed() = closed.countDown()
}
fun refused(f: () -> Unit) = try { f(); null } catch (e: RefusedException) { e.why }

fun gestures() {
    val out = ArrayList<Command>(); var flung = false
    val g = PadGestures({ out += it }, {}, { _, _ -> flung = true }); var t = 1000L
    fun f(vararg p: Finger) { t += 10; g.frame(t, p.toList()) }
    fun a(x: Int, y: Int, id: Long = 1) = Finger(id, x.toFloat(), y.toFloat())
    f(a(50, 50)); f(); ok("tap is a click", out == listOf(Command.Button(false, true, 1), Command.Button(false, false, 1)))
    out.clear(); t += 60; f(a(50, 50)); f(); ok("second tap is a double click", (out[0] as Command.Button).clicks == 2)
    out.clear(); t += 1000; f(a(50, 50)); f(a(53, 50)); ok("tiny wobble doesn't move", out.isEmpty()); f(a(80, 50)); f(a(90, 50)); f()
    ok("slide moves and doesn't click", out.isNotEmpty() && out.all { it is Command.Move && it.dx > 0 })
    out.clear(); t += 1000; f(a(50, 50)); f(); out.clear(); t += 50; f(a(50, 50)); f(a(70, 50)); f(a(80, 50)); f()
    ok("tap then slide drags", out.first() == Command.Button(false, true, 1) && out.last() == Command.Button(false, false, 1) && out.any { it is Command.Move })
    out.clear(); t += 1000; f(a(50, 50)); f(a(50, 50), a(90, 50, 2)); f(a(90, 50, 2)); f()
    ok("two-finger tap is a right click", out.size == 2 && (out[0] as Command.Button).right)
    out.clear(); t += 1000; f(a(50, 200)); f(a(50, 200), a(90, 200, 2)); for (i in 1..6) f(a(50, 200 - i * 12), a(90, 200 - i * 12, 2)); f()
    ok("two fingers up go down the page", out.isNotEmpty() && out.all { it is Command.Scroll && it.dy > 0 }); ok("letting go keeps rolling", flung)
    g.natural = false; out.clear(); t += 1000; f(a(50, 200)); f(a(50, 200), a(90, 200, 2)); for (i in 1..6) f(a(50, 200 - i * 12), a(90, 200 - i * 12, 2)); f(a(90, 128, 2)); f(a(190, 128, 2)); f()
    ok("natural off turns it round", out.all { it is Command.Scroll && it.dy < 0 }); g.natural = true
    out.clear(); t += 1000; f(a(100, 200)); f(a(100, 200), a(140, 200, 2)); for (i in 1..12) f(a(100 - i * 5, 200), a(140 + i * 5, 200, 2)); f()
    ok("pinch out zooms in", out.isNotEmpty() && out.all { it is Command.Zoom && it.steps > 0 })
    out.clear(); t += 1000; f(a(50, 200)); f(a(50, 200), a(90, 200, 2), a(130, 200, 3)); for (i in 1..6) f(a(50, 200 - i * 12), a(90, 200 - i * 12, 2), a(130, 200 - i * 12, 3)); f()
    ok("three fingers up is Mission Control, once", out == listOf<Command>(Command.Do(Action.MissionControl)))
    out.clear(); t += 1000; f(a(150, 200)); f(a(150, 200), a(190, 200, 2), a(230, 200, 3)); for (i in 1..6) f(a(150 - i * 12, 200), a(190 - i * 12, 200, 2), a(230 - i * 12, 200, 3)); f()
    ok("three fingers left is the next desktop", out == listOf<Command>(Command.Do(Action.NextSpace)))
    out.clear(); g.bar(10f); ok("bar down goes down the page", (out[0] as Command.Scroll).dy > 0)
    out.clear(); t += 1000; f(a(50, 50)); f(); out.clear(); t += 50; f(a(50, 50)); f(a(80, 50)); g.cancel(); ok("a cancelled drag lets go", out.last() == Command.Button(false, false, 1))
    g.tapToClick = false; out.clear(); t += 1000; f(a(50, 50)); f(); ok("tap to click can be off", out.isEmpty())
}

fun main() {
    val w = Crypto.hkdf(ByteArray(22) { 0x0b }, ByteArray(13) { it.toByte() }, String(ByteArray(0)), 1)
    ok("hkdf gives bytes", w.size == 1)
    val a = Crypto.newKey(); val b = Crypto.newKey()
    ok("ecdh agrees", Crypto.same(Crypto.shared(a, Crypto.encode(b)), Crypto.shared(b, Crypto.encode(a))))
    ok("off-curve key refused", try { Crypto.shared(a, Crypto.encode(b).also { it[40] = (it[40] + 1).toByte() }); false } catch (_: IllegalArgumentException) { true })
    val mac = FakeMac("482915"); val me = Crypto.random(16); val found = MouseLink.probe("127.0.0.1", mac.port)!!
    ok("probe names the Mac", found.name == "Test Mac" && found.id == mac.id.hex())
    ok("wrong code refused", refused { MouseLink.pair(found, me, "111111") } == Refusal.WrongCode); ok("wrong code saves nothing", mac.keys.isEmpty())
    val link = MouseLink.pair(found, me, "482915"); val e = Ears(); link.start("Phone", e)
    ok("pairs and hears the status", e.status.await(3, TimeUnit.SECONDS))
    for (i in 1..1000) link.send(Command.Move(1f, 0.5f)); link.send(Command.Button(false, true, 1)); link.send(Command.Type(2, "नमस्ते 👋")); link.send(Command.GetClip)
    ok("clipboard comes back", e.clip.await(3, TimeUnit.SECONDS) && e.text == "नमस्ते")
    val moved = mac.got.filter { it[0] == 0x10.toByte() }.sumOf { java.nio.ByteBuffer.wrap(it, 1, 8).float.toDouble() }
    ok("no movement is lost", moved == 1000.0)
    Thread.sleep(7000); ok("idle link stays open", e.closed.count == 1L); link.close(); ok("close is reported", e.closed.await(2, TimeUnit.SECONDS))
    val again = MouseLink.resume(link.mac, me); val e2 = Ears(); again.start("Phone", e2); ok("reconnects with no code", e2.status.await(3, TimeUnit.SECONDS)); again.close()
    ok("unknown phone refused", refused { MouseLink.resume(link.mac, Crypto.random(16)) } == Refusal.UnknownPhone)
    val bad = MouseLink.resume(link.mac.copy(key = ByteArray(32)), me); val e3 = Ears(); bad.start("x", e3); ok("wrong key gets nothing", e3.closed.await(3, TimeUnit.SECONDS) && e3.status.count == 1L)
    ok("another Mac at that address is refused", refused { MouseLink.resume(link.mac.copy(id = "00".repeat(16)), me) } == Refusal.WrongMac)
    mac.pairing = false; ok("no pairing while the panel is shut", refused { MouseLink.pair(found, me, "482915") } == Refusal.NotPairing)
    ok("typing adds", typingChange("hel", "help") == Command.Type(0, "p")); ok("autocorrect", typingChange("teh", "the ") == Command.Type(2, "he "))
    ok("emoji is one delete", typingChange("a👨‍👩‍👧", "a")!!.deletes == 1); ok("no change, nothing sent", typingChange("a", "a") == null)
    gestures()
    println(if (failed == 0) "all passed" else "$failed failed"); exitProcess(if (failed == 0) 0 else 1)
}
