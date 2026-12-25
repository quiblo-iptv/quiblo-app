/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { EngineFault } from '../platform/platform'
import type { Verdict } from './library'
import type { AccountHealth } from './xtream/client'

/**
 * Whose fault it is that nothing plays. Ported from `core/data/diagnostics` and `VerdictText.kt`.
 *
 * Two witnesses: what the player saw, and what the provider says about the account when asked. Where they do not
 * settle it, it says so. "Probably your provider" is what every other app says, and it is worth nothing.
 */
export type StreamFault = 'status' | 'unreachable' | 'timeout' | 'network' | 'format' | 'other'

export interface StreamEvidence {
  readonly fault: StreamFault
  readonly httpStatus: number | null
  readonly code: string | null
  readonly receivedData: boolean
}

/** `none` for a playlist, which has no account to ask about, and `unavailable` when it was asked and said nothing. */
export type AccountEvidence = AccountHealth | { readonly state: 'none' | 'unavailable' }

export function streamEvidence(fault: EngineFault, hadPlayed: boolean): StreamEvidence {
  // To say that a format is wrong, a player has to have been given some of it.
  const hasLooked = fault.kind === 'format' || fault.kind === 'decode'
  return {
    fault: faultOf(fault, hadPlayed),
    httpStatus: fault.httpStatus,
    // Engines quote the address they failed at, and a provider's address has the password in it (AC-XT-04).
    code: fault.code?.replace(/\b[a-z][a-z0-9+.-]*:\/\/\S+/gi, '(address)') ?? null,
    // A load that ran out of time with something arrived is slow. With nothing, there is nothing there.
    receivedData: hadPlayed || hasLooked || fault.code === 'TIMEOUT',
  }
}

function faultOf({ kind, httpStatus, code }: EngineFault, hadPlayed: boolean): StreamFault {
  if (httpStatus !== null && (httpStatus < 200 || httpStatus > 299)) return 'status'
  if (kind === 'format' || kind === 'decode') return 'format'
  // The names are those of `player/engine-base.ts`, and of the engines for one piece of a stream.
  if (code && /^NO_ANSWER$|time.?d?.?out/i.test(code)) return 'timeout'
  if (kind === 'network') return hadPlayed ? 'network' : 'unreachable'
  return 'other'
}

type Name =
  | 'offline' | 'expired' | 'disabled' | 'credentials' | 'limit' | 'provider_down' | 'blocking' | 'channel_offline'
  | 'format' | 'app' | 'undetermined'

const GONE: ReadonlySet<number | null> = new Set([404, 410])
/** What panels answer when an account is in use on as many screens as it may be. */
const TOO_MANY: ReadonlySet<number | null> = new Set([403, 429, 458, 509])

export function verdictName(isOnline: boolean, account: AccountEvidence, stream: StreamEvidence): Name {
  if (!isOnline) return 'offline'
  switch (account.state) {
    case 'offline': return 'offline'
    case 'expired': return 'expired'
    case 'disabled': return 'disabled'
    case 'rejected': return 'credentials'
    case 'unreachable': case 'error': return 'provider_down'
    case 'blocked': return 'blocking'
    case 'unavailable': return 'undetermined'
    case 'none':
      if (stream.httpStatus === 401) return 'credentials'
      if (stream.fault === 'unreachable') return 'provider_down'
      return GONE.has(stream.httpStatus) ? 'channel_offline' : 'undetermined'
    case 'ok':
      if (isAtLimit(account) && TOO_MANY.has(stream.httpStatus)) return 'limit'
      if (GONE.has(stream.httpStatus)) return 'channel_offline'
      if (stream.fault === 'timeout' && !stream.receivedData) return 'channel_offline'
      if (stream.receivedData && stream.fault === 'format') return 'format'
      return stream.receivedData && stream.fault === 'other' ? 'app' : 'undetermined'
  }
}

function isAtLimit({ active, max }: Extract<AccountHealth, { state: 'ok' }>): boolean {
  return active !== null && max !== null && max > 0 && active >= max
}

const SIDES: Readonly<Record<Name, Verdict['side']>> = {
  offline: 'connection',
  expired: 'subscription', disabled: 'subscription', credentials: 'subscription', limit: 'subscription',
  provider_down: 'provider', blocking: 'provider', channel_offline: 'provider',
  format: 'quiblo', app: 'quiblo',
  undetermined: 'unknown',
}

export function verdictOf(isOnline: boolean, account: AccountEvidence, stream: StreamEvidence, url: string): Verdict {
  const name = verdictName(isOnline, account, stream)
  const isOurs = name === 'format' || name === 'app'
  return {
    side: SIDES[name],
    ...headline(name, account),
    advice: `player_advice_${isOurs ? 'report' : name}`,
    details: detailsLine(stream, account, hostOf(url)),
  }
}

function headline(name: Name, account: AccountEvidence): Pick<Verdict, 'message' | 'values'> {
  const plain = { message: `player_verdict_${name}`, values: [] }
  if (name === 'expired' && account.state === 'expired' && account.at !== null) {
    const date = new Date(account.at).toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' })
    return { message: 'player_verdict_expired_on', values: [date] }
  }
  if (name === 'limit' && account.state === 'ok' && account.active !== null && account.max !== null) {
    return { message: 'player_verdict_limit_count', values: [account.active, account.max] }
  }
  // "Your subscription is active, but…" only when somebody has said so.
  if (name === 'channel_offline' && account.state !== 'ok') return { message: 'player_verdict_channel_missing', values: [] }
  return plain
}

/** One line for a report. The host and never the address, which has the account in it (AC-XT-04). */
export function detailsLine(stream: StreamEvidence, account: AccountEvidence, host: string | null): string {
  return [
    stream.httpStatus !== null && `HTTP ${stream.httpStatus}`,
    stream.code ?? (stream.fault === 'timeout' ? 'no engine error (load timed out)' : 'no engine error'),
    stream.receivedData ? 'data received' : 'no data',
    accountText(account),
    host && `host ${host}`,
  ].filter(Boolean).join(' · ')
}

function accountText(account: AccountEvidence): string {
  switch (account.state) {
    case 'none': return 'no account check (playlist)'
    case 'unavailable': return 'account check unavailable'
    case 'offline': return 'device offline'
    case 'ok':
      return account.active !== null && account.max !== null ? `account OK (${account.active}/${account.max})` : 'account OK'
    case 'expired': return 'account expired'
    case 'disabled': return 'account disabled'
    case 'rejected': return 'credentials rejected'
    case 'unreachable': return 'panel unreachable'
    case 'error': return `panel HTTP ${account.status}`
    case 'blocked': return 'panel blocking requests'
  }
}

export function hostOf(url: string): string | null {
  return /^[a-z][a-z0-9+.-]*:\/\/(?:[^/?#]*@)?(\[[^\]/?#]+\]|[^/?#:]+)/i.exec(url.trim())?.[1] ?? null
}
