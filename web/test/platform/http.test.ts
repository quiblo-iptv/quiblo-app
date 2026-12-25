// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { requestByFetch } from '../../src/platform/http'
import { RequestError } from '../../src/platform/platform'

const url = 'http://example.invalid/list'
type Init = { signal: AbortSignal; headers: Record<string, string> }

/** Answers with [pieces], each after so many milliseconds, and goes quiet or breaks after the last. */
function answers(pieces: readonly (readonly [number, string | Uint8Array])[], after: 'end' | 'quiet' | 'break' = 'end', headers = {}): void {
  vi.stubGlobal('fetch', async (_url: string, { signal }: Init) => new Response(new ReadableStream({
    async start(stream) {
      signal.addEventListener('abort', () => stream.error(new DOMException('', 'AbortError')))
      for (const [delay, piece] of pieces) {
        await new Promise((done) => setTimeout(done, delay))
        if (signal.aborted) return
        stream.enqueue(typeof piece === 'string' ? new TextEncoder().encode(piece) : piece)
      }
      if (after === 'end') stream.close()
      if (after === 'break') stream.error(new TypeError('network error'))
    },
  }), { headers }))
}
const never = (): void => {
  vi.stubGlobal('fetch', (_url: string, { signal }: Init) => new Promise((_done, fail) => {
    signal.addEventListener('abort', () => fail(new DOMException('', 'AbortError')))
  }))
}
const reasonOf = async (work: Promise<unknown>): Promise<string> => {
  const caught = work.then(() => 'nothing', (error: unknown) => (error instanceof RequestError ? error.reason : String(error)))
  await vi.advanceTimersByTimeAsync(60_000)
  return caught
}

beforeEach(() => vi.useFakeTimers())
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('a request', () => {
  it('reads an answer in the encoding it says it has', async () => {
    answers([[0, new Uint8Array([0xe3, 0xd1])], [0, new Uint8Array([0xcd, 0xc8, 0xc7])]], 'end', { 'Content-Type': 'text/plain; charset=windows-1256' })
    const response = await requestByFetch({ url })
    expect([response.status, response.url]).toEqual([200, url])
    const text = response.text()
    await vi.advanceTimersByTimeAsync(1)
    expect(await text).toBe('مرحبا')
  })

  it('has all the time it needs while it goes on arriving', async () => {
    answers([[800, 'a'], [800, 'b'], [800, 'c']])
    const text = (await requestByFetch({ url, timeoutMs: 1000 })).text()
    await vi.advanceTimersByTimeAsync(3000)
    expect(await text).toBe('abc')
  })

  it('names what went wrong', async () => {
    never()
    expect(await reasonOf(requestByFetch({ url, timeoutMs: 1000 }))).toBe('timeout')
    answers([[0, 'a']], 'quiet')
    expect(await reasonOf(requestByFetch({ url, timeoutMs: 1000 }).then((it) => it.text()))).toBe('timeout')
    answers([[0, 'a']], 'break')
    expect(await reasonOf(requestByFetch({ url }).then((it) => it.text()))).toBe('cut-off')
    vi.stubGlobal('fetch', async () => { throw new TypeError('Failed to fetch') })
    expect(await reasonOf(requestByFetch({ url }))).toBe('unreachable')
    vi.spyOn(navigator, 'onLine', 'get').mockReturnValue(false)
    expect(await reasonOf(requestByFetch({ url }))).toBe('offline')
  })

  it('is cancelled before, during and after its first word', async () => {
    never()
    const early = new AbortController()
    early.abort()
    expect(await reasonOf(requestByFetch({ url, signal: early.signal }))).toBe('cancelled')
    const waiting = new AbortController()
    const work = requestByFetch({ url, signal: waiting.signal })
    waiting.abort()
    expect(await reasonOf(work)).toBe('cancelled')
    answers([[0, 'a']], 'quiet')
    const reading = new AbortController()
    const text = requestByFetch({ url, signal: reading.signal }).then((it) => it.text())
    setTimeout(() => reading.abort(), 10)
    expect(await reasonOf(text)).toBe('cancelled')
  })
})
