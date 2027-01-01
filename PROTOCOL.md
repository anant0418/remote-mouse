# How the phone and the Mac talk

TCP, port 47813 (Bonjour `_phonemouse._tcp`). Every frame is a 2-byte big-endian length, then that many bytes.

## Before encryption

| First byte | From | Rest |
|---|---|---|
| 9 probe | phone | nothing. The Mac answers `9, macId(16), name` and closes |
| 8 knock | phone | nothing. Asks the Mac to show its pairing panel; it closes |
| 1 hello | phone | `mode(1 pair, 2 resume), publicKey(65), nonce(16), phoneId(16)` |
| 1 hello | Mac | `status(0 ok, 1 unknown phone, 2 not pairing now), publicKey(65), nonce(16), macId(16)` |

Keys are fresh P-256 ECDH keys on every connection. `T = SHA256(phone hello + Mac hello)`.

## Pairing with the 6-digit code

1. Phone: `2, HMAC(n1, "P" + T + code)` with a random 32-byte `n1`. This is a commitment.
2. Mac: `3, n2, HMAC(n2, "M" + T + code)`. From here on the code is used up.
3. The phone checks that, then sends `4, n1`. The Mac checks the commitment.

Each connection gets one guess at the code, and neither side can learn it in time to use it. The Mac makes a new code after
every failed try, waits two seconds between tries, and stops after five until the panel is opened again.

Pairing key: `HKDF(shared, salt T, "phone-mouse v1 pair", 32)`. Both sides keep it.

## Session

`HKDF(shared + pairing key, salt T, "phone-mouse v1 session", 64)`: first half phone to Mac, second half Mac to phone.
Frames are AES-256-GCM with a nonce of four zero bytes and an 8-byte counter. The first frames are `phone: 2, name` and
`Mac: 3, allowed(0/1), name`.

| Byte | From | Meaning |
|---|---|---|
| 1 | both | ping, pong |
| 0x10 | phone | move: float dx, dy in points |
| 0x11 | phone | button: 0 left / 1 right, down, click count |
| 0x12 | phone | scroll: float dx, dy in points; positive goes down the page |
| 0x13 | phone | typing: deletes (2 bytes), then text |
| 0x14 | phone | key, modifiers (1 ⌘, 2 ⇧, 4 ⌥, 8 ⌃) |
| 0x15 | phone | 1 Mission Control, 2 desktop, 3 Spotlight, 4 next space, 5 previous space |
| 0x16 | phone | zoom, signed steps |
| 0x17 | both | clipboard text |
| 0x18 | phone | asks for the Mac's clipboard |
| 0x20 | both | settings: pointer speed 1–10, flags (1 tap to click, 2 natural scrolling) |
