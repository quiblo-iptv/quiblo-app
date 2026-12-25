/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
'use strict'

const Service = require('webos-service')
const home = require('./home')

/**
 * The part of Quiblo that can listen, which a page on an LG cannot (`FREEZE.md` Amendment 20). `webos-remote.ts` is the
 * page's end of it.
 *
 * It listens for as long as the page has asked it to and is there itself. The system ends the whole of it seconds after.
 */
const service = new Service('dev.quiblo.webos.remote')
let now = null

function stop(listening) {
  if (!listening) return
  listening.house.close()
  if (listening.stay) service.activityManager.complete(listening.stay)
  listening.stay = null
  if (now === listening) now = null
}

service.register('listen', (message) => {
  // A page that was opened again does not wait for the one before it to be given up.
  stop(now)
  const listening = { token: message.uniqueToken, stay: null }
  now = listening
  service.activityManager.create('listening', (activity) => {
    if (now === listening) listening.stay = activity
    else service.activityManager.complete(activity)
  })
  listening.house = home.listen({
    onReady: () => message.respond({ returnValue: true, subscribed: true }),
    onMessage: (link, bytes) => message.respond({ returnValue: true, link, message: bytes.toString('base64') }),
    onGone: (link) => message.respond({ returnValue: true, link, isGone: true }),
    onFailed: (error) => {
      message.respond({ returnValue: false, errorCode: -1, errorText: String(error) })
      stop(listening)
    },
  })
}, (message) => { if (now && now.token === message.uniqueToken) stop(now) })

service.register('send', (message) => {
  const { link, message: text = '', isLast = false } = message.payload
  if (now) now.house.send(link, Buffer.from(text, 'base64'), isLast)
  message.respond({ returnValue: now !== null })
})
