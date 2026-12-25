/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { BufferMode } from '../core/model'
import type { EngineFault } from '../platform/platform'

/**
 * What an engine decides when a stream fails, as plain functions. Ported from `PlaybackDecisions.kt`, whose
 * comments say how each number was arrived at.
 */

/** `PlaybackError` in Kotlin, with `unreachable` for "nobody is there" and `timeout` for "it went quiet". */
export type PlaybackError =
  | 'gone' | 'rejected' | 'refused' | 'timeout' | 'unreachable' | 'network' | 'format' | 'decode' | 'unknown'

export interface Failure {
  readonly error: PlaybackError
  readonly httpStatus: number | null
  /** A name and never a sentence: an engine's sentences have addresses in them, and those have the account. */
  readonly code: string | null
}

/** An answer with nothing in it is a panel whose one screen is still held, and not a format (`BUG-066`). */
export const EMPTY_ANSWER: Failure = { error: 'refused', httpStatus: null, code: 'EMPTY_ANSWER' }

export const isSuccess = (status: number): boolean => status >= 200 && status < 300

export function failureOfStatus(status: number): Failure {
  return { error: errorOfStatus(status), httpStatus: status, code: `HTTP_${status}` }
}

/** `classifyStatus`: only 404 and 410 say that the stream is gone (`BUG-034`). */
function errorOfStatus(status: number): PlaybackError {
  if (status === 404 || status === 410) return 'gone'
  if (status === 401) return 'rejected'
  if (REFUSED_STATUSES.indexOf(status) >= 0 || (status >= 500 && status <= 599)) return 'refused'
  return 'unknown'
}

const REFUSED_STATUSES = [403, 429, 458, 460, 461, 462, 463, 469, 509]

const KINDS: Readonly<Record<PlaybackError, EngineFault['kind']>> = {
  gone: 'http', rejected: 'http', refused: 'http', timeout: 'network', unreachable: 'network', network: 'network',
  format: 'format', decode: 'decode', unknown: 'unknown',
}

export function faultOf(failure: Failure): EngineFault {
  const kind = failure.httpStatus !== null && !isSuccess(failure.httpStatus) ? 'http' : KINDS[failure.error]
  return { kind, httpStatus: failure.httpStatus, code: failure.code }
}

/** AC-PLAY-05: a dead stream says so inside this. */
export const INITIAL_LOAD_TIMEOUT = 12_000

/** AC-PLAY-06: tries for a stream that dropped after it had played. */
const MAX_RETRIES = 3
const RETRY_BASE_DELAY = 1_500

/** Tries for one that has not played yet, after 2 s and then 4 s. */
const INITIAL_LOAD_RETRIES = 2
const INITIAL_RETRY_BASE_DELAY = 2_000

const TERMINAL: readonly PlaybackError[] = ['gone', 'rejected', 'format']
const RETRIED_BEFORE_FIRST_FRAME: readonly PlaybackError[] = ['refused', 'timeout']

export interface Retry {
  readonly delay: number
  readonly attempt: number
}

/** `nextStep`: when to try the same thing again, or null to give up. */
export function nextRetry(error: PlaybackError, hasPlayed: boolean, retriesSoFar: number, elapsed: number): Retry | null {
  if (TERMINAL.indexOf(error) >= 0) return null
  const attempt = retriesSoFar + 1
  if (hasPlayed) return attempt > MAX_RETRIES ? null : { delay: RETRY_BASE_DELAY * attempt, attempt }
  const delay = INITIAL_RETRY_BASE_DELAY * attempt
  const isWorthIt = RETRIED_BEFORE_FIRST_FRAME.indexOf(error) >= 0 &&
    attempt <= INITIAL_LOAD_RETRIES &&
    elapsed + delay < INITIAL_LOAD_TIMEOUT
  return isWorthIt ? { delay, attempt } : null
}

/**
 * Whether what failed is this address, so that another one is worth asking at once.
 *
 * A refusal is not: the panel refuses the account's second connection whatever container it is for, and the other
 * address waits its turn with the retry. Neither is a rejected account.
 */
export function leavesAddress(error: PlaybackError): boolean {
  return error !== 'refused' && error !== 'timeout' && error !== 'rejected'
}

const VOD_LOAD_LIMIT = 40_000
const VOD_STALL = 4_000
const VOD_PROGRESS_CHECK = 2_000
const VOD_STALL_RELOADS = 1

export type LoadTimeoutStep = { readonly wait: number } | 'reload' | 'give-up'

/** `afterLoadTimeout`: whether a film that has not started in time is dead, or only slow (`BUG-062`). */
export function afterLoadTimeout(facts: {
  readonly isLive: boolean
  readonly hasReceived: boolean
  readonly sinceLastByte: number
  readonly elapsed: number
  readonly reloadsSoFar: number
}): LoadTimeoutStep {
  const timeLeft = VOD_LOAD_LIMIT - facts.elapsed
  if (facts.isLive || !facts.hasReceived || timeLeft <= 0) return 'give-up'
  if (facts.sinceLastByte < VOD_STALL) return { wait: Math.min(VOD_PROGRESS_CHECK, timeLeft) }
  if (facts.reloadsSoFar < VOD_STALL_RELOADS && timeLeft >= INITIAL_LOAD_TIMEOUT) return 'reload'
  return 'give-up'
}

/** A channel that played this long was working, whatever ended it (`BUG-104`). */
export const STEADY_PLAY = 30_000

/**
 * How long a picture may stand still, with nothing arriving, before the connection counts as lost.
 *
 * ExoPlayer has OkHttp's read timeout for this. Nothing in a browser reports a server that has gone quiet.
 */
export const STALL_LIMIT = 15_000

export interface BufferTimes {
  readonly min: number
  readonly max: number
  readonly forPlayback: number
  readonly forReplay: number
}

/** `BufferMode` in `PlayerSettings.kt`, in milliseconds. */
export const BUFFER_TIMES: Readonly<Record<BufferMode, BufferTimes>> = {
  LOW: { min: 5_000, max: 15_000, forPlayback: 750, forReplay: 1_500 },
  BALANCED: { min: 15_000, max: 30_000, forPlayback: 1_500, forReplay: 3_000 },
  HIGH: { min: 30_000, max: 60_000, forPlayback: 2_500, forReplay: 5_000 },
}
