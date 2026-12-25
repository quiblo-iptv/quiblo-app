/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { describe, expect, it } from 'vitest'
import {
  type AccountEvidence, detailsLine, hostOf, type StreamEvidence, streamEvidence, type StreamFault, verdictName, verdictOf,
} from '../../src/core/diagnosis'
import type { EngineFault } from '../../src/platform/platform'

/** Ported from `PlaybackVerdictTest.kt` and `DiagnosisDetailsTest.kt`. */
const ok = (active: number, max: number): AccountEvidence => ({ state: 'ok', expiresAt: null, active, max })
const healthy = ok(1, 2)
const full = ok(2, 2)
const none: AccountEvidence = { state: 'none' }
const unavailable: AccountEvidence = { state: 'unavailable' }

const stream = (fault: StreamFault, rest: Partial<StreamEvidence> = {}): StreamEvidence =>
  ({ fault, httpStatus: null, code: null, receivedData: false, ...rest })
const status = (httpStatus: number) => stream('status', { httpStatus })
const timedOut = stream('timeout')
const unreachable = stream('unreachable')
const decodedBadly = stream('format', { receivedData: true })

describe('whose fault it is', () => {
  it.each<[string, string, readonly AccountEvidence[], readonly StreamEvidence[]]>([
    ['of an account that has run out, whatever the stream said', 'expired', [{ state: 'expired', at: 1 }], [status(404), status(403), timedOut, decodedBadly]],
    ['of an account that is switched off', 'disabled', [{ state: 'disabled' }], [status(403)]],
    ['of a wrong password', 'credentials', [{ state: 'rejected' }], [status(403)]],
    ['of every screen in use and a refusal', 'limit', [full], [403, 429, 458, 509].map(status)],
    ['of a refusal with screens to spare', 'undetermined', [healthy], [status(403)]],
    ['of every screen in use and no refusal', 'undetermined', [full], [unreachable]],
    ['of a panel that does not answer', 'provider_down', [{ state: 'unreachable' }, { state: 'error', status: 503 }], [status(403)]],
    ['of a panel that blocks', 'blocking', [{ state: 'blocked' }], [status(403)]],
    ['of a channel that is not there', 'channel_offline', [healthy, full], [status(404), status(410)]],
    ['of a channel that sends nothing', 'channel_offline', [healthy], [timedOut]],
    ['of something that arrived and cannot be shown', 'format', [healthy], [decodedBadly]],
    ['of an error on a stream that worked', 'app', [healthy], [stream('other', { receivedData: true })]],
    ['of a stream that sent nothing', 'undetermined', [healthy], [stream('format'), stream('other')]],
    ['of a bad format without anybody to ask', 'undetermined', [none, unavailable], [decodedBadly]],
    ['of a playlist that wants a password', 'credentials', [none], [status(401)]],
    ['of a playlist whose host is gone', 'provider_down', [none], [unreachable]],
    ['of a playlist without that channel', 'channel_offline', [none], [status(404)]],
    ['of anything else about a playlist', 'undetermined', [none], [status(403), status(503), timedOut, stream('network')]],
    ['of an account nobody answered for', 'undetermined', [unavailable], [status(401), status(404), unreachable, timedOut]],
    ['of what nobody can explain', 'undetermined', [healthy], [unreachable, stream('network'), status(500)]],
  ])('%s: %s', (_, name, accounts, streams) => {
    for (const account of accounts) for (const it of streams) expect(verdictName(true, account, it), JSON.stringify([account, it])).toBe(name)
  })

  it('is the connection\'s before anybody else\'s', () => {
    for (const account of [healthy, none, unavailable]) expect(verdictName(false, account, status(403))).toBe('offline')
  })
})

describe('what is said about it', () => {
  const said = (account: AccountEvidence, it: StreamEvidence, isOnline = true) => {
    const { side, message, values, advice } = verdictOf(isOnline, account, it, 'http://panel.example.invalid/live/user/pass/1.ts')
    return [side, message, values, advice]
  }

  it('names the day an account ran out, when there is one', () => {
    const at = Date.UTC(2026, 0, 15, 12)
    const day = new Date(at).toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' })
    expect(said({ state: 'expired', at }, status(403))).toEqual(['subscription', 'player_verdict_expired_on', [day], 'player_advice_expired'])
    expect(said({ state: 'expired', at: null }, status(403))).toEqual(['subscription', 'player_verdict_expired', [], 'player_advice_expired'])
  })

  it('counts the screens', () => {
    expect(said(full, status(403))).toEqual(['subscription', 'player_verdict_limit_count', [2, 2], 'player_advice_limit'])
  })

  it('says that the subscription is fine only when somebody has said so', () => {
    expect(said(healthy, status(404))).toEqual(['provider', 'player_verdict_channel_offline', [], 'player_advice_channel_offline'])
    expect(said(none, status(404))).toEqual(['provider', 'player_verdict_channel_missing', [], 'player_advice_channel_offline'])
  })

  it('asks for a report of what is ours', () => {
    expect(said(healthy, decodedBadly)).toEqual(['quiblo', 'player_verdict_format', [], 'player_advice_report'])
    expect(said(healthy, stream('other', { receivedData: true }))).toEqual(['quiblo', 'player_verdict_app', [], 'player_advice_report'])
  })

  it('blames nobody without a reason', () => {
    expect(said(healthy, status(500))).toEqual(['unknown', 'player_verdict_undetermined', [], 'player_advice_undetermined'])
    expect(said(healthy, status(500), false)).toEqual(['connection', 'player_verdict_offline', [], 'player_advice_offline'])
  })
})

describe('what an engine saw', () => {
  const fault = (kind: EngineFault['kind'], code: string | null = null, httpStatus: number | null = null) => ({ kind, code, httpStatus })

  it.each<[EngineFault, boolean, StreamFault, boolean]>([
    [fault('http', null, 403), false, 'status', false], [fault('network'), false, 'unreachable', false],
    [fault('network'), true, 'network', true], [fault('network', 'manifestLoadTimeOut'), false, 'timeout', false],
    [fault('format'), false, 'format', true], [fault('decode'), true, 'format', true],
    [fault('unknown'), true, 'other', true], [fault('unknown'), false, 'other', false],
    [fault('network', 'NO_ANSWER'), false, 'timeout', false], [fault('network', 'TIMEOUT'), false, 'timeout', true],
    [fault('format', 'MEDIA_ERR_SRC_NOT_SUPPORTED', 200), false, 'format', true], [fault('http', 'EMPTY_ANSWER'), false, 'other', false],
  ])('%j, having played: %s', (it, hadPlayed, name, receivedData) => {
    expect(streamEvidence(it, hadPlayed)).toMatchObject({ fault: name, receivedData })
  })

  it('is passed on without the address it quotes (AC-XT-04)', () => {
    expect(streamEvidence(fault('network', 'failed to load http://panel.example.invalid/live/user/pass/1.ts now'), false).code)
      .toBe('failed to load (address) now')
  })
})

describe('the details', () => {
  it.each([
    ['http://panel.example.invalid:8080/live/someone/s3cret/1.ts', 'panel.example.invalid'],
    ['https://cdn.example.invalid/playlist?username=someone&password=s3cret', 'cdn.example.invalid'],
    ['https://cdn.example.invalid?password=s3cret', 'cdn.example.invalid'],
    ['http://someone:s3cret@cdn.example.invalid/x.m3u8', 'cdn.example.invalid'],
    ['http://someone:s3@cret@cdn.example.invalid/x.m3u8', 'cdn.example.invalid'],
    ['http://[2001:db8::1]:80/x', '[2001:db8::1]'], ['not a url at all', null],
  ])('of %s name %s', (url, host) => {
    expect(hostOf(url)).toBe(host)
  })

  it('never have a path in them', () => {
    expect(detailsLine(timedOut, { state: 'error', status: 503 }, 'panel.example.invalid'))
      .toBe('no engine error (load timed out) · no data · panel HTTP 503 · host panel.example.invalid')
    expect(detailsLine(stream('status', { httpStatus: 404, code: 'BAD_STATUS' }), none, null))
      .toBe('HTTP 404 · BAD_STATUS · no data · no account check (playlist)')
    expect(verdictOf(true, full, status(403), 'http://panel.example.invalid/live/someone/s3cret/1.ts').details)
      .toBe('HTTP 403 · no engine error · no data · account OK (2/2) · host panel.example.invalid')
  })
})
