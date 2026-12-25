/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */

/** One thing shipped that somebody else made: `ThirdPartyLicense.kt`. */
export interface Licence {
  readonly name: string
  readonly coordinates: string
  readonly licence: string
  readonly url: string
  readonly notes: string
}

const APACHE = 'Apache License 2.0'
const MIT = 'MIT License'
const EITHER = 'MIT License or Apache License 2.0'

/**
 * What the web app is built out of, and what that is built out of in turn (AC-LEGAL-03).
 *
 * The names of the things inside `hls.js` and `mpegts.js` come from the source maps they are published with.
 * `licences.test.ts` fails when `package.json` ships something that is not here.
 */
export const LICENCES: readonly Licence[] = [
  {
    name: 'Preact', coordinates: 'npm: preact', licence: MIT, url: 'https://preactjs.com',
    notes: 'Draws every screen.',
  },
  {
    name: 'hls.js', coordinates: 'npm: hls.js', licence: APACHE, url: 'https://github.com/video-dev/hls.js',
    notes: 'Plays HLS where the machine has no player of its own for it. Parts of it come from the HLS library for video.js, '
      + 'copyright Brightcove, under the same licence.',
  },
  {
    name: 'url-toolkit', coordinates: 'npm: url-toolkit, inside hls.js', licence: APACHE,
    url: 'https://github.com/tjenkinson/url-toolkit', notes: 'Works out the addresses in a playlist.',
  },
  {
    name: 'Common Media Library', coordinates: 'npm: @svta/cml-*, inside hls.js', licence: APACHE,
    url: 'https://github.com/streaming-video-technology-alliance/common-media-library',
    notes: 'Reads the notes a stream carries about itself.',
  },
  {
    name: 'EventEmitter3', coordinates: 'npm: eventemitter3, inside hls.js', licence: MIT,
    url: 'https://github.com/primus/eventemitter3', notes: 'Tells the parts of hls.js about each other.',
  },
  {
    name: 'mpegts.js', coordinates: 'npm: mpegts.js', licence: APACHE, url: 'https://github.com/xqq/mpegts.js',
    notes: 'Plays raw MPEG-TS, which no browser does by itself.',
  },
  {
    name: 'es6-promise', coordinates: 'npm: es6-promise, inside mpegts.js', licence: MIT,
    url: 'https://github.com/stefanpenner/es6-promise', notes: 'Promises, for engines older than any this runs on.',
  },
  {
    name: 'events', coordinates: 'npm: events, inside mpegts.js', licence: MIT, url: 'https://github.com/Gozala/events',
    notes: 'Tells the parts of mpegts.js about each other.',
  },
  {
    name: 'webworkify-webpack', coordinates: 'inside mpegts.js', licence: MIT,
    url: 'https://github.com/borisirota/webworkify-webpack', notes: 'Lets mpegts.js work beside the screen and not in its way.',
  },
  {
    name: 'noble ciphers', coordinates: 'npm: @noble/ciphers', licence: MIT, url: 'https://github.com/paulmillr/noble-ciphers',
    notes: 'Seals what Quiblo Remote presses and types on its way to an LG.',
  },
  {
    name: 'QR Code Generator', coordinates: 'npm: qrcode-generator', licence: MIT,
    url: 'https://github.com/kazuhikoarase/qrcode-generator',
    notes: 'Draws the code a phone scans. QR Code is a registered trademark of DENSO WAVE INCORPORATED.',
  },
  {
    name: 'Material Icons', coordinates: '(drawings, no package)', licence: APACHE,
    url: 'https://github.com/google/material-design-icons', notes: 'The pictures on the buttons.',
  },
  {
    name: 'Outfit typeface', coordinates: '(bundled font, no package)', licence: 'SIL Open Font License 1.1',
    url: 'https://github.com/Outfitio/Outfit-Fonts',
    notes: 'The wordmark and the titles. The OFL allows a font to be bundled with any software, GPLv3 included, as long '
      + 'as the font itself is not sold on its own.',
  },
  {
    name: 'Roboto typeface', coordinates: '(bundled font, no package)', licence: 'SIL Open Font License 1.1',
    url: 'https://github.com/googlefonts/roboto-classic',
    notes: 'Everything else that is written here, so that it reads the same on every television and computer.',
  },
  {
    name: 'boring-avatars', coordinates: '(ported source, no package)', licence: MIT,
    url: 'https://github.com/boringdesigners/boring-avatars',
    notes: 'The generated profile pictures. No code of theirs ships, but the arithmetic that makes each face is theirs.',
  },
]

const crate = (name: string, coordinates: string, licence: string, url: string, notes: string): Licence =>
  ({ name, coordinates: `crate: ${coordinates}`, licence, url, notes })

/**
 * What the desktop program adds. The crates these are made of in turn are in `docs/LICENSES-DESKTOP.md`, which
 * `npm run crates` writes.
 */
export const DESKTOP_LICENCES: readonly Licence[] = [
  crate('Tauri', 'tauri', EITHER, 'https://tauri.app', 'The window around this app.'),
  crate('open', 'open', MIT, 'https://github.com/Byron/open-rs', 'Opens a page in your own browser.'),
  crate('reqwest', 'reqwest', EITHER, 'https://github.com/seanmonstar/reqwest', 'Talks to your provider.'),
  crate(
    'hyper', 'hyper, hyper-util, http-body-util', MIT, 'https://hyper.rs',
    'Serves the page a phone opens, and hands a stream to the window.',
  ),
  crate('Tokio', 'tokio', MIT, 'https://tokio.rs', 'Lets one thing wait without the rest waiting too.'),
  crate(
    'rustls', 'rustls', 'Apache License 2.0, ISC License or MIT License', 'https://github.com/rustls/rustls',
    'Secures a connection.',
  ),
  crate('ring', 'ring', 'Apache License 2.0 and ISC License', 'https://github.com/briansmith/ring', 'The arithmetic under it.'),
  crate(
    'webpki-roots', 'webpki-roots', 'CDLA Permissive 2.0', 'https://github.com/rustls/webpki-roots',
    'The authorities whose certificates are believed, from Mozilla.',
  ),
  crate(
    'ChaCha20Poly1305', 'chacha20poly1305', EITHER, 'https://github.com/RustCrypto/AEADs',
    'Seals what a phone sends.',
  ),
  crate('getrandom', 'getrandom', EITHER, 'https://github.com/rust-random/getrandom', 'Makes the key for that.'),
  crate('base64', 'base64', EITHER, 'https://github.com/marshallpierce/rust-base64', 'Writes the key into the code.'),
  crate(
    'encoding_rs', 'encoding_rs', 'MIT License or Apache License 2.0, and BSD 3-Clause License',
    'https://github.com/hsivonen/encoding_rs', 'Reads a playlist that is not in UTF-8.',
  ),
  crate('netdev', 'netdev', MIT, 'https://github.com/shellrow/netdev', 'Finds this computer on the home network.'),
  crate('Serde', 'serde, serde_json', EITHER, 'https://serde.rs', 'Reads and writes JSON.'),
  crate(
    'runas', 'runas', 'Apache License 2.0', 'https://github.com/mitsuhiko/rust-runas',
    'Has Windows ask you before a phone is let in.',
  ),
  crate(
    'windows-registry', 'windows-registry', EITHER, 'https://github.com/microsoft/windows-rs',
    'Reads whether the firewall of Windows lets a phone in.',
  ),
  crate(
    'windows', 'windows', EITHER, 'https://github.com/microsoft/windows-rs',
    'Lets Quiblo Remote find this computer over Bluetooth.',
  ),
]
