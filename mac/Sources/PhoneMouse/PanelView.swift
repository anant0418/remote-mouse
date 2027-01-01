import PhoneMouseCore
import SwiftUI

/// The menu bar panel, mockup RM5.
struct PanelView: View {
    @ObservedObject var model: AppModel

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack {
                Text("Phone Mouse").font(.system(size: 17, weight: .semibold))
                Spacer()
                Text(status).font(.system(size: 13, weight: .medium)).foregroundStyle(model.server.phone == nil ? Color.secondary : Color.green)
            }
            if let problem = model.server.problem { Text(problem).font(.system(size: 13)).foregroundStyle(.red).fixedSize(horizontal: false, vertical: true) }
            if let code = model.server.code { codeCard(code) } else { phones }
            if !model.allowed { permission }
            if model.server.phone != nil { pointerSettings }
            Toggle("Open at login", isOn: Binding(get: { model.atLogin }, set: { model.setAtLogin($0) })).toggleStyle(WideSwitch())
            HStack {
                if model.server.phone != nil { Button("Disconnect") { model.server.disconnect() } }
                Spacer()
                Button("Quit") { NSApp.terminate(nil) }
            }
            .controlSize(.large)
        }
        .padding(20)
        .frame(width: 340)
    }

    private var status: String {
        if model.server.phone != nil { return "Connected" }
        return model.server.code != nil ? "Waiting for phone" : "Not connected"
    }

    private func codeCard(_ code: String) -> some View {
        card {
            VStack(spacing: 6) {
                Text("Type this code on your phone").font(.system(size: 13))
                Text(code.prefix(3) + " " + code.suffix(3))
                    .font(.system(size: 40, weight: .semibold).monospacedDigit()).kerning(2)
                    .accessibilityLabel(code.map(String.init).joined(separator: " "))
                if let address = model.address {
                    Text("Phone can’t find this Mac? Its address is \(address)")
                        .font(.system(size: 12)).foregroundStyle(.secondary).multilineTextAlignment(.center).textSelection(.enabled)
                }
            }
            .frame(maxWidth: .infinity)
        }
    }

    private var phones: some View {
        card {
            VStack(alignment: .leading, spacing: 10) {
                ForEach(model.server.store.phones) { phone in
                    HStack(spacing: 10) {
                        Image(systemName: "iphone.gen1").font(.system(size: 20)).accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(phone.name).font(.system(size: 14, weight: .semibold))
                            Text(phone.id == model.server.phone?.id ? "Moving this Mac’s pointer" : "Paired").font(.system(size: 12)).foregroundStyle(.secondary)
                        }
                        Spacer()
                        Button("Forget") { model.server.forget(phone.id) }.accessibilityLabel("Forget \(phone.name)")
                    }
                }
                Button(model.server.store.phones.isEmpty ? "Show a pairing code" : "Pair another phone") { model.pairAnother() }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private var permission: some View {
        card {
            VStack(alignment: .leading, spacing: 8) {
                Text("Let Phone Mouse move the pointer").font(.system(size: 14, weight: .semibold))
                Text("In Accessibility settings, turn on Phone Mouse. If it is already on, remove it with the − button and add it again: macOS asks anew after an update.")
                    .font(.system(size: 12)).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                Button("Open Accessibility settings") { model.askPermission() }.buttonStyle(.borderedProminent).controlSize(.large)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private var pointerSettings: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Pointer speed")
                Spacer()
                Text("\(model.settings.speed)").foregroundStyle(.secondary)
            }
            Slider(value: Binding(get: { Double(model.settings.speed) }, set: { value in
                let speed = Int(value.rounded())
                if speed != model.settings.speed { var new = model.settings; new.speed = speed; model.change(new) }
            }), in: 1...10).accessibilityLabel("Pointer speed")
            Toggle("Tap to click", isOn: Binding(get: { model.settings.tap }, set: { var new = model.settings; new.tap = $0; model.change(new) })).toggleStyle(WideSwitch())
            Toggle("Natural scrolling", isOn: Binding(get: { model.settings.natural }, set: { var new = model.settings; new.natural = $0; model.change(new) })).toggleStyle(WideSwitch())
        }
    }

    private func card<Content: View>(@ViewBuilder _ content: () -> Content) -> some View {
        content().padding(14).background(RoundedRectangle(cornerRadius: 14).fill(Color.primary.opacity(0.06)))
    }
}

/// A switch with its label at the other end of the row.
private struct WideSwitch: ToggleStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack {
            configuration.label
            Spacer()
            Toggle(isOn: configuration.$isOn) { configuration.label }.labelsHidden().toggleStyle(.switch)
        }
    }
}
