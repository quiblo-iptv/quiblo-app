/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import './polyfills'
import './ui/styles.css'
import { render } from 'preact'
import { createLibrary } from './core/index'
import { createSecrets } from './core/secrets'
import { openStorage } from './core/storage'
import { createPlatform } from './platform/index'
import { App } from './ui/app'
import { createReceiver } from './ui/receiver'
import { fitToScreen } from './ui/units'

async function start() {
  fitToScreen()
  const [platform, storage] = await Promise.all([createPlatform(), openStorage()])
  const secrets = await createSecrets(storage)
  const library = createLibrary({ request: (it) => platform.request(it), storage, secrets, version: platform.version })
  const receiver = platform.remote && createReceiver(platform.remote, secrets)
  render(
    <App library={library} platform={platform} storage={storage} {...(receiver && { receiver })} />,
    document.getElementById('app') as HTMLElement,
  )
}

void start()
