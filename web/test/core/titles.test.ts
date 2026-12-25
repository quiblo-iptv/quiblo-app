/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { describe, expect, it } from 'vitest'
import type { Channel, TitleScript } from '../../src/core/model'
import { cleanedForDisplay, firstStrongDirection, releaseYearIn } from '../../src/core/titles'
import { cleanedForSearch, suggestionKey, titleIdentity } from '../../src/core/titles/identity'
import { scriptMask, scriptsMask } from '../../src/core/titles/scripts'
import { labelVersions } from '../../src/core/titles/versions'

/** Ported from `TitleIdentityTest.kt`, `ReleaseYearTest.kt`, `TitleScriptTest.kt`, `TextDirectionTest.kt` and `TitleVersionLabelTest.kt`. */
const isHidden = (title: string, ...scripts: TitleScript[]) => (scriptMask(title) & scriptsMask(scripts)) !== 0

describe('the identity of a title', () => {
  it('tells two films of one name apart by their year, which the search string cannot', () => {
    expect(titleIdentity('Dune (1984)')).not.toEqual(titleIdentity('Dune (2021)'))
    expect(titleIdentity('Dune')).not.toEqual(titleIdentity('Dune (2021)'))
    expect(titleIdentity('Dune').year).toBeNull()
    expect(cleanedForSearch('Dune (1984)')).toBe(cleanedForSearch('Dune (2021)'))
  })

  it('is one for one film at four qualities', () => {
    const names = ['Interstellar (2014) [AR]', 'Interstellar 2014 1080p', 'INTERSTELLAR - 2014 - 4K', '|EN| Interstellar 2014 WEB-DL x265']
    for (const name of names) expect(titleIdentity(name), name).toEqual({ searchTitle: 'interstellar', year: 2014 })
    expect(titleIdentity('interstellar   2014')).toEqual(titleIdentity('INTERSTELLAR (2014)'))
    expect(titleIdentity('Spider-Man')).toEqual(titleIdentity('Spider Man'))
  })

  it.each([
    ['The Office US', 'The Office UK'], ['Rambo 2', 'Rambo II'], ['Batman', 'Batman Begins'],
    ['BAD BOYS', 'THE BOYS'], ['BBC News', 'CNN News'], ['MAD MONEY', 'BIG MONEY'], ['WWE Raw', 'Raw'],
    ['NO ESCAPE', 'ESCAPE'], ['Blade Runner', 'Blade Runner 2049'],
  ])('keeps %s and %s apart', (one, other) => {
    expect(titleIdentity(one)).not.toEqual(titleIdentity(other))
  })

  it.each([
    ['2012', '2012', null], ['1917 (2019)', '1917', 2019], ['Movie 1080p', 'movie', null],
    ['Blade Runner 2049 (2017)', 'blade runner 2049', 2017], ['300 مترجم', '300', null], ['1917 (مترجم) 4K', '1917', null],
    ['|AR| [1080p] HD', '', null], ['مسلسل الاختيار', '', null],
  ])('reads %s', (name, searchTitle, year) => {
    expect(titleIdentity(name)).toEqual({ searchTitle, year })
  })

  it.each(['AR Heat', 'AR - HEAT', 'ENG: Heat', '|VIP| Heat', 'IT Heat', 'EN|HEAT', '[FR] Heat'])(
    'leaves out the language in %s', (name) => {
      expect(titleIdentity(name).searchTitle).toBe('heat')
    },
  )

  it.each(['مسلسل الاختيار 2', 'الاختيار 3 (2022) HD', '|AR| الاختيار S02', 'الاختيار Season 2', 'الاختيار 2 AR', 'Мажор 4'])(
    'does not know %s by its number', (name) => {
      expect(titleIdentity(name).searchTitle).toBe('')
    },
  )

  it('still tells two titles in another script apart for an opinion (BUG-081)', () => {
    expect(suggestionKey('مسلسل الاختيار')).not.toBe(suggestionKey('مسلسل آخر'))
    expect(suggestionKey('Heat (1995) 4K')).toBe(suggestionKey('HEAT 1995'))
  })
})

describe('a release year', () => {
  it.each([
    ['2021-10-22', 2021], ['2021', 2021], ['22/10/2021', 2021], ['October 22, 2021', 2021], ['1999-03-31 1080p', 1999],
    ['1080p 1999', 1999], [null, null], ['', null], ['   ', null], ['0000-00-00', null], ['N/A', null], ['1080p', null],
    ['2160', null], ['12021', null],
  ])('in %s is %s', (value, year) => {
    expect(releaseYearIn(value)).toBe(year)
  })
})

describe('the scripts of a title', () => {
  it.each<[TitleScript, string]>([
    ['Latin', 'One Piece'], ['Arabic', 'قطعة واحدة'], ['Arabic', 'نام فیلم'], ['Hebrew', 'שם הסרט'],
    ['Cyrillic', 'Приключения'], ['Greek', 'Οδύσσεια'], ['Han', '三国演义'], ['Kana', 'ワンピース'],
    ['Hangul', '오징어 게임'], ['Devanagari', 'रामायण'], ['Thai', 'ตำนาน'],
  ])('are %s for %s', (script, title) => {
    expect(scriptMask(title)).toBe(scriptsMask([script]))
  })

  it('are all of them, and any one that is hidden hides the title', () => {
    expect(scriptMask('Dune 2 مترجم')).toBe(scriptsMask(['Latin', 'Arabic']))
    for (const title of ['Dune 2 مترجم', '4K | مسلسلات', 'AR | مسلسل الاختيار', 'Dune 2024 [مترجم', '🎬 مسلسل']) {
      expect(isHidden(title, 'Arabic'), title).toBe(true)
    }
    expect(isHidden('مسلسل الاختيار HD', 'Latin')).toBe(true)
    expect(isHidden('مسلسل الاختيار', 'Latin')).toBe(false)
    expect(isHidden('قطعة واحدة')).toBe(false)
  })

  it.each(['Oppenheimer [عربي]', 'Dune 2024 (مترجم)', 'Dune 2024 {مترجم}', 'Dune 2024 (مترجم) [عربي]'])(
    'leave out the tag behind %s', (title) => {
      expect(isHidden(title, 'Arabic')).toBe(false)
    },
  )

  it('are none for digits and for a script nobody can choose', () => {
    for (const title of ['2026', '01 · 04 — 1080', '', 'Հայկական']) expect(scriptMask(title), title).toBe(0)
  })
})

describe('the name on a tile', () => {
  it.each([
    ['Dune 2024 (مترجم)', 'Dune'], ['The Matrix (1999) 4K UHD', 'The Matrix'], ['Interstellar [BluRay] مترجم', 'Interstellar'],
    ['Oppenheimer (2023) {4K} [sub]', 'Oppenheimer'], ['Film Name 1080p HEVC', 'Film Name'],
    ['Arabic Title مدبلج', 'Arabic Title'], ['EN Movie [4K]', 'Movie'], ['1917 (2019) 4K', '1917'], ['2012', '2012'],
    ['Cam (2018)', 'Cam'], ['Blade Runner 2049 (2017) HD', 'Blade Runner 2049'], ['Blade Runner 2049', 'Blade Runner 2049'],
    ['2001: A Space Odyssey 1968', '2001: A Space Odyssey'], ['Wonder Woman 1984 (2020)', 'Wonder Woman 1984'],
    ['FR Retour en force', 'Retour en force'], ['(2019)', '(2019)'],
    // What parted the decoration from the title goes with it.
    ['EN | The Matrix (1999)', 'The Matrix'], ['|AR| The Matrix 1999', 'The Matrix'], ['|AR|The Matrix', 'The Matrix'],
    ['4K | EN - The Matrix', 'The Matrix'], ['EN: The Matrix', 'The Matrix'], ['The Matrix - 1080p', 'The Matrix'],
    ['The Matrix | HD | AR', 'The Matrix'], ['The Matrix WEB-DL', 'The Matrix'], ['AR | مسلسل الاختيار', 'مسلسل الاختيار'],
    // And not where it is the title's own.
    ['-30- (1959)', '-30-'], ['EN | Alien: Romulus', 'Alien: Romulus'], ['DE | Dark', 'DE | Dark'], ['|', '|'],
    ['|DE| Dark (2017)', '|DE| Dark'], ['Dark |DE|', 'Dark |DE|'],
    ['Mission: Impossible - Fallout 2018', 'Mission: Impossible - Fallout'],
  ])('for %s is %s', (name, shown) => {
    expect(cleanedForDisplay(name)).toBe(shown)
  })
})

describe('the direction of a text', () => {
  it.each([
    ['One Piece', 'ltr'], ['قطعة واحدة', 'rtl'], ['שם הסרט', 'rtl'], ['Dune 2 مترجم', 'ltr'], ['الحلقة 4 HD', 'rtl'],
    ['4 | مسلسلات', 'rtl'], ['4 | Series', 'ltr'], ['🎬 مسلسل', 'rtl'], ['2026', null], ['', null],
    ['\u2067مترجم\u2069 Dune', 'ltr'], ['\u2066مترجم', null],
  ])('of %s is %s', (text, direction) => {
    expect(firstStrongDirection(text)).toBe(direction)
  })
})

describe('what tells two copies apart', () => {
  const labels = (...names: string[]) => labelVersions(names.map((name) => ({ name }) as Channel)).map((it) => it.label)

  it('is what their names do not share', () => {
    expect(labels('Dune (2021) SD', 'Dune (2021) FHD', 'Dune (2021) 4K MULTI-SUB')).toEqual(['SD', 'FHD', '4K MULTI-SUB'])
    expect(labels('Heat (1995) - HD', 'Heat (1995) - [4K]')).toEqual(['HD', '4K'])
    expect(labels('Dune (2021)', 'Dune (2021)')).toEqual(['Dune (2021)', 'Dune (2021)'])
    expect(labels('AR| Dune 2021', 'EN| Dune 2021')).toEqual(['AR| Dune 2021', 'EN| Dune 2021'])
  })

  it('has no half of a bracket in it', () => {
    expect(labels('Avatar 2009', 'Avatar (2009) HD')).toEqual(['2009', '2009 HD'])
    expect(labels('Dune (2021) HD', 'Dune (2021) 4K (HDR) DUAL')).toEqual(['HD', '4K (HDR) DUAL'])
  })
})
