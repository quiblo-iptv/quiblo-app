/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
'use strict'

const dgram = require('dgram')
const net = require('net')

/**
 * What carries the messages of Quiblo Remote where Bluetooth is not an app's to use: the network at home. The rules are
 * at `HomeProtocol.kt` in `:core:remote`. Nothing is read or decided here. What is inside a message is sealed for the
 * page, and this has no key.
 *
 * It runs in the Node.js of the television, which is version 8 on the oldest set there is.
 */
const PORT = 41926
const QUESTION = 'Quiblo Remote 1?'
const ANSWER = 'Quiblo Remote 1!'
/** A phone says every three seconds that it is still there. */
const SILENCE_MILLIS = 10000
const MOST_PHONES = 8

/** The addresses that no router carries any further: RFC 1918, and the ones machines give themselves. */
function isAtHome(address) {
  const [a, b] = String(address).split('.').map(Number)
  return a === 10 || (a === 172 && b >= 16 && b < 32) || (a === 192 && b === 168) || (a === 169 && b === 254)
}

/**
 * Answers phones that ask, and gives each that calls a link with a name of its own.
 *
 * `handlers`: `onReady()`, `onMessage(link, bytes)`, `onGone(link)`, and `onFailed(error)` when nothing can listen.
 */
function listen(handlers, { port = PORT, isWelcome = isAtHome } = {}) {
  const lines = new Map()
  let count = 0
  let isClosed = false

  const server = net.createServer((socket) => {
    if (!isWelcome(socket.remoteAddress) || lines.size >= MOST_PHONES) return void socket.destroy()
    const link = String(++count)
    let rest = Buffer.alloc(0)
    lines.set(link, socket)
    socket.setNoDelay(true)
    socket.setTimeout(SILENCE_MILLIS, () => socket.destroy())
    socket.on('data', (part) => {
      rest = Buffer.concat([rest, part])
      // Its length is the first byte of a message. One of no length asks whether anybody is still here.
      while (rest.length > 0 && rest.length > rest[0]) {
        const message = rest.slice(1, 1 + rest[0])
        rest = rest.slice(1 + rest[0])
        if (message.length > 0) handlers.onMessage(link, message)
        else socket.write(Buffer.from([0]))
      }
    })
    socket.on('error', () => {})
    socket.on('close', () => {
      lines.delete(link)
      if (!isClosed) handlers.onGone(link)
    })
  })
  const questions = dgram.createSocket({ type: 'udp4', reuseAddr: true })
  questions.on('message', (text, from) => {
    if (isClosed || !isWelcome(from.address) || text.toString() !== QUESTION) return
    const answer = Buffer.from(`${ANSWER}..`)
    answer.writeUInt16BE(server.address().port, ANSWER.length)
    questions.send(answer, from.port, from.address, () => {})
  })

  const close = () => {
    if (isClosed) return
    isClosed = true
    lines.forEach((socket) => socket.destroy())
    server.close()
    questions.close()
  }
  const fail = (error) => {
    if (isClosed) return
    close()
    handlers.onFailed(error)
  }
  server.on('error', fail)
  questions.on('error', fail)
  server.listen(0, '0.0.0.0', () => questions.bind(port, '0.0.0.0', () => { if (!isClosed) handlers.onReady() }))

  return {
    close,
    /** Sends a message, and hangs up after it when it `isLast`. */
    send(link, message, isLast) {
      const socket = lines.get(link)
      if (!socket) return
      if (message.length > 0) socket.write(Buffer.concat([Buffer.from([message.length]), message]))
      if (isLast) socket.end()
    },
  }
}

module.exports = { isAtHome, listen }
