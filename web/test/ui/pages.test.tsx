// @vitest-environment jsdom
/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { act } from 'preact/test-utils'
import { useState } from 'preact/hooks'
import { afterEach, beforeAll, expect, it } from 'vitest'
import { Page } from '../../src/ui/pages'
import { Dialog, FocusRow } from '../../src/ui/parts'
import { listen } from '../../src/ui/remote'
import type { Screen } from './fakes'
import { at, keys, layOutInOrder, show } from './fakes'

beforeAll(layOutInOrder)
let screen: Screen
afterEach(() => screen.close())

let showRows: (rows: readonly string[]) => void
function Rows() {
  const [rows, setRows] = useState<readonly string[]>(['one', 'two', 'three'])
  showRows = setRows
  return <Page onBack={() => {}} branch="rows">{rows.map((it) => <FocusRow key={it} onPress={() => {}}>{it}</FocusRow>)}</Page>
}

it('gives the focus to another row when the one that had it is gone', async () => {
  screen = await show(<Rows />)
  await keys('down')
  expect(at()).toBe('two')
  await act(() => showRows(['one', 'three']))
  expect(at()).toBe('one')
})

it('leaves the focus to the layer when the row that had it was only covered', async () => {
  screen = await show(<Rows />)
  await keys('down')
  await act(() => (document.activeElement as HTMLElement).blur())
  await act(() => showRows(['one', 'two']))
  expect(document.activeElement).toBe(document.body)
})

const frames = () => new Promise((done) => setTimeout(done, 80))
let openDialog: (isOpen: boolean) => void
function RowsWithDialog() {
  const [isOpen, setOpen] = useState(false)
  openDialog = setOpen
  return (
    <Page onBack={() => {}} branch="rows">
      <FocusRow onPress={() => {}}>one</FocusRow>
      <FocusRow onPress={() => {}}>two</FocusRow>
      {isOpen && <Dialog title="Sure?" onBack={() => openDialog(false)}><FocusRow onPress={() => {}}>yes</FocusRow></Dialog>}
    </Page>
  )
}

it('gives the focus back to what a dialog was opened from', async () => {
  const stop = listen(() => null, () => {})
  screen = await show(<RowsWithDialog />)
  await keys('down')
  // Not in `act`, which runs every effect at once: on a page the frame in which a lost focus is rescued comes first.
  openDialog(true)
  await frames()
  expect(at()).toBe('yes')
  await keys('back')
  await frames()
  expect(at()).toBe('two')
  stop()
})
