# FEAT-046 Implementation Plan

1. `:feature:remote`, which only `:app` depends on, since the permissions are the phone's alone.
   - `HidReports.kt`: what goes over the air, with no Android in it.
   - `BluetoothTelevisionLink.kt`: Android's side, behind the `TelevisionLink` interface.
   - `RemoteScreen.kt` and `RemotePad.kt`: the permission, the pairing, the keys.
2. A card in Settings, a route, the manifest, CI's list for the phone, AC-NFR-04.
3. The desktop's server and its page come with FEAT-047, and the screen with the code with FEAT-045.

Risks: some makers leave the keyboard profile out of their phones; the screen says so. Some televisions do not take
Back from a keyboard's media keys, so Esc is offered beside it.

Rollback: revert. Nothing is stored.
