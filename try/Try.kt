import com.phonemouse.core.*
import java.io.File
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess
object TryMac { @JvmStatic fun main(a: Array<String>) { val m = FakeMac("482915", 47813); var n = 0
    while (true) { Thread.sleep(100); while (n < m.got.size) { val b = m.got[n++]; if (b[0] != 1.toByte()) println(b.hex().take(60) + if (b[0] == 0x13.toByte()) " text=" + String(b, 3, b.size - 3) else "") } } } }
object TryPhone { @JvmStatic fun main(a: Array<String>) {
    val id = ByteArray(16) { 7 }; val key = ByteArray(32) { 9 }; val macId = ByteArray(16) { 5 }
    if (a[0] == "seed") { val b = Base64.getEncoder(); File(a[1]).writeText("""{"macID":"${b.encodeToString(macId)}","phones":[{"id":"${id.hex()}","name":"Android phone","key":"${b.encodeToString(key)}"}]}"""); return }
    val l = MouseLink.resume(SavedMac(macId.hex(), "m", "127.0.0.1", 47813, key), id); val s = CountDownLatch(1); var allowed = false
    l.start("Moto G86 Power", object : MouseLink.Listener { override fun onStatus(x: Boolean, macName: String) { allowed = x; println("status allowed=$x name=$macName"); s.countDown() }
        override fun onClipboard(text: String) { println("clip=$text") } ; override fun onSettings(speed: Int, tap: Boolean, natural: Boolean) {} ; override fun onClosed() { println("closed") } })
    s.await(5, TimeUnit.SECONDS)
    when (a[0]) {
        "move" -> for (i in 1..50) { l.send(Command.Move(a[1].toFloat() / 50, a[2].toFloat() / 50)); Thread.sleep(8) }
        "click" -> { l.send(Command.Button(a[1] == "right", true, 1)); l.send(Command.Button(a[1] == "right", false, 1)) }
        "type" -> { l.send(Command.Type(0, a[1])); Thread.sleep(300); l.send(Command.Type(3, "the end")); l.send(Command.Press(Key.Return)) }
        "scroll" -> for (i in 1..20) { l.send(Command.Scroll(0f, a[1].toFloat() / 20)); Thread.sleep(16) }
        "do" -> l.send(Command.Do(Action.valueOf(a[1])))
        "clip" -> { l.send(Command.Clip("from the phone")); l.send(Command.GetClip) }
        "stay" -> Thread.sleep(8000)
    }
    Thread.sleep(700); l.close(); exitProcess(0) } }
