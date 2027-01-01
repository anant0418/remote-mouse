// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "PhoneMouse",
    platforms: [.macOS(.v13)],
    targets: [
        .target(name: "PhoneMouseCore"),
        .executableTarget(name: "PhoneMouse", dependencies: ["PhoneMouseCore"]),
        // A Mac without a pointer, so the Android code can be tested against the real server.
        .executableTarget(name: "PhoneMouseProbe", dependencies: ["PhoneMouseCore"]),
        .testTarget(name: "PhoneMouseCoreTests", dependencies: ["PhoneMouseCore"])
    ]
)
