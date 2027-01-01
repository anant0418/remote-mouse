import CryptoKit
import Foundation

public let mousePort: UInt16 = 47813

/// What the phone asks for. Byte layouts are in PROTOCOL.md.
public enum Command: Equatable {
    case ping
    case name(String)
    case move(Float, Float)
    case button(right: Bool, down: Bool, clicks: Int)
    case scroll(Float, Float)
    case type(deletes: Int, text: String)
    case press(key: Int, mods: Int)
    case action(Int)
    case zoom(Int)
    case clip(String)
    case getClip
    case settings(MouseSettings)

    public init?(_ data: Data) {
        let b = [UInt8](data)
        guard let type = b.first else { return nil }
        func float(_ at: Int) -> Float { Float(bitPattern: b[at..<at + 4].reduce(0) { $0 << 8 | UInt32($1) }) }
        func text(_ from: Int) -> String { String(decoding: b[from...], as: UTF8.self) }
        switch type {
        case 1: self = .ping
        case 2: self = .name(text(1))
        case 0x10, 0x12:
            guard b.count == 9, float(1).isFinite, float(5).isFinite else { return nil }
            self = type == 0x10 ? .move(float(1), float(5)) : .scroll(float(1), float(5))
        case 0x11:
            guard b.count == 4 else { return nil }
            self = .button(right: b[1] == 1, down: b[2] == 1, clicks: max(1, min(3, Int(b[3]))))
        case 0x13:
            guard b.count >= 3 else { return nil }
            self = .type(deletes: Int(b[1]) << 8 | Int(b[2]), text: text(3))
        case 0x14:
            guard b.count == 3 else { return nil }
            self = .press(key: Int(b[1]), mods: Int(b[2]))
        case 0x15:
            guard b.count == 2 else { return nil }
            self = .action(Int(b[1]))
        case 0x16:
            guard b.count == 2 else { return nil }
            self = .zoom(Int(Int8(bitPattern: b[1])))
        case 0x17: self = .clip(text(1))
        case 0x18: self = .getClip
        case 0x20:
            guard b.count == 3 else { return nil }
            self = .settings(MouseSettings(speed: max(1, min(10, Int(b[1]))), tap: b[2] & 1 != 0, natural: b[2] & 2 != 0))
        default: return nil
        }
    }
}

public struct MouseSettings: Equatable {
    public var speed: Int
    public var tap: Bool
    public var natural: Bool
    public init(speed: Int = 6, tap: Bool = true, natural: Bool = true) {
        self.speed = speed
        self.tap = tap
        self.natural = natural
    }
}

public enum Reply {
    case pong
    case status(allowed: Bool, name: String)
    case clip(String)
    case settings(MouseSettings)

    var data: Data {
        switch self {
        case .pong: return Data([1])
        case .status(let allowed, let name): return Data([3, allowed ? 1 : 0]) + Data(name.utf8)
        case .clip(let text): return Data([0x17]) + Data(text.utf8)
        case .settings(let s): return Data([0x20, UInt8(s.speed), (s.tap ? 1 : 0) | (s.natural ? 2 : 0)])
        }
    }
}

enum Secrets {
    static func random(_ n: Int) -> Data {
        var generator = SystemRandomNumberGenerator()
        return Data((0..<n).map { _ in UInt8.random(in: .min ... .max, using: &generator) })
    }

    static func proof(_ nonce: Data, _ who: String, _ t: Data, _ code: String) -> Data {
        Data(HMAC<SHA256>.authenticationCode(for: Data(who.utf8) + t + Data(code.utf8), using: SymmetricKey(data: nonce)))
    }

    static func isProof(_ mac: Data, _ nonce: Data, _ who: String, _ t: Data, _ code: String) -> Bool {
        HMAC<SHA256>.isValidAuthenticationCode(mac, authenticating: Data(who.utf8) + t + Data(code.utf8), using: SymmetricKey(data: nonce))
    }

    static func derive(_ secret: Data, _ t: Data, _ info: String, _ size: Int) -> Data {
        HKDF<SHA256>.deriveKey(inputKeyMaterial: SymmetricKey(data: secret), salt: t, info: Data(info.utf8), outputByteCount: size)
            .withUnsafeBytes { Data($0) }
    }

    static func nonce(_ counter: UInt64) throws -> AES.GCM.Nonce {
        try AES.GCM.Nonce(data: Data(count: 4) + withUnsafeBytes(of: counter.bigEndian) { Data($0) })
    }
}

/// Six digits, every one of the million equally likely.
public func newCode() -> String { String(format: "%06d", Int.random(in: 0..<1_000_000)) }
