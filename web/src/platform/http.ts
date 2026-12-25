/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { RequestError } from './platform'
import type { Request, Response } from './platform'

/** How long an answer may stay silent, at its start and at any point in it (`XtreamClient`: 30 s). */
const TIMEOUT = 30_000

/**
 * A GET with the page's own `fetch`.
 *
 * The time is counted from the last piece that came and not from the start: a list of a hundred thousand films over
 * a slow line takes minutes, and all of them are the provider answering.
 */
export async function requestByFetch(request: Request): Promise<Response> {
  const { signal, timeoutMs = TIMEOUT } = request
  const controller = new AbortController()
  let isLate = false
  let timer = 0
  const cancel = () => controller.abort()
  const wait = () => {
    window.clearTimeout(timer)
    timer = window.setTimeout(() => {
      isLate = true
      controller.abort()
    }, timeoutMs)
  }
  const finish = () => {
    window.clearTimeout(timer)
    signal?.removeEventListener('abort', cancel)
  }
  const reason = (otherwise: RequestError['reason']): RequestError =>
    new RequestError(signal?.aborted ? 'cancelled' : isLate ? 'timeout' : navigator.onLine === false ? 'offline' : otherwise)

  if (signal?.aborted) throw reason('cancelled')
  signal?.addEventListener('abort', cancel)
  wait()
  let response: globalThis.Response
  try {
    response = await fetch(request.url, { headers: { ...request.headers }, signal: controller.signal })
  } catch {
    finish()
    throw reason('unreachable')
  }
  window.clearTimeout(timer)

  return {
    status: response.status,
    url: response.url || request.url,
    text: async () => {
      wait()
      try {
        const decoder = decoderFor(response.headers.get('Content-Type'))
        const reader = response.body?.getReader()
        let text = ''
        while (reader) {
          const { done, value } = await reader.read()
          if (done) break
          wait()
          text += decoder.decode(value, { stream: true })
        }
        return text + decoder.decode()
      } catch {
        throw reason('cut-off')
      } finally {
        finish()
      }
    },
  }
}

function decoderFor(contentType: string | null): TextDecoder {
  const charset = /charset="?([\w-]+)/i.exec(contentType ?? '')?.[1]
  try {
    return new TextDecoder(charset ?? 'utf-8')
  } catch {
    return new TextDecoder()
  }
}
