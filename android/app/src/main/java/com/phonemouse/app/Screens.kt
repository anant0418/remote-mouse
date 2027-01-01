package com.phonemouse.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun PhoneMouseApp(m: AppModel) = Theme {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
        when (m.screen) {
            Screen.Welcome -> Welcome(m)
            Screen.Find -> Find(m)
            Screen.Code -> Code(m)
            Screen.Permission -> Permission(m)
            Screen.Pad -> Pad(m)
            Screen.Settings -> SettingsScreen(m)
        }
    }
}

@Composable
private fun Welcome(m: AppModel) = Column(Modifier.fillMaxSize()) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Box(Modifier.size(76.dp, 112.dp).border(3.dp, C.Blue, RoundedCornerShape(38.dp)).padding(top = 22.dp), Alignment.TopCenter) {
            Box(Modifier.size(6.dp, 22.dp).background(C.Blue, RoundedCornerShape(3.dp)))
        }
        Title("Use this phone as your Mac’s mouse")
        Body("Open Phone Mouse on the Mac first. Keep the phone and the Mac on the same Wi‑Fi.")
    }
    MainButton("Find my Mac") { m.search() }
}

@Composable
private fun Find(m: AppModel) {
    BackHandler { m.screen = Screen.Welcome }
    var open by rememberSaveable { mutableStateOf(false) }
    var address by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) {
            RoundIcon(Icons.Back, "Back") { m.screen = Screen.Welcome }
            Title("Choose your Mac")
            Text(
                m.findNote ?: when {
                    m.found.isNotEmpty() -> "Found on this Wi‑Fi"
                    m.searching -> "Looking on this Wi‑Fi…"
                    else -> "No Mac found. Check that Phone Mouse is open on the Mac and that both are on the same Wi‑Fi."
                },
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, C.Dim, 14.sp, lineHeight = 20.sp,
            )
            m.found.forEach { mac ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 76.dp).clip(RoundedCornerShape(20.dp)).background(C.Raised).clickable(role = Role.Button) { m.pick(mac) }.padding(horizontal = 18.dp, vertical = 12.dp),
                    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
                ) {
                    Icon(Icons.Laptop, null, Modifier.size(26.dp), C.Blue)
                    Column {
                        Text(mac.name, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        Text(if (mac.id in m.paired) "Paired, tap to connect" else "Ready to pair", fontSize = 13.sp, color = C.Dim)
                    }
                }
            }
            if (!m.searching && m.found.isEmpty()) PlainButton("Look again") { m.search() }
            if (open) {
                OutlinedTextField(
                    address, { address = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("IP address shown on the Mac") }, placeholder = { Text("192.168.1.20") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { m.tryAddress(address) }),
                )
                MainButton("Connect") { m.tryAddress(address) }
            }
        }
        if (!open) PlainButton("Not listed? Enter its IP address", Modifier.fillMaxWidth()) { open = true }
    }
}

@Composable
private fun Code(m: AppModel) {
    BackHandler { m.search() }
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp)) {
            RoundIcon(Icons.Back, "Back") { m.search() }
            Title("Type the code from your Mac")
            Body("It’s in the Phone Mouse panel, at the top right of the Mac’s screen.")
            val wrong = m.codeNote != null
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "${m.digits.length} of 6 digits typed" }, Arrangement.spacedBy(8.dp)) {
                repeat(6) { i ->
                    val line = if (wrong) C.Red else if (i == m.digits.length) C.Blue else Color(0xFF44464F)
                    Box(Modifier.weight(1f).height(60.dp).background(C.Well, RoundedCornerShape(14.dp)).border(2.dp, line, RoundedCornerShape(14.dp)), Alignment.Center) {
                        Text(m.digits.getOrNull(i)?.toString() ?: "", fontSize = 26.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Text(m.codeNote ?: if (m.joining) "Pairing…" else "You only do this once.", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, if (wrong) C.Red else C.Dim, 15.sp, lineHeight = 22.sp)
        }
        for (row in listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), listOf(-1, 0, -2))) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            for (d in row) when (d) {
                -1 -> Spacer(Modifier.weight(1f))
                -2 -> Block(Modifier.weight(1f).height(60.dp).semantics { contentDescription = "Delete digit" }, 20.dp, Color.Transparent, { m.deleteDigit() }) { Icon(Icons.Erase, null, Modifier.size(24.dp), C.Text) }
                else -> Block(Modifier.weight(1f).height(60.dp), 20.dp, onClick = { m.buzz(); m.digit(d) }) { Text("$d", fontSize = 22.sp, fontWeight = FontWeight.Medium) }
            }
        }
    }
}

@Composable
private fun Permission(m: AppModel) {
    BackHandler { m.search() }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            Icon(Icons.LaptopOk, null, Modifier.size(64.dp), C.Blue)
            Title("Now allow it on the Mac")
            Body("In the Phone Mouse panel on the Mac, press Open Accessibility settings and turn on Phone Mouse. macOS asks this before any app can move the pointer.")
            Body("This phone carries on by itself after that.")
        }
        PlainButton("Cancel", Modifier.fillMaxWidth()) { m.search() }
    }
}

@Composable
private fun SettingsScreen(m: AppModel) {
    val back = { m.settingsNote = ""; m.screen = Screen.Pad }
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RoundIcon(Icons.Back, "Back", onClick = back)
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.Medium)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            Card {
                Speed("Pointer speed", m.speed, m::changeSpeed)
                Speed("Scroll speed", m.scrollSpeed, m::changeScrollSpeed)
            }
            Card {
                Choice("Tap to click", m.tap, m::changeTap)
                Choice("Natural scrolling, 2 fingers", m.natural, m::changeNatural)
                Choice("Scroll bar on the left", m.leftBar, m::changeLeftBar)
                Choice("Vibrate on click", m.vibrate, m::changeVibrate)
                Choice("Keep the screen on", m.awake, m::changeAwake)
            }
            Card {
                Line("Send phone clipboard to Mac", C.Blue) { m.sendClipboard() }
                Line("Copy Mac clipboard to phone", C.Blue) { m.getClipboard() }
            }
            Card {
                Line("Disconnect", C.Blue) { m.disconnect() }
                Line("Forget this Mac", C.Red) { m.forget() }
            }
        }
        Text(m.settingsNote, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, C.Dim, 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().background(C.Raised, RoundedCornerShape(20.dp)).padding(horizontal = 18.dp, vertical = 10.dp), content = content)

@Composable
private fun Speed(name: String, value: Int, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) { Text(name, fontSize = 16.sp); Text("$value", fontSize = 16.sp, color = C.Dim) }
    Slider(value.toFloat(), { change(it.roundToInt()) }, Modifier.semantics { contentDescription = name }, valueRange = 1f..10f)
}

@Composable
private fun Choice(name: String, on: Boolean, change: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(on, role = Role.Switch, onValueChange = change), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), fontSize = 16.sp)
        Switch(on, null)
    }

@Composable
private fun Line(name: String, color: Color, onClick: () -> Unit) =
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), Alignment.CenterStart) { Text(name, color = color, fontSize = 16.sp, fontWeight = FontWeight.Medium) }
