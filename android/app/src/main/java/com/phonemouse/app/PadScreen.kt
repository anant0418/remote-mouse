package com.phonemouse.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonemouse.core.Action
import com.phonemouse.core.CMD
import com.phonemouse.core.Finger
import com.phonemouse.core.Key

private val GESTURES = listOf(
    "Slide 1 finger" to "Move pointer", "Tap" to "Click", "Tap twice" to "Double click", "Tap with 2 fingers" to "Right click",
    "Side bar, or slide 2 fingers" to "Scroll", "Pinch" to "Zoom", "Tap, then slide" to "Drag", "3 fingers up" to "Mission Control", "3 fingers sideways" to "Switch desktop",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Pad(m: AppModel) {
    val typing = WindowInsets.isImeVisible
    val view = LocalView.current
    DisposableEffect(m.awake) { view.keepScreenOn = m.awake; onDispose { view.keepScreenOn = false } }
    var help by remember { mutableStateOf(false) }
    BackHandler(help || m.keysOpen) { if (help) help = false else m.keysOpen = false }

    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(m.mac?.name ?: "Mac", fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).background(if (m.connected) C.Green else C.Amber, CircleShape))
                    Text(if (m.connected) "Connected" else "Connecting…", fontSize = 13.sp, lineHeight = 18.sp, color = C.Dim)
                }
            }
            RoundIcon(Icons.Tune, "Settings", C.Raised) { m.screen = Screen.Settings }
        }

        Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(C.Well)) {
            if (m.connected) {
                Touch(m)
                Text(
                    m.label, Modifier.padding(start = if (m.leftBar) 72.dp else 20.dp, end = 66.dp, top = 14.dp).height(48.dp).wrapContentHeight().semantics { liveRegion = LiveRegionMode.Polite },
                    C.Dim, 15.sp, lineHeight = 20.sp,
                )
                ScrollBar(m, Modifier.align(if (m.leftBar) Alignment.CenterStart else Alignment.CenterEnd).padding(start = 10.dp, end = 10.dp, top = if (typing) 62.dp else 72.dp, bottom = if (typing) 8.dp else 14.dp))
                if (help) Column(
                    Modifier.padding(start = 12.dp, end = 12.dp, top = 68.dp, bottom = 12.dp).clip(RoundedCornerShape(20.dp)).background(C.Raised).verticalScroll(rememberScrollState()).padding(18.dp),
                    Arrangement.spacedBy(10.dp),
                ) {
                    GESTURES.forEach { (what, does) ->
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
                            Text(what, Modifier.weight(1f), C.Dim, 14.sp)
                            Text(does, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
                        }
                    }
                }
                RoundIcon(Icons.Info, if (help) "Hide gestures" else "Show gestures", tint = C.Dim, modifier = Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 10.dp)) { help = !help }
            } else Unreachable(m)
        }

        if (m.keysOpen && m.connected) Keys(m)

        // The phone's own keyboard needs the room, and the pad has to stay usable above it.
        if (!typing) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            BarButton(Icons.Keyboard, "Keyboard", m.keysOpen) { m.keysOpen = !m.keysOpen; help = false }
            BarButton(Icons.Windows, "Windows") { m.action(Action.MissionControl, "Mission Control") }
            BarButton(Icons.Desktop, "Desktop") { m.action(Action.Desktop, "Show desktop") }
            BarButton(Icons.Search, "Search") { m.action(Action.Search, "Type an app name, then return") }
        }
    }
}

@Composable
private fun BoxScope.Unreachable(m: AppModel) {
    // A quick reconnect shouldn't flash an error.
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(2500); late = true }
    if (late) Column(Modifier.align(Alignment.Center).padding(28.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Text("Can’t reach ${m.mac?.name ?: "the Mac"}", fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        Body("It may be asleep or on another Wi‑Fi, or Phone Mouse may be closed on it. The phone keeps trying and reconnects by itself.", align = TextAlign.Center)
        PlainButton("Choose another Mac") { m.search() }
    }
}

@Composable
private fun Touch(m: AppModel) {
    var dot by remember { mutableStateOf<Offset?>(null) }
    Box(
        Modifier.fillMaxSize().systemGestureExclusion()
            .semantics { contentDescription = "Trackpad"; onClick("Click") { m.click(); true } }
            .pointerInput(m) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        val down = e.changes.filter { it.pressed }
                        // When Android takes a touch away, such as for its own gesture, Compose reports the fingers as lifted and already used.
                        val taken = down.isEmpty() && e.changes.any { it.isConsumed }
                        if (taken) m.gestures.cancel() else {
                            if (down.any { !it.previousPressed }) m.stopFling()
                            m.gestures.frame(e.changes[0].uptimeMillis, down.map { Finger(it.id.value, it.position.x / density, it.position.y / density) })
                        }
                        e.changes.forEach { it.consume() }
                        dot = down.firstOrNull()?.position
                    }
                }
            }
            .drawBehind { dot?.let { drawCircle(C.Blue.copy(alpha = 0.35f), 36.dp.toPx(), it) } },
    )
}

@Composable
private fun ScrollBar(m: AppModel, modifier: Modifier) {
    var at by remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    BoxWithConstraints(
        modifier.width(48.dp).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(C.Raised)
            .semantics {
                contentDescription = "Scroll bar"
                customActions = listOf(CustomAccessibilityAction("Scroll down") { m.gestures.bar(60f); true }, CustomAccessibilityAction("Scroll up") { m.gestures.bar(-60f); true })
            }
            .pointerInput(m) {
                awaitEachGesture {
                    val first = awaitFirstDown(); first.consume()
                    m.stopFling(); m.buzz(); held = true
                    val most = (size.height / 2f - 76.dp.toPx()).coerceAtLeast(0f)
                    try {
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                            if (!c.pressed) break
                            val dy = c.position.y - c.previousPosition.y
                            c.consume()
                            m.gestures.bar(dy / density)
                            at = (c.position.y - first.position.y).coerceIn(-most, most)
                        }
                    } finally { held = false; at = 0f }
                }
            }
            .drawBehind {
                val w = 12.dp.toPx(); val h = minOf(72.dp.toPx(), size.height / 3)
                drawRoundRect(if (held) C.Blue else C.Line, Offset((size.width - w) / 2, (size.height - h) / 2 + at), androidx.compose.ui.geometry.Size(w, h), androidx.compose.ui.geometry.CornerRadius(w / 2))
            },
    ) {
        if (maxHeight > 130.dp) Icon(Icons.Up, null, Modifier.align(Alignment.TopCenter).padding(top = 12.dp).size(22.dp), C.Dim)
        if (maxHeight > 130.dp) Icon(Icons.Down, null, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp).size(22.dp), C.Dim)
    }
}

@Composable
private fun Keys(m: AppModel) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Text("Type on the Mac", fontSize = 13.sp, color = C.Dim)
        BasicTextField(
            m.line, m::type, Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Type on the Mac" },
            textStyle = TextStyle(C.Text, 17.sp), cursorBrush = SolidColor(C.Blue), singleLine = true,
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { m.press(Key.Return, 0, "Return") }),
            decorationBox = { field -> Box(Modifier.heightIn(min = 52.dp).background(C.Well, RoundedCornerShape(14.dp)).border(1.dp, C.Line, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp), Alignment.CenterStart) { field() } },
        )
    }
    KeyRow {
        KeyButton("⌘ C", "Copy") { m.press(Key.C, CMD, "Copied") }
        KeyButton("⌘ V", "Paste") { m.press(Key.V, CMD, "Pasted") }
        KeyButton("⌘ Z", "Undo") { m.press(Key.Z, CMD, "Undo") }
        KeyButton("⌘ Tab", "Switch app") { m.press(Key.Tab, CMD, "Switched app") }
    }
    KeyRow {
        KeyButton("esc", "Escape") { m.press(Key.Escape, 0, "Escape") }
        KeyButton("space", "Space") { m.press(Key.Space, 0, "Space") }
        KeyButton("delete", "Delete") { m.press(Key.Delete, 0, "Delete") }
        KeyButton("return", "Return") { m.press(Key.Return, 0, "Return") }
    }
}

@Composable
private fun KeyRow(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), content = content)

@Composable
private fun RowScope.KeyButton(text: String, name: String, onClick: () -> Unit) =
    Block(Modifier.weight(1f).height(48.dp).semantics { contentDescription = name }, 12.dp, onClick = onClick) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1) }

@Composable
private fun RowScope.BarButton(icon: ImageVector, name: String, on: Boolean = false, onClick: () -> Unit) =
    Block(Modifier.weight(1f).heightIn(min = 64.dp).semantics { selected = on }, 20.dp, if (on) C.Blue else C.Raised, onClick) {
        Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(22.dp), if (on) C.OnBlue else C.Text)
            Text(name, color = if (on) C.OnBlue else C.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
