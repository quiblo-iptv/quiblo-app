# FEAT-050: let the phone in from inside the program

Asked for by the owner on 2026-12-25, after a phone did not open the QR code's page: one *Allow* inside the program.
Nobody is to be told to open the firewall.

## Problem & Motivation

Windows keeps every connection from outside away from a program until a rule lets it in. It has a question of its own
for that, and three things are wrong with it:

- It comes while the code is already on the screen, often behind the window, and says nothing about a phone.
- It asks once. Whoever closes it has said no for good: Windows then writes a rule that blocks, and never asks again.
- A yes is for the kind of network the computer is on at that moment. On the other kind the phone is kept out again,
  and again without a word.

In all three the phone says that the page cannot be reached, and nothing on the computer says why.

## Scope

- Before the desktop program shows a code it looks whether Windows would let a phone in. When it would not, the screen
  has **Allow** in place of the code, for setting up and for the remote.
- *Allow* has Windows ask for an administrator's yes, by Quiblo's own name. Then there is one rule: for this program,
  for TCP, from devices on the same network, on every kind of network. Rules that kept this program shut are removed.
- After a no the screen says so, and *Allow* is still there. So is typing the playlist on the computer.

## Explicit Non-Scope

- Doing it without Windows' question. Windows gives no program that right, and none should have it.
- Doing it in the installer. It installs for one person and asks for no administrator.
- macOS and Linux. macOS has a question that can be answered later. Most Linux desktops have no firewall on, and the
  others have one each.
- A firewall that is not Windows' own.

## Acceptance Criteria

- AC-REMOTE-07.
