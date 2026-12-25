/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { createSocket } from 'node:dgram'
import { once } from 'node:events'
import { connect, type Socket } from 'node:net'
import { afterEach, describe, expect, it, vi } from 'vitest'
// @ts-expect-error What runs on the television has no types.
import { isAtHome, listen } from '../../webos/service/home.js'

/** The real thing on this computer's own network, on a port the system picks for the test. */
let port = 0
const open: (() => void)[] = []
afterEach(() => open.splice(0).forEach((close) => close()))

async function house(isWelcome = () => true) {
  port = 42000 + Math.floor(Math.random() * 2000)
  const said: string[] = []
  const ready = vi.fn()
  const heard = {
    onReady: ready,
    onMessage: (link: string, bytes: Buffer) => said.push(`${link}: ${bytes}`),
    onGone: (link: string) => said.push(`${link} gone`),
    onFailed: (error: Error) => said.push(`failed ${error.message}`),
  }
  const it = listen(heard, { port, isWelcome }) as { close(): void; send(link: string, message: Buffer, isLast?: boolean): void }
  open.push(it.close)
  await vi.waitFor(() => expect(ready).toHaveBeenCalled())
  return { ...it, said }
}

async function ask(question: string): Promise<Buffer | null> {
  const socket = createSocket('udp4')
  open.push(() => socket.close())
  socket.send(question, port, '127.0.0.1')
  return Promise.race([
    once(socket, 'message').then(([answer]) => answer as Buffer),
    new Promise<null>((resolve) => { setTimeout(() => resolve(null), 150) }),
  ])
}

async function call(): Promise<Socket & { heard: Buffer[] }> {
  const answer = await ask('Quiblo Remote 1?') as Buffer
  const socket = Object.assign(connect(answer.readUInt16BE(16), '127.0.0.1'), { heard: [] as Buffer[] })
  open.push(() => socket.destroy())
  socket.on('data', (part) => socket.heard.push(part as Buffer))
  await once(socket, 'connect')
  return socket
}

describe('what listens for a phone on an LG', () => {
  it('answers the question of Quiblo Remote with where it is, and no other', async () => {
    await house()
    const answer = await ask('Quiblo Remote 1?') as Buffer
    expect(answer.subarray(0, 16).toString()).toBe('Quiblo Remote 1!')
    expect(answer).toHaveLength(18)
    expect(await ask('Quiblo Remote 2?')).toBeNull()
  })

  it('puts messages together that came in pieces, and takes them apart that came as one', async () => {
    const { said } = await house()
    const phone = await call()
    phone.write(Buffer.from('\u0003one\u0005th', 'latin1'))
    await vi.waitFor(() => expect(said).toEqual(['1: one']))
    phone.write('ree')
    await vi.waitFor(() => expect(said).toEqual(['1: one', '1: three']))
  })

  it('says that it is still there', async () => {
    const { said } = await house()
    const phone = await call()
    phone.write(Buffer.from([0]))
    await vi.waitFor(() => expect(Buffer.concat(phone.heard)).toEqual(Buffer.from([0])))
    expect(said).toEqual([])
  })

  it('sends to the phone it is told to, and hangs up after the last word', async () => {
    const { send, said } = await house()
    const [first, second] = [await call(), await call()]
    send('2', Buffer.from('bye'), true)
    await once(second, 'close')
    expect(Buffer.concat(second.heard).toString('latin1')).toBe('\u0003bye')
    expect(first.heard).toEqual([])
    await vi.waitFor(() => expect(said).toEqual(['2 gone']))
    send('2', Buffer.from('nobody'))
  })

  it('has nothing open once it is closed', async () => {
    const { close, said } = await house()
    const phone = await call()
    close()
    await once(phone, 'close')
    expect(await ask('Quiblo Remote 1?')).toBeNull()
    expect(said).toEqual([])
  })

  it('does not know anybody from outside', async () => {
    await house(() => false)
    expect(await ask('Quiblo Remote 1?')).toBeNull()
    expect(['10.0.0.4', '172.16.9.9', '172.31.0.1', '192.168.1.14', '169.254.3.2'].every((it) => isAtHome(it))).toBe(true)
    expect(['8.8.8.8', '172.32.0.1', '192.169.0.1', '::1', undefined].some((it) => isAtHome(it))).toBe(false)
  })
})
