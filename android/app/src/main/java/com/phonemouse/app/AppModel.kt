package com.phonemouse.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.phonemouse.core.*
import java.io.IOException
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.math.hypot

enum class Screen { Welcome, Find, Code, Permission, Pad, Settings }

/** Everything the screens show. Read and written on the main thread only. */
class AppModel(private val context: Context) {
    private val store = Store(context)
    private val main = Handler(Looper.getMainLooper())

    var screen by mutableStateOf(if (store.macs().isEmpty()) Screen.Welcome else Screen.Pad)
    val found = mutableStateListOf<FoundMac>()
    var searching by mutableStateOf(false); private set
    var findNote by mutableStateOf<String?>(null); private set
    var paired by mutableStateOf(store.macs().map { it.id }.toSet()); private set
    var mac by mutableStateOf(store.macs().firstOrNull()); private set
    var connected by mutableStateOf(false); private set
    private var allowed = true

    var digits by mutableStateOf(""); private set
    var codeNote by mutableStateOf<String?>(null); private set
    var joining by mutableStateOf(false); private set
    private var picked: FoundMac? = null

    var label by mutableStateOf("Slide to move, tap to click, side bar to scroll")
    var line by mutableStateOf(""); private set
    var keysOpen by mutableStateOf(false)
    var settingsNote by mutableStateOf("")

    var speed by mutableStateOf(store.int("speed", 6)); private set
    var scrollSpeed by mutableStateOf(store.int("scrollSpeed", 5)); private set
    var tap by mutableStateOf(store.flag("tap", true)); private set
    var natural by mutableStateOf(store.flag("natural", true)); private set
    var leftBar by mutableStateOf(store.flag("leftBar", false)); private set
    var vibrate by mutableStateOf(store.flag("vibrate", true)); private set
    var awake by mutableStateOf(store.flag("awake", true)); private set

    /** Set by the screen, which knows how to make the phone tick. */
    var buzz: () -> Unit = {}

    val gestures = PadGestures(::emit, { label = it }, ::fling)

    private var finder: Finder? = null
    private var link: MouseLink? = null
    @Volatile private var run = 0 // goes up whenever the current connection is no longer wanted
    private var front = false

    private val wifiLock = (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createWifiLock(
        @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF, "PhoneMouse",
    ).apply { setReferenceCounted(false) }

    init { applySettings() }

    // ---- app in front or not

    fun onStart() {
        front = true
        if (screen == Screen.Find) search() else mac?.let { if (screen == Screen.Pad || screen == Screen.Permission || screen == Screen.Settings) connect(it) }
    }

    fun onStop() { front = false; stopFinding(); drop() }

    // ---- finding and pairing

    fun search(note: String? = null) {
        drop(); stopFinding()
        found.clear(); findNote = note; searching = true; screen = Screen.Find
        lateinit var mine: Finder
        mine = Finder(context, { m -> main.post { if (finder === mine) add(m) } }, { main.post { if (finder === mine) searching = false } })
        finder = mine
        mine.start()
    }

    private fun add(m: FoundMac) {
        val i = found.indexOfFirst { it.id == m.id }
        if (i < 0) found.add(m)
    }

    private fun stopFinding() { finder?.stop(); finder = null; searching = false }

    fun tryAddress(text: String) {
        val host = text.trim()
        if (host.isEmpty()) return
        findNote = "Trying $host…"
        thread(isDaemon = true) {
            val m = MouseLink.probe(host, timeout = 3000)
            main.post {
                if (screen != Screen.Find) return@post
                if (m == null) findNote = "No Mac with Phone Mouse answered at $host." else pick(m)
            }
        }
    }

    fun pick(m: FoundMac) {
        stopFinding()
        val known = store.macs().firstOrNull { it.id == m.id }
        if (known != null) {
            screen = Screen.Pad
            connect(known.copy(name = m.name, host = m.host, port = m.port))
        } else {
            picked = m; digits = ""; codeNote = null; joining = false; screen = Screen.Code
            thread(isDaemon = true) { MouseLink.knock(m.host, m.port) }
        }
    }

    fun digit(d: Int) {
        if (joining) return
        if (digits.length == 6) digits = ""
        codeNote = null
        digits += d
        if (digits.length == 6) pair(digits)
    }

    fun deleteDigit() { if (!joining) { digits = digits.dropLast(1); codeNote = null } }

    private fun pair(code: String) {
        val m = picked ?: return
        joining = true
        thread(isDaemon = true) {
            val result = runCatching { MouseLink.pair(m, store.phoneId, code) }
            main.post {
                joining = false
                result.onSuccess { new ->
                    if (!front || screen != Screen.Code || picked != m) { new.close(); return@post }
                    store.save(new.mac); paired = paired + new.mac.id
                    connect(new.mac, new)
                }.onFailure { e ->
                    codeNote = when ((e as? RefusedException)?.why) {
                        Refusal.WrongCode -> "That code doesn’t match. The Mac now shows a new one."
                        Refusal.NotPairing -> "Click the mouse icon in the Mac’s menu bar, then type the code it shows."
                        else -> "Couldn’t reach the Mac. Check that both are on the same Wi‑Fi, then type the code again."
                    }
                }
            }
        }
    }

    // ---- the connection

    private fun drop() {
        run++
        gestures.cancel()
        link?.close(); link = null; connected = false
        if (wifiLock.isHeld) wifiLock.release()
    }

    /** Keeps the phone connected to this Mac until [drop], looking for it again if its address has changed. */
    private fun connect(target: SavedMac, first: MouseLink? = null) {
        drop()
        mac = target
        wifiLock.acquire()
        val me = run
        thread(isDaemon = true) {
            var at = target; var ready = first; var misses = 0
            while (me == run) {
                try {
                    val l = ready ?: MouseLink.resume(at, store.phoneId)
                    ready = null
                    val over = CountDownLatch(1)
                    main.post { if (me == run) link = l else l.close() }
                    l.start(Settings.Global.getString(context.contentResolver, "device_name") ?: Build.MODEL, Ears(me, l, over))
                    over.await()
                    misses = 0
                } catch (e: RefusedException) {
                    if (e.why == Refusal.UnknownPhone) {
                        main.post { if (me == run) search("${at.name} has forgotten this phone. Choose it to pair again.") }
                        return@thread
                    }
                    misses++
                } catch (_: IOException) { misses++ } catch (_: RuntimeException) { misses++ }
                if (me != run) break
                if (misses % 3 == 2) try {
                    Scan.run { if (it.id == at.id) at = at.copy(name = it.name, host = it.host, port = it.port) }
                } catch (_: Exception) {}
                Thread.sleep(if (misses == 0) 300 else 1200)
            }
        }
    }

    private inner class Ears(private val me: Int, private val l: MouseLink, private val over: CountDownLatch) : MouseLink.Listener {
        private fun ui(f: () -> Unit) { main.post { if (me == run) f() } }
        override fun onStatus(allowed: Boolean, macName: String) = ui {
            val now = l.mac.copy(name = macName)
            mac = now; store.save(now); paired = paired + now.id
            if (!connected) { connected = true; label = "Slide to move, tap to click, side bar to scroll"; sendSettings() }
            this@AppModel.allowed = allowed
            if (!allowed && (screen == Screen.Pad || screen == Screen.Code)) screen = Screen.Permission
            if (allowed && (screen == Screen.Permission || screen == Screen.Code)) screen = Screen.Pad
        }
        override fun onClipboard(text: String) = ui {
            if (text.isEmpty()) settingsNote = "The Mac’s clipboard has no text."
            else { clipboard.setPrimaryClip(ClipData.newPlainText("From the Mac", text)); settingsNote = "Copied to this phone." }
        }
        override fun onSettings(speed: Int, tap: Boolean, natural: Boolean) = ui {
            this@AppModel.speed = speed.coerceIn(1, 10); this@AppModel.tap = tap; this@AppModel.natural = natural
            keep()
        }
        override fun onClosed() { ui { connected = false; link = null; gestures.cancel() }; over.countDown() }
    }

    fun disconnect() = search()

    fun forget() {
        mac?.let { store.forget(it.id); paired = paired - it.id }
        mac = null
        search()
    }

    // ---- pad and keyboard

    private fun emit(c: Command) {
        if (c is Command.Button && c.down) { buzz(); line = "" } // a click can move the Mac's text cursor, so typing starts afresh
        link?.send(c)
    }

    fun click() { emit(Command.Button(false, true, 1)); emit(Command.Button(false, false, 1)); label = "Click" }

    private var flingRun = 0
    fun stopFling() { flingRun++ }

    private fun fling(vx: Float, vy: Float) {
        val me = ++flingRun
        var x = vx; var y = vy
        val step = object : Runnable {
            override fun run() {
                if (me != flingRun || hypot(x, y) < 0.04f) return
                link?.send(Command.Scroll(x * 16, y * 16))
                x *= 0.95f; y *= 0.95f
                main.postDelayed(this, 16)
            }
        }
        main.post(step)
    }

    fun action(a: Action, text: String) {
        buzz(); link?.send(Command.Do(a)); label = text; line = ""
        if (a == Action.Search) keysOpen = true
    }

    fun type(new: String) {
        typingChange(line, new)?.let { link?.send(it) }
        line = new
        label = "Typing on the Mac"
    }

    fun press(key: Key, mods: Int, text: String) {
        buzz(); link?.send(Command.Press(key, mods)); label = text
        line = if (key == Key.Delete && line.isNotEmpty()) line.dropLastCharacter() else ""
    }

    private fun String.dropLastCharacter(): String {
        // Matches what the Mac deletes: a whole emoji, or one sign.
        val cut = java.text.BreakIterator.getCharacterInstance().run { setText(this@dropLastCharacter); last(); previous() }
        val part = substring(cut)
        return if (part.any { it.isSurrogate() || it == '\uFE0F' }) substring(0, cut) else dropLast(1)
    }

    // ---- settings

    private fun keep() {
        store.set("speed", speed); store.set("scrollSpeed", scrollSpeed); store.set("tap", tap); store.set("natural", natural)
        store.set("leftBar", leftBar); store.set("vibrate", vibrate); store.set("awake", awake)
        applySettings()
    }

    private fun applySettings() { gestures.speed = speed; gestures.scrollSpeed = scrollSpeed; gestures.tapToClick = tap; gestures.natural = natural }
    private fun sendSettings() { link?.send(Command.Settings(speed, tap, natural)) }

    fun changeSpeed(v: Int) { if (v != speed) { speed = v; keep(); sendSettings() } }
    fun changeScrollSpeed(v: Int) { if (v != scrollSpeed) { scrollSpeed = v; keep() } }
    fun changeTap(v: Boolean) { tap = v; keep(); sendSettings() }
    fun changeNatural(v: Boolean) { natural = v; keep(); sendSettings() }
    fun changeLeftBar(v: Boolean) { leftBar = v; keep() }
    fun changeVibrate(v: Boolean) { vibrate = v; keep() }
    fun changeAwake(v: Boolean) { awake = v; keep() }

    private val clipboard get() = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    fun sendClipboard() {
        if (!connected) { settingsNote = "Not connected to the Mac."; return }
        var text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        if (text.isEmpty()) { settingsNote = "The phone’s clipboard has no text."; return }
        val whole = text.length
        while (text.toByteArray().size > 60000) text = text.take(text.length * 9 / 10)
        link?.send(Command.Clip(text))
        settingsNote = if (text.length < whole) "Sent the first part. The text was too long." else "Sent. Paste it on the Mac with ⌘ V."
    }

    fun getClipboard() { if (connected) link?.send(Command.GetClip) else settingsNote = "Not connected to the Mac." }
}
