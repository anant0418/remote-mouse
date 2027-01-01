import XCTest
@testable import PhoneMouseCore

final class CoreTests: XCTestCase {
    func testCommands() {
        XCTAssertEqual(Command(Data([0x10, 0x3f, 0x80, 0, 0, 0xc0, 0, 0, 0])), .move(1, -2))
        XCTAssertEqual(Command(Data([0x11, 1, 1, 2])), .button(right: true, down: true, clicks: 2))
        XCTAssertEqual(Command(Data([0x13, 0, 2]) + Data("हाँ".utf8)), .type(deletes: 2, text: "हाँ"))
        XCTAssertEqual(Command(Data([0x16, 0xff])), .zoom(-1))
        XCTAssertEqual(Command(Data([0x20, 9, 2])), .settings(MouseSettings(speed: 9, tap: false, natural: true)))
    }

    func testRubbishIsIgnored() {
        for bytes in [[], [0x10], [0x10, 0x7f, 0xc0, 0, 0, 0, 0, 0, 0], [0x11, 1], [0x13, 0], [0x14], [0x15], [0x16], [0x20, 1], [0x99]] as [[UInt8]] {
            XCTAssertNil(Command(Data(bytes)), "\(bytes)")
        }
    }

    func testStoreKeepsPhonesAndIsPrivate() throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: folder) }
        let one = PhoneStore(folder: folder)
        one.add(Phone(id: "a", name: "Phone", key: Data(count: 32)))
        let two = PhoneStore(folder: folder)
        XCTAssertEqual(two.phones, one.phones)
        XCTAssertEqual(two.macID, one.macID)
        let mode = try FileManager.default.attributesOfItem(atPath: folder.appendingPathComponent("phones.json").path)[.posixPermissions] as? Int
        XCTAssertEqual(mode, 0o600)
        two.remove("a")
        XCTAssertTrue(PhoneStore(folder: folder).phones.isEmpty)
    }

    func testCodesHaveSixDigits() {
        for _ in 0..<200 { XCTAssertEqual(newCode().count, 6) }
    }
}
