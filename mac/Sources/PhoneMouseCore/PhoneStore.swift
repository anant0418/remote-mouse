import Foundation

public struct Phone: Codable, Identifiable, Equatable {
    public var id: String
    public var name: String
    var key: Data
}

/// The phones that may connect. Only this user can read the file.
/// It is a file and not the keychain because this app is rebuilt often, and each new build would bring a keychain prompt.
public final class PhoneStore {
    private struct Saved: Codable {
        var macID: Data
        var phones: [Phone]
    }

    private let file: URL
    private var saved: Saved
    public var phones: [Phone] { saved.phones }
    var macID: Data { saved.macID }

    public init(folder: URL) {
        file = folder.appendingPathComponent("phones.json")
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true, attributes: [.posixPermissions: 0o700])
        if let data = try? Data(contentsOf: file), let old = try? JSONDecoder().decode(Saved.self, from: data), old.macID.count == 16 {
            saved = old
        } else {
            saved = Saved(macID: Secrets.random(16), phones: [])
            write()
        }
    }

    func add(_ phone: Phone) {
        saved.phones.removeAll { $0.id == phone.id }
        saved.phones.append(phone)
        write()
    }

    func rename(_ id: String, _ name: String) {
        guard let i = saved.phones.firstIndex(where: { $0.id == id }), saved.phones[i].name != name else { return }
        saved.phones[i].name = name
        write()
    }

    func remove(_ id: String) {
        saved.phones.removeAll { $0.id == id }
        write()
    }

    private func write() {
        guard let data = try? JSONEncoder().encode(saved) else { return }
        try? data.write(to: file, options: .atomic)
        try? FileManager.default.setAttributes([.posixPermissions: 0o600], ofItemAtPath: file.path)
    }
}
