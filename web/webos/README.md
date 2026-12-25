<!--
  Quiblo — a free, open source IPTV player.
  Copyright (C) 2026 The Quiblo Authors
  Licensed under the GNU General Public License v3.0 or later. See LICENSE.
-->
# Quiblo for LG televisions (webOS)

**It has not run on a real television yet.** The package is made and its contents are checked, and that is all.

## Build it

```
cd web && npm ci && npm run build
cd webos && npm ci --ignore-scripts
cd .. && node scripts/package-webos.mjs
```

That gives `web/out/quiblo-webos-<version>.ipk`. `npm ci` here fetches LG's command line tools.

## Install it on your own set

LG lets a set take an app from outside its store in developer mode, which needs a free LG developer account of your own.
None is in this repository, and none is needed to build.

1. On the set, install **Developer Mode** from LG's store, sign in, and turn **Dev Mode Status** on. The set restarts.
2. In `web/webos`, run `npx ares-setup-device` and add the set: its address, port `9922`, user `prisoner`, no password.
3. In the app on the set, turn **Key Server** on. Then `npx ares-novacom --device <name> --getkey`, and type the
   passphrase the set shows.
4. `npx ares-install --device <name> ../out/quiblo-webos-<version>.ipk`
5. `npx ares-launch --device <name> dev.quiblo.webos`

Developer mode runs out. The set then removes every app that was installed with it, unless you press **EXTEND** in time.

These steps are [LG's](https://webostv.developer.lge.com/develop/getting-started/developer-mode-app).
