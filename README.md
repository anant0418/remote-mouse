# Phone Mouse

Use an Android phone as the trackpad and keyboard of a Mac on the same Wi‑Fi.

## Install

**Mac** (macOS 13 or later): open Terminal and run

```bash
curl -fsSL https://raw.githubusercontent.com/anant0418/remote-mouse/main/install.sh | bash
```

**Phone** (Android 8 or later): download `PhoneMouse.apk` from the [latest release](https://github.com/anant0418/remote-mouse/releases/latest) and open it.

## First time

1. On the Mac, click the mouse icon in the menu bar. It shows a 6‑digit code.
2. On the phone, tap **Find my Mac**, choose the Mac and type the code.
3. On the Mac, press **Open Accessibility settings** and turn on Phone Mouse. macOS needs this before any app can move the pointer.

After that the phone connects by itself. After an update of the Mac app, macOS may ask for step 3 again: remove Phone Mouse from
the list with −, then add it again.

## If the phone can't find the Mac

- Both have to be on the same Wi‑Fi, and not on a guest network.
- If macOS asks whether Phone Mouse may accept incoming connections or find devices on the local network, allow it.
- The Mac's panel shows its address. Type it on the phone under **Not listed? Enter its IP address**.

## Build it yourself

`mac/build.sh` builds the Mac app, `android/build.sh` the phone app. `android/tests/run.sh` tests the connection and gestures.
[PROTOCOL.md](PROTOCOL.md) describes how the two talk. Everything after pairing is encrypted.

To release: raise the number in `VERSION` and push to `main`.

The Android signing key is in this repository so that every build installs over the last one. Only install APKs from this
repository's releases.
