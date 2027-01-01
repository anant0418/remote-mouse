import AppKit
import ApplicationServices
import PhoneMouseCore
import ServiceManagement

/// What the panel shows. Everything here runs on the main queue.
final class AppModel: ObservableObject {
    @Published var allowed = AXIsProcessTrusted()
    @Published var settings = MouseSettings()
    @Published var atLogin = SMAppService.mainApp.status == .enabled
    @Published private(set) var refresh = 0

    let server: MouseServer
    private let pointer = Pointer()
    private var timer: Timer?
    private var panelOpen = false
    private var busy: NSObjectProtocol?

    var showPanel: () -> Void = {}

    init() {
        let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        server = MouseServer(store: PhoneStore(folder: support.appendingPathComponent("Phone Mouse")), macName: Host.current().localizedName ?? "Mac")
        server.onChange = { [weak self] in self?.refresh += 1 }
        server.onCommand = { [weak self] in self?.handle($0) }
        server.onConnect = { [weak self] in
            guard let self else { return }
            // Without this, macOS slows an app with no window, and the pointer stutters.
            self.busy = self.busy ?? ProcessInfo.processInfo.beginActivity(options: [.userInitiatedAllowingIdleSystemSleep, .latencyCritical], reason: "A phone is moving the pointer")
            self.sendStatus()
        }
        server.onDisconnect = { [weak self] in
            guard let self else { return }
            self.pointer.letGo()
            if let busy = self.busy { ProcessInfo.processInfo.endActivity(busy) }
            self.busy = nil
        }
        server.onKnock = { [weak self] in
            self?.showPanel()
            self?.pairAnother(byUser: false)
        }
        server.start()
        timer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in self?.checkPermission() }
    }

    private func handle(_ command: Command) {
        switch command {
        case .settings(let new): settings = new
        case .clip(let text):
            NSPasteboard.general.clearContents()
            NSPasteboard.general.setString(text, forType: .string)
        case .getClip:
            var text = NSPasteboard.general.string(forType: .string) ?? ""
            while text.utf8.count > 60000 { text = String(text.prefix(text.count * 9 / 10)) }
            server.send(.clip(text))
        default: if allowed { pointer.run(command) }
        }
    }

    private func sendStatus() { server.send(.status(allowed: allowed, name: server.macName)) }

    private func checkPermission() {
        let now = AXIsProcessTrusted()
        guard now != allowed else { return }
        allowed = now
        sendStatus()
    }

    func askPermission() {
        _ = AXIsProcessTrustedWithOptions(["AXTrustedCheckOptionPrompt": true] as CFDictionary)
        if let url = URL(string: "x-apple.systempreferences:com.apple.preference.security?Privacy_Accessibility") { NSWorkspace.shared.open(url) }
    }

    func change(_ new: MouseSettings) {
        settings = new
        server.send(.settings(new))
    }

    func setAtLogin(_ on: Bool) {
        do { if on { try SMAppService.mainApp.register() } else { try SMAppService.mainApp.unregister() } } catch { NSSound.beep() }
        atLogin = SMAppService.mainApp.status == .enabled
    }

    // The code only works while the panel is open.
    func panelOpened(byUser: Bool) {
        panelOpen = true
        if server.store.phones.isEmpty, server.code == nil { server.startPairing(byUser: byUser) }
    }

    func panelClosed() {
        panelOpen = false
        server.stopPairing()
    }

    func pairAnother(byUser: Bool = true) {
        guard panelOpen, server.code == nil else { return }
        server.startPairing(byUser: byUser)
    }

    /// For typing in on the phone when it doesn't find this Mac.
    var address: String? {
        var list: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&list) == 0 else { return nil }
        defer { freeifaddrs(list) }
        var found: [(String, String)] = []
        var next = list
        while let item = next?.pointee {
            next = item.ifa_next
            guard let address = item.ifa_addr, address.pointee.sa_family == UInt8(AF_INET) else { continue }
            var host = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            guard getnameinfo(address, socklen_t(address.pointee.sa_len), &host, socklen_t(host.count), nil, 0, NI_NUMERICHOST) == 0 else { continue }
            let name = String(cString: item.ifa_name)
            if name.hasPrefix("en") { found.append((name, String(cString: host))) }
        }
        return found.first { !$0.1.hasPrefix("169.254") }?.1
    }
}
