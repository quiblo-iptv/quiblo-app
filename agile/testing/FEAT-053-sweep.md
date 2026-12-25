# FEAT-053 Manual Sweep

A real LG from 2021, with webOS TV 6, on 2026-12-25. The phone is a stand-in on an emulator. An emulator's broadcasts do
not leave the computer, so a few lines on the computer passed them on.

1. Open Settings, App on the television.
   **Expect:** one row for Quiblo Remote, which says Wi-Fi. **PASSED**
2. Open Quiblo Remote on the phone.
   **Expect:** the television is in the list by its model. **PASSED**
3. Tap it with its page closed there.
   **Expect:** the phone says that the television does not know it, and what to do. **PASSED**
4. Tap it with the page open.
   **Expect:** the same number on both, and the remote after two yeses. **PASSED**
5. Arrows, a held arrow, OK and Back.
   **Expect:** each does in Quiblo what it says. **PASSED**
6. Type Arabic into the search, and erase a letter.
   **Expect:** the letters as they were written, and the television's own keyboard stays away. **PASSED**, with this
   computer in the place of the phone.
7. Switch Bluetooth off on the phone; put the phone away and back; cut the line between them and mend it.
   **Expect:** the first changes nothing, and after the others it connects by itself. **PASSED**
8. Put another app in front on the television, and Quiblo again.
   **Expect:** the phone loses it, nothing answers meanwhile, and it connects again after. **PASSED**, as in 6.
9. Forget the phones on the television.
   **Expect:** they are not let in again. **PASSED**
10. Pairing and an arrow with the release build of the phone app, shrunk by R8.
    **PASSED**
11. The same with a real phone, on the Wi-Fi itself.
    **NOT RUN.**
