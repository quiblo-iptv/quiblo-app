/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import Hls from 'hls.js'
import type { HlsConfig, Loader, LoaderCallbacks, LoaderConfiguration, LoaderContext, LoaderStats } from 'hls.js'

export interface LoaderHooks {
  readonly relay: ((url: string) => string) | undefined
  /** Each playlist, key and segment, once it is here. */
  readonly onLoaded: (data: unknown) => void
}

/**
 * hls.js's own loader with every request sent through the relay (Amendment 15).
 *
 * hls.js works a segment's address out from the one its playlist came from. Behind a relay that would be an address
 * on this computer, so it is told the real one, which the relay says in `X-Quiblo-Url`: it differs from the one asked
 * for whenever a provider redirects, which most of them do.
 */
export function relayedLoader({ relay, onLoaded }: LoaderHooks): HlsConfig['loader'] {
  const Inner = Hls.DefaultConfig.loader

  return class RelayedLoader implements Loader<LoaderContext> {
    context: LoaderContext | null = null
    private readonly inner: Loader<LoaderContext>

    constructor(config: HlsConfig) {
      this.inner = new Inner(config)
    }

    get stats(): LoaderStats {
      return this.inner.stats
    }

    load(context: LoaderContext, config: LoaderConfiguration, callbacks: LoaderCallbacks<LoaderContext>): void {
      this.context = context
      const { onAbort, onProgress } = callbacks
      this.inner.load(relay ? { ...context, url: relay(context.url) } : context, config, {
        onSuccess: (response, stats, _context, details) => {
          if (relay) response.url = realAddress(details) ?? context.url
          onLoaded(response.data)
          callbacks.onSuccess(response, stats, context, details)
        },
        onError: (error, _context, details, stats) => callbacks.onError(error, context, details, stats),
        onTimeout: (stats, _context, details) => callbacks.onTimeout(stats, context, details),
        ...(onAbort ? { onAbort: (stats, _context, details) => onAbort(stats, context, details) } : {}),
        ...(onProgress ? { onProgress: (stats, _context, data, details) => onProgress(stats, context, data, details) } : {}),
      })
    }

    abort(): void {
      this.inner.abort()
    }

    destroy(): void {
      this.inner.destroy()
      this.context = null
    }

    getCacheAge(): number | null {
      return this.inner.getCacheAge?.() ?? null
    }

    getResponseHeader(name: string): string | null {
      return this.inner.getResponseHeader?.(name) ?? null
    }
  }
}

function realAddress(details: unknown): string | null {
  const request = details as { getResponseHeader?: (name: string) => string | null } | null
  return request?.getResponseHeader?.('X-Quiblo-Url') ?? null
}
