# BUG-087 Manual Sweep

Needs a debug build on an emulator, and `adb`.

1. Add a source and a Movie Database key. Close the app.
2. Damage the stored keys:
   `adb shell run-as <the app's id> sh -c 'echo x > shared_prefs/quiblo_tmdb.xml'`.
3. Open the app. **Expect:** it opens, with its channels, and Settings shows no Movie Database key.
4. Enter the key again. **Expect:** posters.
5. Do the same with `quiblo_credentials.xml`. **Expect:** the app opens and asks for the password.
6. **Fail if** it closes at any step.
