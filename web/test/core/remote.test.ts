/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { describe, expect, it } from 'vitest'
import { fromSecret, numberOf, openSession, phoneId, toBytes, type Bytes } from '../../src/core/remote/keys'
import { fitting, KIND, MAX_MESSAGE_BYTES, QuibloReceiver } from '../../src/core/remote/receiver'
import type { KnownPhone, RemoteQuestion } from '../../src/platform/platform'
import { message, Phone } from '../phone'

const hex = (bytes: Uint8Array) => Array.from(bytes, (it) => it.toString(16).padStart(2, '0')).join('')
const counted = (size: number, at: (i: number) => number): Bytes => Uint8Array.from({ length: size }, (_, i) => at(i))

/** `RemoteVectorsTest.kt` and `remote.rs` have the same numbers. When one changes, phones that are out there stop. */
describe('the keys of Quiblo Remote', () => {
  const phoneNonce = counted(16, (i) => i)
  const quibloNonce = counted(16, (i) => i + 100)
  const key = counted(32, (i) => i + 7)

  it('are the same as on the phone', async () => {
    expect(hex(await phoneId(key))).toBe('94107ae12b1d8ddc')
    expect(await numberOf(counted(65, () => 1), counted(65, () => 2), phoneNonce, quibloNonce)).toBe('947498')
    const { toPhone, toQuiblo } = await openSession(key, phoneNonce, quibloNonce)
    expect(hex(toPhone.close(toBytes('تلفزيون')))).toBe('466eb59fbd28ea209152756c79df79ab0df89d4490e686219126c57db0d7')
    expect(hex(toQuiblo.close(new Uint8Array([0])))).toBe('056aa438d8d56b6d8753cc3a1b6eb932d3')
    expect(hex(toQuiblo.close(new Uint8Array([1, 14, 2])))).toBe('204e116d4285651d07776922396406ef1bc7ae')
    expect(hex(toQuiblo.close(new Uint8Array([2, ...toBytes('سلام')]))))
      .toBe('e65256e1589dc42c4ab75246bc223858dfc975f5ee999219a2')
  })

  it('make one whole of two halves', async () => {
    expect(hex(await fromSecret(counted(32, (i) => i * 3), phoneNonce, quibloNonce)))
      .toBe('8263b733140cf2ddda9695b3990179de98951db094a26b837147ac33d017511d')
  })
})

function television() {
  const phones: KnownPhone[] = []
  const done: string[] = []
  let state = { question: null as RemoteQuestion | null, connected: [] as readonly string[] }
  const receiver = new QuibloReceiver({ id: [5, 0, 0, 0, 0, 0, 0, 255], name: 'الصالة' }, () => phones, {
    onState: (next) => { state = next },
    onPress: (key, press) => done.push(`${key} ${press}`),
    onText: (text) => done.push(text),
  })
  receiver.isWaitingForNew = true
  const over: string[] = []
  const phone = (name: string, link = name) => new Phone(name, async (said) => {
    const { answer, isOver } = await receiver.receive(link, said)
    if (isOver) over.push(link)
    return answer ?? null
  })
  const accept = () => {
    const yes = receiver.accept()
    if (yes) phones.push(yes.phone)
    return yes
  }
  return { phones, done, over, receiver, phone, accept, state: () => state }
}

/** One that was let in, and is the remote now. */
async function connected(tv = television(), name = 'Pixel') {
  const phone = tv.phone(name)
  await phone.pair()
  tv.accept()
  await phone.open()
  return { ...tv, phone }
}

describe('Quiblo and the phones that are near', () => {
  it('says who it is and what it can do', async () => {
    const { answer } = await television().receiver.receive('a', message(KIND.HELLO, new Uint8Array([1])))
    expect(Array.from(answer ?? []).slice(0, 12)).toEqual([KIND.QUIBLO, 1, 5, 0, 0, 0, 0, 0, 0, 255, 0x0F, 0xFF])
    expect(new TextDecoder().decode(answer?.slice(12))).toBe('الصالة')
  })

  it('shows the number the phone shows, and is driven by it after a yes', async () => {
    const tv = television()
    const phone = tv.phone('Pixel')
    const number = await phone.pair()
    expect(number).toMatch(/^\d{6}$/)
    expect(tv.state()).toEqual({ question: { phone: 'Pixel', number }, connected: [] })
    // Not before the yes.
    expect(await phone.open()).toBeNull()

    expect(tv.accept()).toMatchObject({ link: 'Pixel', message: new Uint8Array([KIND.YES]), phone: { name: 'Pixel' } })
    expect(tv.state().question).toBeNull()
    expect(await phone.open()).toBe('الصالة')
    expect(tv.state().connected).toEqual(['Pixel'])
    await phone.press(1, 3, 0)
    await phone.press(1, 3, 1)
    await phone.press(1, 3, 2)
    await phone.type('بحث 1')
    await phone.press(1, 11, 0)
    expect(tv.done).toEqual(['right down', 'right repeat', 'right up', 'بحث 1', 'erase down'])
  })

  it('lets nobody in that was refused, or while nobody is asking for one', async () => {
    const tv = television()
    const phone = tv.phone('Pixel')
    await phone.pair()
    expect(tv.receiver.refuse()).toEqual({ link: 'Pixel', message: new Uint8Array([KIND.NO]) })
    expect(tv.receiver.accept()).toBeNull()
    expect(await phone.open()).toBeNull()
    tv.receiver.isWaitingForNew = false
    expect(await phone.pair()).toBeNull()
    expect(tv.over).toEqual(['Pixel'])
  })

  it('has one question at a time', async () => {
    const tv = television()
    const number = await tv.phone('Pixel').pair()
    expect(await tv.phone('Other').pair()).toBeNull()
    expect(tv.state().question).toEqual({ phone: 'Pixel', number })
    tv.receiver.gone('Pixel')
    expect(tv.state().question).toBeNull()
    expect(await tv.phone('Third').pair()).not.toBeNull()
  })

  it('hangs up on a phone whose key is not the one it promised', async () => {
    const tv = television()
    await tv.phone('Pixel').pair((key) => key.map((it) => it ^ 1))
    expect(tv.over).toEqual(['Pixel'])
    expect(tv.state().question).toBeNull()
  })

  it('does nothing for a press that was heard and sent again, or changed', async () => {
    const tv = await connected()
    const press = tv.phone.sealed(new Uint8Array([1, 0, 0]))
    await tv.receiver.receive('Pixel', press)
    const again = await tv.receiver.receive('Pixel', press)
    expect(again).toEqual({ answer: new Uint8Array([KIND.BYE]), isOver: true })
    // It is let go of, because the one that would have said so is hung up on.
    expect(tv.done).toEqual(['up down', 'up up'])
    expect(tv.state().connected).toEqual([])
  })

  it.each([
    ['nothing', new Uint8Array()],
    ['a kind there is not', new Uint8Array([99])],
    ['a press before there is a key', message(KIND.SEALED, counted(17, () => 0))],
    ['a promise nobody made', message(KIND.REVEAL, counted(81, () => 4))],
    ['half a message', message(KIND.OPEN, counted(5, () => 0))],
    ['more than there can be', message(KIND.PAIR, counted(MAX_MESSAGE_BYTES, () => 0))],
  ])('hangs up on %s', async (_, said) => {
    expect(await television().receiver.receive('a', said)).toEqual({ answer: new Uint8Array([KIND.BYE]), isOver: true })
  })

  it('leaves out what a newer phone may say', async () => {
    const { phone, done, over } = await connected()
    await phone.press(1, 14, 0)
    await phone.press(1, 0, 9)
    await phone.press(7, 1, 1)
    await phone.press(1, 4, 0)
    expect(done).toEqual(['ok down'])
    expect(over).toEqual([])
  })

  it('forgets a phone, which is told so', async () => {
    const tv = await connected()
    await tv.phone.press(1, 1, 0)
    const [known] = tv.phones.splice(0) as [KnownPhone]
    expect(tv.receiver.forget(known)).toEqual([{ link: 'Pixel', message: new Uint8Array([KIND.BYE]) }])
    expect(tv.done).toEqual(['down down', 'down up'])
    expect(tv.state().connected).toEqual([])
    expect(await tv.phone.open()).toBeNull()
  })

  it('cuts a name between letters', () => {
    expect(new TextDecoder().decode(fitting('غرفة 😀😀', 14))).toBe('غرفة 😀')
    expect(new TextDecoder().decode(fitting('غرفة 😀😀', 12))).toBe('غرفة ')
  })
})
