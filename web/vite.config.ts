/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { readFileSync } from 'node:fs'
import { defineConfig } from 'vitest/config'

const { version } = JSON.parse(readFileSync(new URL('./package.json', import.meta.url), 'utf8')) as { version: string }

/**
 * One classic script and one stylesheet, at relative addresses.
 *
 * A packaged webOS app is opened from `file://`, where the engine refuses module scripts, and both televisions
 * are years behind the browser on a desk. `chrome68` is webOS TV 5 (2020), the oldest engine this is built for.
 */
export default defineConfig({
  base: './',
  define: { __VERSION__: JSON.stringify(version) },
  build: {
    target: 'chrome68',
    cssTarget: 'chrome68',
    outDir: 'dist',
    modulePreload: false,
    cssCodeSplit: false,
    assetsInlineLimit: 0,
    chunkSizeWarningLimit: 2000,
    rollupOptions: {
      output: {
        format: 'iife',
        inlineDynamicImports: true,
        entryFileNames: 'quiblo.js',
        assetFileNames: '[name][extname]',
      },
    },
  },
  plugins: [
    {
      name: 'classic-script',
      enforce: 'post',
      transformIndexHtml: (html) =>
        html.replace(/<script type="module" crossorigin src="([^"]+)"><\/script>/, '<script defer src="$1"></script>')
          .replace(/ crossorigin/g, ''),
    },
  ],
  test: { include: ['test/**/*.test.{ts,tsx}'], environment: 'node' },
})
