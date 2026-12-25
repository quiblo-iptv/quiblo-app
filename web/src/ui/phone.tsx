/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren } from 'preact'
import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import qrcode from 'qrcode-generator'
import type { PhoneHandlers, PhoneLink, PhoneSetup as SetupForm } from '../platform/platform'
import { usePlatform } from './hooks'
import { useNavigation } from './navigation'
import { Page, useFocusOn } from './pages'
import { Chip } from './parts'
import { typeText } from './remote'
import { t } from './strings'

/** The phone, by way of a QR code: to fill a form in (`TvPhoneSetup.kt`), and as the remote (Amendment 16). */

interface Link {
  readonly purpose: 'setup' | 'remote'
  /** Null while the program finds out where it can be reached. */
  readonly url: string | null
  readonly hasFailed: boolean
  readonly isConnected: boolean
  /** The remote goes on after its screen is left. */
  readonly isKept: boolean
}

/**
 * The one link there can be. It is kept out of every screen because a phone that is the remote goes on being it
 * when the screen with the code is gone.
 */
let link: Link | null = null
/** Which start is the latest: an answer to an earlier one belongs to nobody. */
let turn = 0
const watchers = new Set<() => void>()

function change(next: Link | null) {
  link = next
  watchers.forEach((it) => it())
}

function start(phone: PhoneLink, purpose: Link['purpose'], handlers: PhoneHandlers) {
  const mine = ++turn
  // One link at a time: a phone that is the remote stops being it when another is asked for a form.
  if (link) phone.stop()
  change({ purpose, url: null, hasFailed: false, isConnected: false, isKept: false })
  const update = (part: Partial<Link>) => { if (mine === turn && link) change({ ...link, ...part }) }
  phone.start(purpose, {
    ...handlers,
    onConnected: () => update({ isConnected: true }),
    onSetup: (form) => {
      if (mine !== turn) return
      // The link ends by itself with the first form, and a second is nobody's.
      turn++
      change(null)
      handlers.onSetup?.(form)
    },
  }).then(
    (url) => {
      if (mine === turn) update({ url })
      // It was stopped before it had begun, so what has begun now is nobody's.
      else if (!link) phone.stop()
    },
    () => update({ hasFailed: true }),
  )
}

function stop(phone: PhoneLink) {
  turn++
  phone.stop()
  change(null)
}

type Door = 'unknown' | 'closed' | 'asking' | 'refused' | 'open'

/**
 * Whether a phone can come in. Asked before anything listens: Windows has a question of its own for a program that
 * listens, it asks only once, and whoever closes it has said no for good.
 */
function useDoor(phone: PhoneLink | undefined): readonly [Door, () => void] {
  const door = phone?.door
  // A phone that is the remote has come in.
  const [state, setState] = useState<Door>(door && !link?.isConnected ? 'unknown' : 'open')
  const isShown = useRef(true)
  useEffect(() => () => { isShown.current = false }, [])
  const become = (next: Door) => { if (isShown.current) setState(next) }
  useEffect(() => {
    if (door && state === 'unknown') door.isOpen().then((isOpen) => become(isOpen ? 'open' : 'closed'), () => become('open'))
  }, [door])
  const allow = () => {
    if (!door || state === 'asking') return
    setState('asking')
    door.open().then((isOpen) => become(isOpen ? 'open' : 'refused'), () => become('refused'))
  }
  return [state, allow]
}

const isShut = (door: Door) => door === 'closed' || door === 'asking' || door === 'refused'

function DoorText({ door }: { door: Door }) {
  if (door === 'asking') return <p>{t('web_phone_door_asking')}</p>
  return (
    <>
      <p>{t(door === 'refused' ? 'web_phone_door_refused' : 'web_phone_door')}</p>
      <p class="quiet">{t('web_phone_door_detail')}</p>
    </>
  )
}

function useLink(): Link | null {
  const [, redraw] = useState(0)
  useEffect(() => {
    const watcher = () => redraw((it) => it + 1)
    watchers.add(watcher)
    return () => { watchers.delete(watcher) }
  }, [])
  return link
}

// --- Setting up ------------------------------------------------------------------------------------------------

/**
 * Fill the form in on a phone, by way of a QR code (`FREEZE.md` Amendment 14).
 *
 * The code works for exactly as long as this is on the screen: Back, the other button, or the form arriving ends it.
 */
export function PhoneSetup({ onForm, onTypeInstead }: { onForm: (form: SetupForm) => void; onTypeInstead: () => void }) {
  const { phone } = usePlatform()
  const deliver = useRef(onForm)
  deliver.current = onForm
  const [attempt, setAttempt] = useState(0)
  const shown = useLink()
  const [door, allow] = useDoor(phone)
  // Allow has the focus while it is there, and goes away under it.
  const chips = useRef<HTMLDivElement>(null)
  useFocusOn(chips, isShut(door))
  useEffect(() => {
    if (!phone || door !== 'open') return
    start(phone, 'setup', { onSetup: (form) => deliver.current(form) })
    return () => { if (link?.purpose === 'setup') stop(phone) }
  }, [phone, attempt, door])
  const own = shown?.purpose === 'setup' ? shown : null
  return (
    <Code url={own?.url ?? null}>
      {isShut(door) ? <DoorText door={door} /> : own?.hasFailed ? <p>{t('web_setup_no_network')}</p> : (
        <>
          <p>{t('web_setup_step_network')}</p>
          <p>{t('tv_setup_step_scan')}</p>
          <p>{t('tv_setup_step_save')}</p>
          <p class="quiet">{t('web_setup_private')}</p>
          <p class="quiet">{t('tv_setup_page_blocked')}</p>
        </>
      )}
      <div ref={chips} class="chips">
        {isShut(door) && <Chip label={t('web_phone_door_allow')} selected first onPress={allow} />}
        <Chip label={t('tv_setup_type_instead')} selected={!isShut(door)} first={!isShut(door)} onPress={onTypeInstead} />
        {own?.hasFailed && (
          <Chip label={t('tv_consent_playlist_retry')} selected={false} onPress={() => setAttempt((it) => it + 1)} />
        )}
      </div>
    </Code>
  )
}

export function Code({ url, instead, children }: { url: string | null; instead?: string; children: ComponentChildren }) {
  return (
    <div class="phone-setup">
      <div class={`qr ${url ? 'ready' : ''}`}>{url ? <QrCode text={url} /> : instead && <strong>{instead}</strong>}</div>
      <div class="phone-text">{children}</div>
    </div>
  )
}

/** Four modules of white on every side, which the standard asks for and cameras rely on. */
const QUIET_MODULES = 4

/** Black on white whatever the theme: a camera reads the other way round only sometimes. */
function QrCode({ text }: { text: string }) {
  const { path, size } = useMemo(() => qrPath(text), [text])
  return (
    <svg viewBox={`0 0 ${size} ${size}`} role="img" aria-label={t('tv_setup_code_description')} shape-rendering="crispEdges">
      <path d={path} fill="#000" />
    </svg>
  )
}

/** The code for [text] as one path, a rectangle for each run of dark modules. */
export function qrPath(text: string): { readonly path: string; readonly size: number } {
  const code = qrcode(0, 'M')
  code.addData(text)
  code.make()
  const count = code.getModuleCount()
  let path = ''
  for (let y = 0; y < count; y++) {
    for (let x = 0; x < count; x++) {
      if (!code.isDark(y, x)) continue
      const from = x
      while (x + 1 < count && code.isDark(y, x + 1)) x++
      const width = x - from + 1
      path += `M${from + QUIET_MODULES} ${y + QUIET_MODULES}h${width}v1h-${width}z`
    }
  }
  return { path, size: count + 2 * QUIET_MODULES }
}

// --- The remote ------------------------------------------------------------------------------------------------

/** The phone as the remote. Where nothing can answer a phone's browser, it says what can be done instead. */
export function PhoneRemoteScreen() {
  const { phone } = usePlatform()
  const navigation = useNavigation()
  const [attempt, setAttempt] = useState(0)
  const shown = useLink()
  const [door, allow] = useDoor(phone)
  useEffect(() => {
    if (!phone || door !== 'open') return
    // No `onKey`: the platform then sends key presses with a down and an up, and holding OK on the phone is a long press.
    // Opened again while the phone is still the remote, this shows the same code and goes on.
    if (link?.purpose !== 'remote' || link.hasFailed) start(phone, 'remote', { onText: typeText })
    return () => { if (link?.purpose === 'remote' && !link.isKept) stop(phone) }
  }, [phone, attempt, door])
  const own = shown?.purpose === 'remote' ? shown : null
  const face = !phone ? 'none' : isShut(door) ? 'shut' : own?.hasFailed ? 'failed' : own?.isConnected ? 'on' : 'waiting'
  const leave = () => navigation.pop()
  return (
    <Page onBack={leave} branch={face} class="phone-remote">
      <h1>{t('web_phone_remote')}</h1>
      {!phone ? (
        <>
          <p class="body">{t('web_phone_remote_bluetooth')}</p>
          <div class="chips"><Chip label={t('player_back')} selected first onPress={leave} /></div>
        </>
      ) : (
        <Code url={own?.url ?? null}>
          {face === 'shut' ? <DoorText door={door} /> : (
            <p>
              {t(face === 'failed' ? 'web_phone_no_network' : face === 'waiting' ? 'web_phone_remote_detail'
                : own?.isKept ? 'web_phone_remote_kept' : 'web_phone_remote_on')}
            </p>
          )}
          {face === 'waiting' && <p class="quiet">{t('tv_setup_page_blocked')}</p>}
          <div class="chips">
            {face === 'shut' && <Chip label={t('web_phone_door_allow')} selected first onPress={allow} />}
            {face === 'on' && (
              <>
                <Chip label={t('web_phone_remote_keep')} selected first onPress={() => { keep(); leave() }} />
                <Chip label={t('web_phone_remote_stop')} selected={false} onPress={() => { stop(phone); leave() }} />
              </>
            )}
            {face === 'failed' && (
              <Chip label={t('tv_consent_playlist_retry')} selected first onPress={() => setAttempt((it) => it + 1)} />
            )}
            {face !== 'on' && <Chip label={t('player_back')} selected={face === 'waiting'} onPress={leave} />}
          </div>
        </Code>
      )}
    </Page>
  )
}

function keep() {
  if (link) change({ ...link, isKept: true })
}

/** Whether a phone is the remote now, for the settings to say so. */
export function usePhoneIsRemote(): boolean {
  const shown = useLink()
  return shown?.purpose === 'remote' && shown.isConnected
}

/** For tests: as when the app has just been opened. */
export function forgetPhone(): void {
  turn++
  link = null
}
