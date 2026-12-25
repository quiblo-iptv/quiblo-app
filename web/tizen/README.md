<!--
  Quiblo — a free, open source IPTV player.
  Copyright (C) 2026 The Quiblo Authors
  Licensed under the GNU General Public License v3.0 or later. See LICENSE.
-->
# Quiblo for Samsung televisions (Tizen)

**It has not run on a real television yet.** The package is made and its contents are checked, and that is all.

## Build it

```
cd web && npm ci && npm run build
node scripts/package-tizen.mjs
```

That gives `web/out/quiblo-tizen-<version>.wgt`, **unsigned**. It needs nothing of Samsung's, and no set takes it as it is.

## Install it on your own set

A set takes only what was signed for that very set, with a certificate you make with a Samsung account of your own.
No account or certificate is in this repository.

1. Install Tizen Studio with the TV extension and the Samsung Certificate Extension.
2. On the set, open **Apps**, type `12345`, turn developer mode on, give it your computer's address, and restart the set.
3. `sdb connect <address of the set>`
4. In Tizen Studio's **Certificate Manager**, make a profile for **Samsung** and **TV**, with the set's DUID in it.
   Keep the author certificate: an update has to be signed with the same one.
5. Unpack the `.wgt`, which is a zip, into an empty folder, and have Tizen Studio sign and pack it:
   `tizen package -t wgt -s <profile> -- <folder>`
6. `tizen install -n <the new .wgt> -- <folder>`

The steps are Samsung's, for [the certificate](https://developer.samsung.com/smarttv/develop/getting-started/setting-up-sdk/creating-certificates.html),
[the set](https://developer.samsung.com/smarttv/develop/getting-started/using-sdk/tv-device.html) and
[the commands](https://developer.samsung.com/smarttv/develop/getting-started/using-sdk/command-line-interface.html).
