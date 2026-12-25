/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { RemoteMemory, RemoteSecrets } from '../core/library'
import type { KnownPhone, RemoteLink, RemoteQuestion } from '../platform/platform'
import { addText, eraseText } from './remote'

/** What there is to show of Quiblo Remote. */
export interface ReceiverState {
  readonly radio: 'starting' | 'on' | 'off' | 'none'
  readonly phones: readonly KnownPhone[]
  /** The names of the ones that are the remote now. */
  readonly connected: readonly string[]
  readonly question: RemoteQuestion | null
}

/**
 * Lets phones with Quiblo Remote find this Quiblo: for as long as it is open once a phone is known, and before that
 * only while the screen that asks for one is there. Nobody who has no such phone has a radio turned on for it.
 */
export interface Receiver {
  readonly way: RemoteLink['way']
  state(): ReceiverState
  watch(onChange: () => void): () => void
  start(): Promise<void>
  /** A new phone may ask from now on. Gives the way to end that. */
  invite(): () => void
  answer(isYes: boolean): Promise<void>
  forget(phone: KnownPhone): Promise<void>
}

const ID_BYTES = 8

export function createReceiver(link: RemoteLink, secrets: RemoteSecrets): Receiver {
  let state: ReceiverState = { radio: 'starting', phones: [], connected: [], question: null }
  let id: RemoteMemory['id'] = []
  let isInviting = false
  const watchers = new Set<() => void>()
  const change = (part: Partial<ReceiverState>) => {
    state = { ...state, ...part }
    watchers.forEach((it) => it())
  }

  const remember = async (phones: readonly KnownPhone[]) => {
    change({ phones })
    await secrets.setRemote({ id, phones })
  }
  const handlers = {
    onState: ({ question, connected }: Pick<ReceiverState, 'question' | 'connected'>) => change({ question, connected }),
    onText: addText,
    onErase: eraseText,
  }

  const recall = async () => {
    const held = await secrets.remote().catch(() => null)
    id = held?.id ?? Array.from(crypto.getRandomValues(new Uint8Array(ID_BYTES)))
    change({ phones: held?.phones ?? [] })
  }
  const settle = async () => {
    const isWanted = isInviting || state.phones.length > 0
    if (isWanted && state.radio !== 'on') change({ radio: await link.open(id, state.phones, handlers) })
    if (state.radio !== 'on') return
    if (isWanted) await link.wait(isInviting)
    else {
      await link.close()
      change({ radio: 'starting', connected: [], question: null })
    }
  }
  // One after the other: a page that is left again at once would otherwise close what is not open yet.
  let queue: Promise<void> | null = null
  const inTurn = (step: () => Promise<void>) => {
    queue = (queue ?? recall()).then(step).catch(() => change({ radio: 'none' }))
    return queue
  }

  // Bluetooth is turned on in another window, and coming back from there is the sign that it may have been.
  window.addEventListener('focus', () => { if (state.radio === 'off') void inTurn(settle) })
  return {
    way: link.way,
    state: () => state,
    watch: (onChange) => {
      watchers.add(onChange)
      return () => { watchers.delete(onChange) }
    },
    start: () => inTurn(settle),
    invite: () => {
      isInviting = true
      void inTurn(settle)
      return () => {
        isInviting = false
        void inTurn(settle)
      }
    },
    answer: (isYes) => inTurn(async () => {
      const phone = await link.answer(isYes)
      if (phone) await remember([...state.phones, phone])
    }),
    forget: (phone) => inTurn(async () => {
      await remember(state.phones.filter((it) => it !== phone))
      await link.forget(phone)
      await settle()
    }),
  }
}
