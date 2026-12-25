# FEAT-050 Manual Sweep

On Windows 11 with its firewall on.

1. Remove the rules: `netsh advfirewall firewall delete rule name=Quiblo` as an administrator. Open the QR code.
   **Expect:** no code but *Allow*, which has the focus.
2. Press *Allow* and answer No.
   **Expect:** the screen says that Windows did not allow it. *Allow* is still there, and so is typing.
3. Press *Allow* and answer Yes.
   **Expect:** no other window at any time, the code at once, and its page on a phone.
4. Close Quiblo and open the code again.
   **Expect:** the code, and no question.
5. In Windows' settings change the network from public to private.
   **Expect:** the phone still gets in.

The rules of a real Windows 11 were read on 2026-12-25: a program with a rule is let in, one without is not. Steps 1 to 5
are **NOT RUN**: they need a firewall that is on and an administrator's yes.
