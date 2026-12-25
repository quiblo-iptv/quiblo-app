/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { memo } from 'preact/compat'
import { useEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { Category, Channel, Programme } from '../core/model'
import { UNGROUPED } from '../core/model'
import { Artwork, useAmbientSink } from './artwork'
import { clockTime, guideTimeline, guideWindow } from './guide'
import { useClock, useLibrary, useLongPress, useRemote, useSettled, useTopics } from './hooks'
import type { Section } from './lists'
import { Column } from './lists'
import { useNavigation } from './navigation'
import { Message, useKeptFocus } from './parts'
import { focus } from './remote'
import { t } from './strings'
import { rem } from './units'

/** Live: categories on the left, channels with what is on now (`TvLiveScreen.kt`). */
export function LiveTab() {
  const library = useLibrary()
  const navigation = useNavigation()
  const ambient = useAmbientSink()
  const version = useTopics('catalogue', 'categories', 'settings', 'profiles')
  const [category, setCategory] = useState<string | null>(null)
  const [focusedIndex, setFocusedIndex] = useState(-1)
  const [guideFor, setGuideFor] = useState<Channel | null>(null)
  useEffect(() => ambient({ kind: 'none' }), [])

  const categories = useMemo(() => library.catalogue.categories('LIVE'), [version])
  const chosen = categories.some((it) => it.title === category) ? category : null
  const channels = useMemo(() => library.catalogue.browse('LIVE', chosen), [version, chosen])

  // The guide is asked for one channel at a time, where the viewer has stopped, and for the first few at once.
  useEffect(() => {
    channels.slice(0, PREFETCHED).forEach((channel) => void library.guide.refresh(channel))
  }, [channels[0]?.key])
  const settled = useSettled(focusedIndex, 450)
  useEffect(() => {
    const channel = channels[settled]
    if (channel) void library.guide.refresh(channel)
  }, [settled, channels])

  const sections = useMemo<Section[]>(() => channels.map((channel, index) => ({
    key: channel.key,
    height: 64,
    render: () => (
      <ChannelRow
        channel={channel} number={index + 1} onFocused={() => setFocusedIndex(index)} onGuide={() => setGuideFor(channel)}
        onPress={() => navigation.open(channels, index, 'ROW')}
      />
    ),
  })), [channels])

  if (!library.sources.active()) return <Message>{t('tv_no_source')}</Message>
  if (library.catalogue.isEmpty('LIVE')) return <Message>{t('tv_no_channels')}</Message>
  return (
    <div class="live">
      {categories.length > 1 && <Rail categories={categories} selected={chosen} onSelect={setCategory} />}
      <Column key={chosen ?? ''} sections={sections} class="channels" memory={`live-${chosen ?? ''}`} />
      {guideFor && <GuidePanel channel={guideFor} onDismiss={() => setGuideFor(null)} />}
    </div>
  )
}

const PREFETCHED = 10

function Rail({ categories, selected, onSelect }: {
  categories: readonly Category[]
  selected: string | null
  onSelect: (title: string | null) => void
}) {
  const sections = useMemo<Section[]>(() => {
    const total = categories.reduce((sum, it) => sum + it.itemCount, 0)
    const row = (key: string, label: string, count: number, title: string | null): Section => ({
      key,
      height: 46,
      render: () => (
        <div data-f tabIndex={-1} class={`rail-row ${selected === title ? 'selected' : ''}`} role="button"
          data-current={selected === title || undefined} onClick={() => onSelect(title)}>
          <span dir="auto">{label}</span><i>{count}</i>
        </div>
      ),
    })
    return [
      row('all', t('tv_category_all'), total, null),
      ...categories.map((it) =>
        row(`c-${it.title}`, it.displayTitle === UNGROUPED ? t('tv_category_ungrouped') : it.displayTitle, it.itemCount, it.title)),
    ]
  }, [categories, selected])
  return <div class="rail" data-group><Column sections={sections} memory="live-rail" /></div>
}

const ChannelRow = memo(function ChannelRow({ channel, number, onFocused, onPress, onGuide }: {
  channel: Channel
  number: number
  onFocused: () => void
  onPress: () => void
  onGuide: () => void
}) {
  const library = useLibrary()
  useTopics('guide')
  const now = useClock(30_000)
  const longPress = useLongPress<HTMLDivElement>(onGuide)
  const info = useRemote<HTMLDivElement>((key) => key === 'info' && (onGuide(), true))
  const programme = library.guide.nowNext(channel).find((it) => it.start <= now && now < it.end)
  return (
    <div ref={info}>
      <div ref={longPress} data-f data-long tabIndex={-1} class="channel" role="button" onClick={onPress} onFocus={onFocused}>
        <b>{number}</b>
        <div class="logo"><Artwork urls={[channel.logoUrl]} fit="contain" icon="tv" /></div>
        <span class="name" dir="auto">{channel.name}</span>
        {programme && <div class="now"><NowPlaying programme={programme} now={now} /></div>}
      </div>
    </div>
  )
})

function NowPlaying({ programme, now }: { programme: Programme; now: number }) {
  const done = Math.min(1, Math.max(0, (now - programme.start) / Math.max(1, programme.end - programme.start)))
  return <><p dir="auto">{programme.title}</p><div class="bar"><i style={{ width: `${done * 100}%` }} /></div></>
}

/** One channel's whole evening (`TvGuidePanel.kt`), opened by holding OK on it. */
export function GuidePanel({ channel, onDismiss }: { channel: Channel; onDismiss: () => void }) {
  const library = useLibrary()
  const version = useTopics('guide')
  const [now] = useState(Date.now)
  const [focusedBlock, setFocusedBlock] = useState(-1)
  const [isAsked, setAsked] = useState(false)
  const line = useRef<HTMLDivElement>(null)
  useEffect(() => { void library.guide.refresh(channel, true).then(() => setAsked(true)) }, [channel.key])
  const blocks = useMemo(() => {
    const [from, to] = guideWindow(now)
    return guideTimeline(library.guide.schedule(channel, from, to), now)
  }, [version, channel.key, now])
  const nowIndex = blocks.findIndex((it) => it.isNow)
  const opening = nowIndex >= 0 ? nowIndex : blocks.findIndex((it) => it.programme)
  const isEmpty = opening < 0

  const panel = useRemote<HTMLDivElement>((key) => {
    if (key === 'back') return onDismiss(), true
    return key === 'up' || key === 'down'
  })
  useKeptFocus(panel)
  useEffect(() => {
    const cell = line.current?.querySelector<HTMLElement>(`[data-block="${opening}"]`)
    if (cell) focus(cell)
  }, [opening])

  const shown = blocks[focusedBlock] ?? blocks[opening]
  const programme = shown?.programme ?? null
  return (
    <div ref={panel} class="guide" data-layer onClick={(event) => event.target === event.currentTarget && onDismiss()}>
      <div class="sheet" data-f={isEmpty || undefined} tabIndex={-1}>
        <p class="channel-name"><span dir="auto">{channel.name}</span>{shown?.isNow && <b>{t('tv_guide_on_now')}</b>}</p>
        {isEmpty ? (
          <p class="none">{isAsked ? t('tv_guide_none') : ''}</p>
        ) : (
          <>
            <h2 dir="auto">{programme?.title}</h2>
            <p class="time">{programme && t('tv_guide_time', clockTime(programme.start), clockTime(programme.end))}</p>
            <p class="description" dir="auto">{programme?.description}</p>
            <div
              ref={line} class="timeline"
              onFocusIn={(event) => {
                const cell = event.target as HTMLElement
                const view = event.currentTarget
                setFocusedBlock(Number(cell.dataset['block']))
                view.scrollLeft = cell.offsetLeft - view.offsetWidth * 0.2
              }}
            >
              <div>
                {blocks.map((block, index) => {
                  const width = rem(block.width * 13 * 200)
                  return block.programme ? (
                    <div key={index} data-f data-block={index} tabIndex={-1} class={`cell ${block.isNow ? 'on' : ''}`} style={{ width }}>
                      <i>{clockTime(block.programme.start)}</i><span dir="auto">{block.programme.title}</span>
                    </div>
                  ) : <div key={index} class="gap" style={{ width }} />
                })}
              </div>
            </div>
          </>
        )}
      </div>
    </div>
  )
}
