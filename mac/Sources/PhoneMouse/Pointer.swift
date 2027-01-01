import AppKit
import IOKit.pwr_mgt
import PhoneMouseCore

/// Turns the phone's commands into real pointer and keyboard events. Needs the Accessibility permission.
final class Pointer {
    private let source: CGEventSource? = {
        let s = CGEventSource(stateID: .combinedSessionState)
        s?.localEventsSuppressionInterval = 0 // the Mac's own trackpad keeps working at the same time
        return s
    }()
    private var place = CGPoint.zero
    private var placedAt = Date.distantPast
    private var held: Set<Bool> = [] // true is the right button
    private var scrollRest = CGPoint.zero
    private var wokeAt = Date.distantPast
    private var activity: IOPMAssertionID = 0

    func run(_ command: Command) {
        stayAwake()
        switch command {
        case .move(let dx, let dy): move(CGFloat(dx), CGFloat(dy))
        case .button(let right, let down, let clicks): button(right, down, clicks)
        case .scroll(let dx, let dy): scroll(CGFloat(dx), CGFloat(dy))
        case .type(let deletes, let text): type(deletes, text)
        case .press(let key, let mods): if let code = Self.keys[key] { press(code, mods) }
        case .action(let n): action(n)
        case .zoom(let steps): for _ in 0..<min(10, abs(steps)) { press(steps > 0 ? 24 : 27, 1) }
        default: break
        }
    }

    /// The phone has gone: don't leave a button held down.
    func letGo() { for right in held { button(right, false, 1) } }

    // MARK: pointer

    private var now: CGPoint {
        // Right after a post, the system can still report the place before it.
        Date().timeIntervalSince(placedAt) < 0.15 ? place : (CGEvent(source: nil)?.location ?? place)
    }

    private func move(_ dx: CGFloat, _ dy: CGFloat) {
        let from = now
        let to = inside(CGPoint(x: from.x + dx, y: from.y + dy), from)
        let type: CGEventType = held.contains(false) ? .leftMouseDragged : held.contains(true) ? .rightMouseDragged : .mouseMoved
        guard let event = CGEvent(mouseEventSource: source, mouseType: type, mouseCursorPosition: to, mouseButton: held == [true] ? .right : .left) else { return }
        event.setIntegerValueField(.mouseEventDeltaX, value: Int64(dx.rounded()))
        event.setIntegerValueField(.mouseEventDeltaY, value: Int64(dy.rounded()))
        event.post(tap: .cghidEventTap)
        place = to
        placedAt = Date()
    }

    /// Keeps the pointer on a screen, and lets it cross from one to the next.
    private func inside(_ p: CGPoint, _ from: CGPoint) -> CGPoint {
        var ids = [CGDirectDisplayID](repeating: 0, count: 16)
        var count: UInt32 = 0
        CGGetActiveDisplayList(16, &ids, &count)
        let screens = ids.prefix(Int(count)).map { CGDisplayBounds($0) }
        if screens.contains(where: { $0.contains(p) }) { return p }
        guard let s = screens.first(where: { $0.contains(from) }) ?? screens.first else { return p }
        return CGPoint(x: min(max(p.x, s.minX), s.maxX - 1), y: min(max(p.y, s.minY), s.maxY - 1))
    }

    private func button(_ right: Bool, _ down: Bool, _ clicks: Int) {
        let type: CGEventType = right ? (down ? .rightMouseDown : .rightMouseUp) : (down ? .leftMouseDown : .leftMouseUp)
        let at = now
        guard let event = CGEvent(mouseEventSource: source, mouseType: type, mouseCursorPosition: at, mouseButton: right ? .right : .left) else { return }
        event.setIntegerValueField(.mouseEventClickState, value: Int64(clicks))
        event.post(tap: .cghidEventTap)
        if down { held.insert(right) } else { held.remove(right) }
    }

    private func scroll(_ dx: CGFloat, _ dy: CGFloat) {
        let x = scrollRest.x + dx, y = scrollRest.y + dy
        let wholeX = x.rounded(.towardZero), wholeY = y.rounded(.towardZero)
        scrollRest = CGPoint(x: x - wholeX, y: y - wholeY)
        guard wholeX != 0 || wholeY != 0 else { return }
        let limit: CGFloat = 4000
        CGEvent(scrollWheelEvent2Source: source, units: .pixel, wheelCount: 2,
                wheel1: Int32(-max(-limit, min(limit, wholeY))), wheel2: Int32(-max(-limit, min(limit, wholeX))), wheel3: 0)?
            .post(tap: .cghidEventTap)
    }

    // MARK: keyboard

    private static let keys: [Int: CGKeyCode] = [1: 8, 2: 9, 3: 6, 4: 48, 5: 53, 6: 49, 7: 51, 8: 36]
    private static let modifiers: [(bit: Int, key: CGKeyCode, flag: CGEventFlags)] = [
        (1, 55, .maskCommand), (2, 56, .maskShift), (4, 58, .maskAlternate), (8, 59, .maskControl)
    ]

    private func key(_ code: CGKeyCode, _ down: Bool, _ flags: CGEventFlags) {
        guard let event = CGEvent(keyboardEventSource: source, virtualKey: code, keyDown: down) else { return }
        event.flags = flags
        event.post(tap: .cghidEventTap)
    }

    private func press(_ code: CGKeyCode, _ mods: Int = 0, extra: CGEventFlags = []) {
        // The modifier keys go down and up too: the app switcher and desktop switching watch for that.
        let used = Self.modifiers.filter { mods & $0.bit != 0 }
        var flags: CGEventFlags = []
        for m in used { flags.insert(m.flag); key(m.key, true, flags) }
        key(code, true, flags.union(extra))
        key(code, false, flags.union(extra))
        for m in used.reversed() { flags.remove(m.flag); key(m.key, false, flags) }
    }

    private func type(_ deletes: Int, _ text: String) {
        for _ in 0..<min(deletes, 500) { press(51) }
        for (i, line) in text.components(separatedBy: "\n").enumerated() {
            if i > 0 { press(36) }
            // An event carries about twenty UTF-16 units. Whole characters only, so an emoji is never cut in two.
            var part: [UniChar] = []
            for character in line {
                let units = Array(String(character).utf16)
                if part.count + units.count > 20, !part.isEmpty { write(part); part = [] }
                part += units
            }
            if !part.isEmpty { write(part) }
        }
    }

    private func write(_ units: [UniChar]) {
        for down in [true, false] {
            guard let event = CGEvent(keyboardEventSource: source, virtualKey: 0, keyDown: down) else { return }
            event.flags = []
            event.keyboardSetUnicodeString(stringLength: units.count, unicodeString: units)
            event.post(tap: .cghidEventTap)
        }
    }

    // MARK: actions

    private func action(_ n: Int) {
        switch n {
        case 1: missionControl([])
        case 2: missionControl(["1"])
        case 3: press(49, 1)
        case 4: press(124, 8, extra: [.maskSecondaryFn, .maskNumericPad])
        case 5: press(123, 8, extra: [.maskSecondaryFn, .maskNumericPad])
        default: break
        }
    }

    private func missionControl(_ arguments: [String]) {
        let task = Process()
        task.executableURL = URL(fileURLWithPath: "/System/Applications/Mission Control.app/Contents/MacOS/Mission Control")
        task.arguments = arguments
        try? task.run()
    }

    /// Wakes a dark screen and keeps it on while the phone is in use, as a real mouse does.
    private func stayAwake() {
        guard Date().timeIntervalSince(wokeAt) > 20 else { return }
        wokeAt = Date()
        IOPMAssertionDeclareUserActivity("Phone Mouse" as CFString, kIOPMUserActiveLocal, &activity)
    }
}
