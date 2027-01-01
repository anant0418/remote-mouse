import Foundation
import PhoneMouseCore

// Usage: PhoneMouseProbe <port> <code> <folder>. Prints what arrives, and moves nothing.
setbuf(stdout, nil)
let args = CommandLine.arguments
let server = MouseServer(store: PhoneStore(folder: URL(fileURLWithPath: args[3])), macName: "Test Mac") { args[2] }
server.onConnect = { print("connected"); server.send(.status(allowed: true, name: server.macName)) }
server.onDisconnect = { print("disconnected") }
server.onKnock = { print("knock") }
server.onCommand = { command in
    print("got \(command)")
    if command == .getClip { server.send(.clip("नमस्ते")) }
}
server.start(port: UInt16(args[1])!)
server.startPairing()
// The panel would be opened again by hand; here pairing is simply always open.
let timer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { _ in if server.code == nil { server.startPairing() } }
RunLoop.main.run()
