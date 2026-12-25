# FEAT-052 Manual Sweep

Two emulators with emulated Bluetooth on 2026-12-25: Quiblo on Android TV, and Quiblo Remote on a stand-in phone.

1. Open Settings, App, Quiblo Remote on the television, with the permission not given yet.
   **Expect:** *Allow*, then Android's question, then the steps. **PASSED**
2. Open Quiblo Remote on the phone.
   **Expect:** the television is in the list. **PASSED**
3. Tap it.
   **Expect:** the same number on both. After yes on the phone it waits for the television. **PASSED**, with Arabic names
   on both sides too.
4. Arrows, held arrows, Back, volume, typing and erasing.
   **Expect:** each does in Quiblo what it says. **PASSED**. Arabic letters and digits went into the
   television's search as they were written.
5. Put the phone away and back; close Quiblo and open it; switch Bluetooth off and on at each side.
   **Expect:** it connects again by itself. **PASSED**, within a second or two of the other side being there.
6. Forget it on the phone and tap the television again, with the page there closed.
   **Expect:** the phone says that the television does not know it, and what to do. **PASSED**
   Forget it on the television while it is the remote.
   **Expect:** the phone loses it at once and does not come back by itself. **PASSED**
7. The same with the release builds, shrunk by R8: pairing, Back, Down, typing, and connecting again.
   **PASSED**, held wide.
8. The same with a real phone and a real Android TV.
   **NOT RUN.**
9. The same with a real phone and the desktop program on Windows.
   **PASSED** by the owner on 2026-12-25, with a phone on Android 17 and a debug build of both.
