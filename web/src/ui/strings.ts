/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { plurals, words } from './strings.android'

/** What this family of apps says that the television app has no words for. */
const own = {
  web_loading: 'Loading',
  web_track: 'Track',
  web_window_minimize: 'Minimise',
  web_window_maximize: 'Maximise',
  web_window_restore: 'Restore',
  web_window_close: 'Close',
  web_phone_remote: 'Use your phone as the remote',
  web_phone_remote_detail: 'Scan the code with your phone’s camera, on the same Wi-Fi. The page that opens has the arrows, OK, Back and a keyboard.',
  web_phone_remote_on: 'Your phone is the remote now. It stops when you leave this screen or close Quiblo.',
  web_phone_remote_keep: 'Keep it on and go back',
  web_phone_remote_stop: 'Stop using the phone',
  web_phone_remote_bluetooth: 'This television cannot answer a phone’s browser. The Quiblo app for Android phones can be its Bluetooth keyboard and remote: open Settings there, then Phone as a remote.',
  web_phone_remote_kept: 'Your phone is the remote. It stops when you close Quiblo.',
  web_remote_home_detail: 'An app for your Android phone, with the arrows and a keyboard in any language. It talks to Quiblo over your own Wi-Fi and never leaves it.',
  web_remote_home_find: '2. Open it on the same Wi-Fi as this television, and tap this Quiblo when it is found. A guest network keeps the two apart.',
  web_remote_home_starting: 'Getting ready…',
  web_remote_home_none: 'This television does not let Quiblo listen for a phone.',
  web_remote_app_off: 'Bluetooth is off on this computer. Turn it on in Windows, and this screen carries on by itself.',
  web_remote_app_none: 'This computer has no Bluetooth that a phone can find. Use your phone as the remote, in Settings, works over Wi-Fi instead.',
  web_phone_no_network: 'This computer is not on a home network your phone can reach. Connect it to your Wi-Fi or router, then try again.',
  web_phone_door: 'Windows keeps phones away from this computer until you say yes. Press Allow, and then Yes when Windows asks.',
  web_phone_door_detail: 'It is for Quiblo alone, and only for devices on your own network.',
  web_phone_door_allow: 'Allow',
  web_phone_door_asking: 'Windows is asking now. Press Yes there.',
  web_phone_door_refused: 'Windows did not allow it, so a phone cannot open the page. An administrator of this computer has to say yes.',
  web_setup_step_network: '1. Put your phone on the same Wi-Fi or home network as this computer.',
  web_setup_private: 'What you type goes straight from your phone to this computer and nowhere else. The code stops working as soon as you leave this screen.',
  web_setup_no_network: 'This computer is not on a home network your phone can reach. Connect it to your Wi-Fi or router, or type the details here.',
  // The Android terms, less the update check they name: a television takes its apps from the shop or from a cable.
  web_consent_terms_body_no_updates: 'You add your own sources, and you are responsible for them — including whether watching them is legal where you live.\n\nNothing you enter leaves this device except to the servers you name yourself. There is no account, no tracking, and no server of ours.\n\nQuiblo is free software under the GPLv3 and comes with no warranty of any kind.',
  web_profile_manage_hint: 'Hold OK on a profile to rename it, change its face or delete it.',
  web_profile_name_taken: 'Somebody here has that name already.',
  web_settings_tabs_detail: 'Which sections appear in the bar at the top. Yours alone — everyone else here keeps their own. At least one has to stay on.',
  web_settings_category_whose: 'Hiding, renaming and reordering are yours alone. Everyone else here keeps their own list.',
  web_settings_update_on_launch_detail: 'Nothing tells you when a newer Quiblo exists. On, the app asks its own releases page once each time it opens. Off makes no request at all.',
  web_tmdb_key_held: 'A key is saved.',
  web_gpl_text: 'The licence in full is the file LICENSE at github.com/quiblo-iptv/quiblo-app, and at www.gnu.org/licenses/gpl-3.0.',
} as const

const all = { ...words, ...own }

export type StringId = keyof typeof all
export type PluralId = keyof typeof plurals

/** The words for [id], with `%1$s` and `%1$d` filled in from [values]. */
export function t(id: StringId, ...values: readonly (string | number)[]): string {
  return fill(all[id], values)
}

export function plural(id: PluralId, count: number, ...values: readonly (string | number)[]): string {
  return fill(plurals[id][count === 1 ? 0 : 1], values.length ? values : [count])
}

function fill(text: string, values: readonly (string | number)[]): string {
  let next = 0
  return text.replace(/%(?:(\d+)\$)?(?:\.(\d))?([sdf%])/g, (_, position, digits, type) => {
    if (type === '%') return '%'
    const value = values[position ? Number(position) - 1 : next++] ?? ''
    return type === 'f' ? Number(value).toFixed(digits ? Number(digits) : 6) : String(value)
  })
}
