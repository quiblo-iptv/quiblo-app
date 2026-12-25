/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { RequestError, type Request, type Response } from '../platform/platform'
import type { SourceError } from './library'

export type Fetch = (request: Request) => Promise<Response>

/** Everything that can be wrong with a provider: `SourceError` in Kotlin, which tells more of them apart than a screen does. */
export type Failure =
  | 'offline' | 'timeout' | 'unreachable' | 'cut-off' | 'bad-address' | 'not-found' | 'not-a-playlist' | 'empty'
  | 'unauthorised' | 'expired' | 'disabled' | 'blocked' | 'unknown'
  | { readonly status: number }

export type Answer<T> = { readonly ok: true; readonly value: T } | { readonly ok: false; readonly failure: Failure }

export function ok<T>(value: T): Answer<T> {
  return { ok: true, value }
}

export function failed(failure: Failure): { readonly ok: false; readonly failure: Failure } {
  return { ok: false, failure }
}

/** What went wrong with a request, from whatever was thrown. The error itself is dropped: its text can hold an address. */
export function failureOf(error: unknown): Failure {
  if (error instanceof RequestError) return error.reason === 'cancelled' ? 'unknown' : error.reason
  return 'unknown'
}

export function sourceError(failure: Failure): SourceError {
  switch (failure) {
    case 'offline': case 'unreachable': return 'unreachable'
    case 'unauthorised': case 'expired': case 'disabled': case 'blocked': return 'refused'
    case 'not-found': case 'bad-address': return 'bad-address'
    case 'timeout': case 'not-a-playlist': case 'empty': case 'cut-off': return failure
    default: return 'unknown'
  }
}
