import com.phonemouse.core.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** Runs the phone's code against the Mac's real server (PhoneMouseProbe). */
fun main(args: Array<String>) {
    var bad = 0
    fun ok(name: String, x: Boolean) { println((if (x) "ok   " else "FAIL ") + name); if (!x) bad++ }
    fun refused(f: () -> Unit) = try { f(); null } catch (e: RefusedException) { e.why }
    class Ears : MouseLink.Listener {
        val status = CountDownLatch(1); val clip = CountDownLatch(1); val closed = CountDownLatch(1); var text = ""
        override fun onStatus(allowed: Boolean, macName: String) { if (allowed && macName == "Test Mac") status.countDown() }
        override fun onClipboard(text: String) { this.text = text; clip.countDown() }
        override fun onSettings(speed: Int, tap: Boolean, natural: Boolean) {}
        override fun onClosed() = closed.countDown()
    }
    val port = args[0].toInt(); val code = args[1]; val me = Crypto.random(16)
    val mac = MouseLink.probe("127.0.0.1", port) ?: run { println("no answer"); exitProcess(1) }
    ok("probe", mac.name == "Test Mac")
    MouseLink.knock("127.0.0.1", port)
    ok("unknown phone refused", refused { MouseLink.resume(SavedMac(mac.id, "x", "127.0.0.1", port, ByteArray(32)), me) } == Refusal.UnknownPhone)
    ok("wrong code refused", refused { MouseLink.pair(mac, me, "000000") } == Refusal.WrongCode)
    ok("has to wait before the next try", refused { MouseLink.pair(mac, me, code) } == Refusal.NotPairing)
    Thread.sleep(2600)
    val link = MouseLink.pair(mac, me, code); val e = Ears(); link.start("Test phone", e)
    ok("pairs", e.status.await(3, TimeUnit.SECONDS))
    link.send(Command.Move(1.5f, -2f)); link.send(Command.Button(true, true, 1)); link.send(Command.Type(3, "हाँ 👋")); link.send(Command.Zoom(-2)); link.send(Command.Settings(8, false, true)); link.send(Command.GetClip)
    ok("clipboard", e.clip.await(3, TimeUnit.SECONDS) && e.text == "नमस्ते")
    Thread.sleep(9000); ok("stays open while idle", e.closed.count == 1L)
    val two = MouseLink.resume(link.mac, me); val e2 = Ears(); two.start("Test phone", e2)
    ok("reconnects with no code", e2.status.await(3, TimeUnit.SECONDS)); ok("the newer link replaces the older", e.closed.await(3, TimeUnit.SECONDS))
    val wrong = MouseLink.resume(link.mac.copy(key = ByteArray(32)), me); val e3 = Ears(); wrong.start("x", e3)
    ok("a wrong key gets nothing", e3.closed.await(4, TimeUnit.SECONDS) && e3.status.count == 1L); ok("and doesn't push out the real phone", e2.closed.count == 1L)
    two.close(); exitProcess(if (bad == 0) 0 else 1)
}
