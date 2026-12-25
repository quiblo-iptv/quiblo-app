# FEAT-046 Manual Sweep

A phone, and one each of an LG, a Samsung and an Android TV if there is one.

1. Settings, *Phone as a remote*, *Open the remote*. **Expect:** what it is for, and nothing asked yet.
2. *Allow Bluetooth*, then *Let it be found*. On the television look for a new Bluetooth device and choose the
   phone. **Expect:** the same number on both, then the keys on the phone.
3. Every key once, and an arrow held. **Expect:** the television follows. Note whether Back works, or only Esc.
4. Select a text field on the television and send `http://example.invalid:8080`. **Expect:** exactly that.
5. Send a word in Arabic. **Expect:** nothing is sent and the field says why.
6. Leave with Back. **Expect:** the television says the keyboard has gone. **Fail if** it stays.
7. Open the remote again. **Expect:** the television under *Connect to*, and one press connects.
8. Refuse the permission twice, then *Open settings*. **Expect:** allowing it there is enough.
9. Switch Bluetooth off while connected. **Expect:** *Turn on Bluetooth*.
10. The desktop app's code, with an iPhone and with an Android phone. **Expect:** the remote in the browser.
