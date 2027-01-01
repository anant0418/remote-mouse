import AppKit
import SwiftUI

final class AppDelegate: NSObject, NSApplicationDelegate, NSPopoverDelegate {
    private let model = AppModel()
    private let popover = NSPopover()
    private var item: NSStatusItem!

    func applicationDidFinishLaunching(_ notification: Notification) {
        item = NSStatusBar.system.statusItem(withLength: NSStatusItem.squareLength)
        item.button?.image = NSImage(systemSymbolName: "computermouse", accessibilityDescription: "Phone Mouse")
        item.button?.target = self
        item.button?.action = #selector(toggle)
        popover.behavior = .transient
        popover.delegate = self
        let host = NSHostingController(rootView: PanelView(model: model))
        host.sizingOptions = .preferredContentSize
        popover.contentViewController = host
        model.showPanel = { [weak self] in self?.show(byUser: false) }
        // The first time, or while something still needs doing, the panel opens by itself.
        if model.server.store.phones.isEmpty || !model.allowed { DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { self.show() } }
    }

    // Opening the app again, from Finder or Spotlight, shows the panel.
    func applicationShouldHandleReopen(_ sender: NSApplication, hasVisibleWindows flag: Bool) -> Bool {
        show()
        return false
    }

    @objc private func toggle() { if popover.isShown { popover.performClose(nil) } else { show() } }

    private func show(byUser: Bool = true) {
        guard !popover.isShown, let button = item.button else { return }
        NSApp.activate(ignoringOtherApps: true)
        popover.show(relativeTo: button.bounds, of: button, preferredEdge: .minY)
        model.panelOpened(byUser: byUser)
    }

    func popoverDidClose(_ notification: Notification) { model.panelClosed() }
}

let app = NSApplication.shared
let delegate = AppDelegate()
app.delegate = delegate
app.setActivationPolicy(.accessory)
app.run()
