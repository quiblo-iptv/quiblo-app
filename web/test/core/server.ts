/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { type Request, RequestError, type Response } from '../../src/platform/platform'

/** What a made-up server says to one question: a body, a status without one, or no answer at all. */
export type Reply = string | number | RequestError | Promise<string>

export interface Server {
  readonly request: (request: Request) => Promise<Response>
  /** Every address asked for, in order. */
  readonly asked: string[]
}

/** A server that [reply]s, given the address and the parameter `action`, which is how a panel is asked for things. */
export function server(reply: (url: URL, action: string | null) => Reply | undefined): Server {
  const asked: string[] = []
  return {
    asked,
    async request({ url }) {
      asked.push(url)
      const address = new URL(url)
      const answer = await (reply(address, address.searchParams.get('action')) ?? 404)
      if (answer instanceof RequestError) throw answer
      return typeof answer === 'number'
        ? { status: answer, url, text: async () => '' }
        : { status: 200, url, text: async () => answer }
    },
  }
}

export const PANEL = 'http://panel.example.invalid:8080'
export const ACCOUNT = { username: 'user', password: 'pass' }
export const ACCEPTED = '{"user_info":{"username":"user","auth":1,"status":"Active","exp_date":"4000000000"}}'

/** A panel with [bodies] by action, `account` for the question without one, and an empty list for the rest. */
export function panelWith(bodies: Readonly<Record<string, Reply>>): Server {
  return server((_, action) => bodies[action ?? 'account'] ?? (action ? '[]' : ACCEPTED))
}

export { RequestError }
