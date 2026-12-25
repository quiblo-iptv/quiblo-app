<!--
  Quiblo — a free, open source IPTV player.
  Copyright (C) 2026 The Quiblo Authors
  Licensed under the GNU General Public License v3.0 or later. See LICENSE.
-->
# Quiblo's web app

The television app again, for everything that is not Android: arrows, OK and Back, and nothing else needed. It is not
a website and nobody has to host it. It is packaged three times.

| For | Folder | What comes out |
|---|---|---|
| Windows, macOS and Linux | [`desktop`](desktop/README.md) | an installer |
| LG televisions | [`webos`](webos/README.md) | an `.ipk` |
| Samsung televisions | [`tizen`](tizen/README.md) | a `.wgt`, unsigned |

Why it is a second codebase, and what each of the three can and cannot do, is in
[`docs/PLAN-WEB.md`](../docs/PLAN-WEB.md). Read [`CONVENTIONS.md`](CONVENTIONS.md) before changing anything.

## Try it in a browser

Node 22 or later.

```
npm ci
npm run dev      # the app
npm run mock     # a made-up provider to use it with: http://127.0.0.1:18100, user demo, password demo
```

Arrows move, Enter is OK, Escape is Back, and holding Enter is a long press. A real provider hardly ever lets a page
in a browser read its answers. That is why the desktop program exists and why this is for development only.

The made-up provider draws its films with ffmpeg, if there is one on the path. Without it everything works but playing.

`npm run check` is what CI runs: the types, the tests and the build. `npm run strings` copies the words of the Android
app, and a test fails when somebody has forgotten to.
