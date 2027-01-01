import CryptoKit
import Foundation
import Network

/// Waits for the phone. Everything runs on the main queue.
public final class MouseServer {
    public let store: PhoneStore
    public let macName: String
    /// Set while the pairing panel is showing its code.
    public private(set) var code: String?
    public private(set) var phone: Phone?
    public private(set) var problem: String?

    public var onCommand: (Command) -> Void = { _ in }
    public var onConnect: () -> Void = {}
    public var onDisconnect: () -> Void = {}
    public var onKnock: () -> Void = {}
    /// Something the panel shows has changed.
    public var onChange: () -> Void = {}

    private let makeCode: () -> String
    private var listener: NWListener?
    private var guests: [ObjectIdentifier: Guest] = [:]
    private var active: Guest?
    private var pairingGuest: ObjectIdentifier?
    private var failures = 0
    private var nextTry = Date.distantPast
    private var lastKnock = Date.distantPast

    public init(store: PhoneStore, macName: String, makeCode: @escaping () -> String = newCode) {
        self.store = store
        self.macName = macName
        self.makeCode = makeCode
    }

    public func start(port: UInt16 = mousePort) {
        let tcp = NWProtocolTCP.Options()
        tcp.noDelay = true
        let parameters = NWParameters(tls: nil, tcp: tcp)
        parameters.allowLocalEndpointReuse = true
        guard let listener = try? NWListener(using: parameters, on: NWEndpoint.Port(rawValue: port)!) else {
            problem = "Couldn’t start listening on port \(port)."
            onChange()
            return
        }
        listener.service = NWListener.Service(name: macName, type: "_phonemouse._tcp")
        listener.newConnectionHandler = { [weak self] in self?.welcome($0) }
        listener.stateUpdateHandler = { [weak self] state in
            guard let self else { return }
            switch state {
            case .ready:
                self.problem = nil
                self.onChange()
            case .failed(let error):
                self.problem = "Phones can’t connect right now: \(error.localizedDescription)"
                self.onChange()
                self.listener?.cancel()
                DispatchQueue.main.asyncAfter(deadline: .now() + 3) { self.start(port: port) }
            default: break
            }
        }
        listener.start(queue: .main)
        self.listener = listener
    }

    // MARK: pairing

    /// A knock from the network may open the panel, but only the person at the Mac can allow five more guesses.
    public func startPairing(byUser: Bool = true) {
        if byUser { failures = 0 }
        guard failures < 5 else { return }
        nextTry = .distantPast
        code = makeCode()
        onChange()
    }

    public func stopPairing() {
        guard code != nil else { return }
        code = nil
        onChange()
    }

    fileprivate func codeForTry(_ guest: Guest) -> String? {
        guard let code, pairingGuest == nil, Date() >= nextTry else { return nil }
        pairingGuest = ObjectIdentifier(guest)
        return code
    }

    fileprivate var canPair: Bool { code != nil && pairingGuest == nil && Date() >= nextTry }

    fileprivate func paired(_ guest: Guest, _ phone: Phone) {
        pairingGuest = nil
        code = nil
        store.add(phone)
        onChange()
    }

    private func tryFailed() {
        pairingGuest = nil
        failures += 1
        nextTry = Date().addingTimeInterval(2)
        // Five wrong codes end pairing until the panel is opened again, so nobody can keep guessing.
        if code != nil { code = failures >= 5 ? nil : makeCode() }
        onChange()
    }

    // MARK: phones

    public func send(_ reply: Reply) { active?.send(reply) }
    public func disconnect() { active?.close() }

    public func forget(_ id: String) {
        store.remove(id)
        if phone?.id == id { active?.close() }
        onChange()
    }

    private func welcome(_ connection: NWConnection) {
        guard guests.count < 12 else { connection.cancel(); return }
        let guest = Guest(connection, self)
        guests[ObjectIdentifier(guest)] = guest
        guest.start()
    }

    fileprivate func knocked() {
        guard Date().timeIntervalSince(lastKnock) > 5 else { return }
        lastKnock = Date()
        onKnock()
    }

    fileprivate func opened(_ guest: Guest, _ phone: Phone) {
        let old = active
        active = guest
        self.phone = phone
        if let old, old !== guest {
            old.close()
            onDisconnect()
        }
        onConnect()
        onChange()
    }

    fileprivate func renamed(_ guest: Guest, _ name: String) {
        guard guest === active, let id = phone?.id, !name.isEmpty else { return }
        let short = String(name.prefix(40))
        store.rename(id, short)
        phone?.name = short
        onChange()
    }

    fileprivate func closed(_ guest: Guest) {
        guests[ObjectIdentifier(guest)] = nil
        if pairingGuest == ObjectIdentifier(guest) { tryFailed() }
        if guest === active {
            active = nil
            phone = nil
            onDisconnect()
            onChange()
        }
    }
}

/// One connection, from its first byte.
private final class Guest {
    private enum Stage {
        case hello
        case commitment(t: Data, shared: Data, phoneID: String)
        case reveal(t: Data, shared: Data, phoneID: String, commitment: Data, code: String)
        case session(read: SymmetricKey, write: SymmetricKey)
    }

    private let connection: NWConnection
    private weak var server: MouseServer?
    private var stage = Stage.hello
    private var reads: UInt64 = 0
    private var writes: UInt64 = 0
    private var deadline = Date().addingTimeInterval(10)
    private var timer: Timer?
    private var done = false
    private var phone: Phone?
    private var proven = false

    init(_ connection: NWConnection, _ server: MouseServer) {
        self.connection = connection
        self.server = server
    }

    func start() {
        connection.stateUpdateHandler = { [weak self] state in
            switch state {
            case .failed, .cancelled: self?.close()
            default: break
            }
        }
        connection.start(queue: .main)
        let timer = Timer(timeInterval: 1, repeats: true) { [weak self] _ in
            guard let self, Date() > self.deadline else { return }
            self.close()
        }
        RunLoop.main.add(timer, forMode: .common)
        self.timer = timer
        readNext()
    }

    func close() {
        guard !done else { return }
        done = true
        timer?.invalidate()
        connection.cancel()
        server?.closed(self)
    }

    private func readNext() {
        connection.receive(minimumIncompleteLength: 2, maximumLength: 2) { [weak self] head, _, _, _ in
            guard let self, !self.done else { return }
            guard let head, head.count == 2 else { self.close(); return }
            let size = Int(head[head.startIndex]) << 8 | Int(head[head.startIndex + 1])
            guard size > 0 else { self.close(); return }
            self.connection.receive(minimumIncompleteLength: size, maximumLength: size) { [weak self] body, _, _, _ in
                guard let self, !self.done else { return }
                guard let body, body.count == size, self.handle(Data(body)) else { self.close(); return }
                if !self.done { self.readNext() }
            }
        }
    }

    private func write(_ body: Data, thenClose: Bool = false) {
        guard body.count <= 65535 else { return }
        let frame = Data([UInt8(body.count >> 8), UInt8(body.count & 255)]) + body
        connection.send(content: frame, completion: .contentProcessed { [weak self] error in
            if error != nil || thenClose { self?.close() }
        })
    }

    func send(_ reply: Reply) {
        guard case .session(_, let key) = stage, !done, let nonce = try? Secrets.nonce(writes),
              let box = try? AES.GCM.seal(reply.data, using: key, nonce: nonce) else { return }
        writes += 1
        write(box.ciphertext + box.tag)
    }

    /// Returns false when the connection should end.
    private func handle(_ m: Data) -> Bool {
        guard let server else { return false }
        switch stage {
        case .hello:
            if m == Data([9]) { write(Data([9]) + server.store.macID + Data(server.macName.utf8), thenClose: true); return true }
            if m == Data([8]) { server.knocked(); return false }
            return hello(m, server)
        case .commitment(let t, let shared, let id):
            guard m.count == 33, m[0] == 2, let code = server.codeForTry(self) else { return false }
            let nonce = Secrets.random(32)
            write(Data([3]) + nonce + Secrets.proof(nonce, "M", t, code))
            stage = .reveal(t: t, shared: shared, phoneID: id, commitment: m.subdata(in: 1..<33), code: code)
            return true
        case .reveal(let t, let shared, let id, let commitment, let code):
            guard m.count == 33, m[0] == 4, Secrets.isProof(commitment, m.subdata(in: 1..<33), "P", t, code) else { return false }
            let new = Phone(id: id, name: "Android phone", key: Secrets.derive(shared, t, "phone-mouse v1 pair", 32))
            server.paired(self, new)
            begin(new, shared, t)
            return true
        case .session(let key, _):
            guard m.count > 16, let nonce = try? Secrets.nonce(reads),
                  let box = try? AES.GCM.SealedBox(nonce: nonce, ciphertext: m.prefix(m.count - 16), tag: m.suffix(16)),
                  let plain = try? AES.GCM.open(box, using: key) else { return false }
            reads += 1
            deadline = Date().addingTimeInterval(8)
            // Only now is it certain that this phone holds the key, so only now may it take over.
            if !proven, let phone { proven = true; server.opened(self, phone) }
            switch Command(plain) {
            case .ping?: send(.pong)
            case .name(let name)?: server.renamed(self, name)
            case let command?: server.onCommand(command)
            case nil: break
            }
            return true
        }
    }

    private func hello(_ m: Data, _ server: MouseServer) -> Bool {
        guard m.count == 99, m[0] == 1, m[1] == 1 || m[1] == 2,
              let theirs = try? P256.KeyAgreement.PublicKey(x963Representation: m.subdata(in: 2..<67)) else { return false }
        let pairing = m[1] == 1
        let id = m.subdata(in: 83..<99).map { String(format: "%02x", $0) }.joined()
        let known = server.store.phones.first { $0.id == id }
        let status: UInt8 = pairing ? (server.canPair ? 0 : 2) : (known == nil ? 1 : 0)
        let mine = P256.KeyAgreement.PrivateKey()
        let reply = Data([1, status]) + mine.publicKey.x963Representation + Secrets.random(16) + server.store.macID
        write(reply, thenClose: status != 0)
        guard status == 0 else { return true }
        guard let secret = try? mine.sharedSecretFromKeyAgreement(with: theirs) else { return false }
        let shared = secret.withUnsafeBytes { Data($0) }
        let t = Data(SHA256.hash(data: m + reply))
        if pairing { stage = .commitment(t: t, shared: shared, phoneID: id) } else if let known { begin(known, shared, t) }
        return true
    }

    private func begin(_ phone: Phone, _ shared: Data, _ t: Data) {
        let keys = Secrets.derive(shared + phone.key, t, "phone-mouse v1 session", 64)
        stage = .session(read: SymmetricKey(data: keys.prefix(32)), write: SymmetricKey(data: keys.suffix(32)))
        self.phone = phone
        deadline = Date().addingTimeInterval(8)
    }
}
