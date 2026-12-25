# FEAT-044 Automated Tests

| Test | Asserts |
| --- | --- |
| `SetupKeyTest` | a form sealed by the page's own script opens; another key, a changed form and nonsense do not; what counts as complete; a form never prints its values |
| `SetupServerTest` | over real sockets: the page, then the form, then nothing listening; a wrong key, half an account and an oversized body are refused and the server goes on; a silent connection delays nobody; leaving closes it |
| `HomeAddressTest` | a home address is found, a cable first; an address reachable from outside is never given |
| `TvPhoneSetupTest` | the code appears once a server is behind it; no network is said; the code reads back as its link; every word of the page is filled in, in both directions, and the page loads nothing |
| `TvConsentReachableTest` | the three ways on, and the way from the code to the form, with the remote alone |

## Run result

2026-12-24, Windows 11, JDK 21, SDK 37: **PASSED** — `:app-tv` and `:feature:sources` in full, detekt and lint. The
page's cipher was compared with OpenSSL's on 58 random messages.

On an Android TV 16 emulator, with the remote's keys: the code was read out of a screenshot, its page opened in
Chromium, an address saved, and the television loaded the twelve channels behind it. The server then refused
connections. The first run on the emulator crashed on a regular expression that the JDK accepts and Android does
not, which no test here could have shown.

**Not run:** a real television, a real phone's camera, and Android 17's permission.
