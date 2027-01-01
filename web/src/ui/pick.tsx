/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren } from 'preact'
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { PickCard, PickFrom, PickReason } from '../core/library'
import type { Category, TitleMetadata } from '../core/model'
import { UNGROUPED } from '../core/model'
import { cleanedForDisplay, releaseYearIn } from '../core/titles'
import { Artwork, useAmbientSink } from './artwork'
import { BackButton } from './back'
import type { Deck } from './deck'
import { isSameDeck, PICKS_WANTED, QUIBLO, useDeck } from './deck'
import { DetailButton, runtimeLabel } from './details'
import { useLibrary, useRemote } from './hooks'
import type { IconName } from './icons'
import { Icon } from './icons'
import type { Section } from './lists'
import { Column } from './lists'
import type { PickKind } from './navigation'
import { useNavigation } from './navigation'
import { Strip } from './pages'
import { Chip, FocusRow, Message, Spinner } from './parts'
import { useMetadata } from './poster'
import { currentLayer, focus, focusFirst, wasHeld } from './remote'
import { t } from './strings'

/**
 * Pick for me with a remote: right is yes, left is not now (FEAT-055). `TvPickScreen.kt` and the files beside it.
 *
 * The card keeps the remote for as long as there are cards, so a viewer answers without looking for a button, and the
 * line at the foot says what each key does.
 */
export function PickScreen({ of }: { of: PickKind }) {
  const library = useLibrary()
  const navigation = useNavigation()
  const ambient = useAmbientSink()
  const deck = useDeck(of)
  const stage = deck.tonight ? 'tonight' : deck.wanted.length >= PICKS_WANTED ? 'three' : 'deck'
  const [isListOpen, setListOpen] = useState(false)
  /** What the remote goes to once the list of categories has gone from under it. */
  const landing = useRef<string | null>(null)
  const closeList = (landOn: string) => {
    landing.current = landOn
    setListOpen(false)
  }

  const shown = deck.tonight ?? deck.cards[0] ?? null
  const metadata = useMetadata(shown?.channel ?? null, 0)
  const artwork = shown && (shown.channel.logoUrl || metadata?.posterUrl || null)
  useEffect(() => ambient({ kind: 'artwork', url: artwork }), [artwork])

  const page = useRemote<HTMLDivElement>((key) => {
    if (key !== 'back') return false
    if (isListOpen) closeList(ALL)
    else if (stage === 'tonight') deck.choose(null)
    else if (stage === 'three') deck.undo()
    else navigation.pop()
    return true
  })
  // Whatever had the remote goes at each new hand, and the next thing to press takes it. Not off the chips: whoever is
  // choosing what to draw from is not done choosing because the first answer to it has arrived.
  useLayoutEffect(() => {
    const element = page.current
    if (!element || !currentLayer().contains(element)) return
    const wanted = landing.current && element.querySelector<HTMLElement>(landing.current)
    landing.current = null
    if (wanted) focus(wanted)
    else if (!element.contains(document.activeElement)) focusFirst(element)
  })

  const play = ({ channel }: PickCard) => {
    // The page it was chosen on said what a film's page says, and its button was Play, so a film plays, from where it
    // was left. A series has no one thing to play.
    if (channel.kind === 'SERIES') return navigation.push({ kind: 'series', channel, origin: 'ROW' })
    const startAt = library.history.resumePosition(channel.sourceId, channel.key)
    navigation.push({ kind: 'playing', request: { channel, startAt, origin: 'ROW' } })
  }
  return (
    <div ref={page} class="page pick">
      {deck.tonight ? <Tonight key="tonight" card={deck.tonight} onPlay={play} onKeepLooking={() => deck.choose(null)} />
        : stage === 'three' ? <Three key="three" deck={deck} />
          : (
            <div key="deck" class="pick-deck">
              <Sources deck={deck} onOpenList={() => setListOpen(true)} />
              <Table deck={deck} />
            </div>
          )}
      {isListOpen && stage === 'deck' && (
        <CategoryPanel
          deck={deck} onClose={() => closeList(ALL)}
          onChoose={(title) => {
            deck.drawFrom({ deck: 'CATEGORY', title })
            // Not the card: it belongs to the hand being cleared away, and the next one is not dealt yet.
            closeList(CHOSEN)
          }}
        />
      )}
      <BackButton />
    </div>
  )
}

const CHOSEN = '.pick-sources [data-current]'
const ALL = '.pick-sources .all'

// --- What to draw from -----------------------------------------------------------------------------------------

function categoryLabel(title: string, categories: readonly Category[]): string {
  // By what this viewer calls it, which is not what the deck is keyed by.
  return title === UNGROUPED ? t('browse_category_ungrouped') : categories.find((it) => it.title === title)?.displayTitle ?? title
}

function deckLabel(from: PickFrom, categories: readonly Category[]): string {
  return from.deck === 'CATEGORY' ? categoryLabel(from.title, categories)
    : t(from.deck === 'QUIBLO' ? 'pick_from_quiblo' : 'pick_from_anything')
}

/** Films or series, and out of what: two lines above the card. */
function Sources({ deck, onOpenList }: { deck: Deck; onOpenList: () => void }) {
  const { kind, from, categories } = deck
  return (
    <div class="pick-head">
      <div class="pick-kinds" data-group>
        <h1>{t('pick_title')}</h1>
        {(['VOD', 'SERIES'] as const).map((it) => (
          <Chip
            key={it} label={t(it === 'VOD' ? 'media_kind_movies' : 'media_kind_series')} selected={it === kind}
            onPress={() => { if (it !== kind) deck.show(it) }}
          />
        ))}
      </div>
      <div class="pick-sources" data-group>
        <Strip>
          {deck.shortcuts.map((it) => (
            <Chip
              key={it.deck === 'CATEGORY' ? `c-${it.title}` : it.deck} label={deckLabel(it, categories)}
              selected={isSameDeck(it, from)} onPress={() => deck.drawFrom(it)}
            />
          ))}
          {categories.length > 0 && <Chip key="all" class="all" label={t('pick_all_categories')} selected={false} onPress={onOpenList} />}
        </Strip>
      </div>
    </div>
  )
}

const CATEGORY_ROW = 58

/** Every category, down the left of the screen, over a deck that waits. A layer: the remote cannot leave it. */
function CategoryPanel({ deck, onChoose, onClose }: { deck: Deck; onChoose: (title: string) => void; onClose: () => void }) {
  const { categories, from } = deck
  const [opening] = useState(() => (from.deck === 'CATEGORY' ? from.title : categories[0]?.title ?? null))
  const sections = useMemo<Section[]>(() => categories.map(({ title }) => ({
    key: title,
    height: CATEGORY_ROW,
    render: () => <FocusRow onPress={() => onChoose(title)}><span dir="auto">{categoryLabel(title, categories)}</span></FocusRow>,
  })), [categories.length])
  return (
    <div class="pick-panel" data-layer role="dialog" aria-label={t('pick_categories')} onClick={onClose}>
      <div onClick={(event) => event.stopPropagation()}>
        <h2>{t('pick_categories')}</h2>
        <Column sections={sections} landOn={opening} />
      </div>
    </div>
  )
}

// --- The cards ------------------------------------------------------------------------------------------------

/** As long as a card takes to go (`PickStack.kt`). `.pick-card` in the stylesheet has the same. */
const FLIGHT_MILLIS = 240
/** The card, the two seen behind it, and the one that will be, whose picture is there by then. */
const IN_SIGHT = 4

/** What is under the chips: the cards, or what there is to say when there are none. */
function Table({ deck }: { deck: Deck }) {
  const library = useLibrary()
  const [top] = deck.cards
  if (!library.sources.active()) return <div key="none" class="pick-table" data-f data-first tabIndex={-1}><Message>{t('tv_no_source')}</Message></div>
  if (top) return <Cards key="cards" deck={deck} top={top} />
  return deck.isDealing
    ? <div key="dealing" class="pick-table" data-f data-first tabIndex={-1}><Spinner /></div>
    : <NothingLeft key="over" deck={deck} />
}

/** The words on the left, the card, and the three places on the right, with the keys under them all. */
function Cards({ deck, top }: { deck: Deck; top: PickCard }) {
  const { cards, wanted, hasRefusals } = deck
  const [leaving, setLeaving] = useState<{ card: PickCard; isWanted: boolean } | null>(null)
  const isLeaving = leaving !== null && leaving.card === top
  // The answer is given once the card has gone, and the next one is already where it was.
  useEffect(() => {
    if (!leaving) return
    const timer = setTimeout(() => {
      setLeaving(null)
      deck.answer(leaving.card, leaving.isWanted)
    }, FLIGHT_MILLIS)
    return () => clearTimeout(timer)
  }, [leaving])

  const say = (isWanted: boolean) => { if (!leaving) setLeaving({ card: top, isWanted }) }
  const watch = () => { if (!leaving) deck.choose(top) }
  const canUndo = wanted.length > 0 || hasRefusals
  const undo = () => { if (canUndo && !leaving) deck.undo() }
  const choose = () => {
    const chosen = document.querySelector<HTMLElement>(CHOSEN)
    if (chosen) focus(chosen)
  }
  const acts = { left: () => say(false), right: () => say(true), down: undo, up: choose } as const
  const place = useRemote<HTMLDivElement>((key) => {
    if (key !== 'left' && key !== 'right' && key !== 'down' && key !== 'up') return false
    // A held key is one answer. It repeats sixteen times a second, and that is a hand gone before anybody lets go.
    if (!wasHeld()) acts[key]()
    return true
  })

  return (
    <div class="pick-table">
      <div class="pick-row">
        <div class="pick-words"><About card={top} categories={deck.categories} /></div>
        <div
          ref={place} data-f data-first tabIndex={-1} class="pick-hand" role="button"
          aria-label={cleanedForDisplay(top.channel.name)} onClick={watch}
        >
          {cards.slice(0, IN_SIGHT).map((card, depth) => {
            // What is behind comes forward as the one in front goes.
            const at = isLeaving ? depth - 1 : depth
            const look = at < 0 ? (leaving?.isWanted ? 'yes' : 'no') : `behind-${at}`
            return (
              <div key={card.channel.id} class={`pick-card ${look}`} style={{ zIndex: IN_SIGHT - depth }}>
                <Cover card={card} /><i />
                {at < 0 && <b>{t(leaving?.isWanted ? 'pick_yes' : 'pick_no')}</b>}
              </div>
            )
          })}
        </div>
        <div class="pick-places">
          {Array.from({ length: PICKS_WANTED }, (_, i) => {
            const card = wanted[i]
            return <div key={i}>{card && <Cover key={card.channel.id} card={card} />}</div>
          })}
          <p>{t('pick_count', wanted.length, PICKS_WANTED)}</p>
        </div>
      </div>
      <div class="pick-keys">
        <KeyHint icon="arrowLeft" label={t('pick_no')} onPress={acts.left} />
        <KeyHint icon="arrowRight" label={t('pick_yes')} onPress={acts.right} />
        <KeyHint label={t('pick_watch_now')} onPress={watch} />
        <KeyHint icon="arrowDown" label={t('pick_undo')} onPress={undo} isOff={!canUndo} />
        <KeyHint icon="arrowUp" label={t('tv_pick_categories')} onPress={choose} />
      </div>
    </div>
  )
}

/** What a key does. Words and not buttons: nothing here takes the remote, which is the card's. A mouse can press them. */
function KeyHint({ icon, label, onPress, isOff = false }: { icon?: IconName; label: string; onPress: () => void; isOff?: boolean }) {
  return (
    <span class={isOff ? 'off' : ''} onClick={onPress}>
      <i>{icon ? <Icon name={icon} /> : t('tv_pick_ok')}</i>{label}
    </span>
  )
}

/** The provider's own first, as everywhere. */
function Cover({ card: { channel } }: { card: PickCard }) {
  const metadata = useMetadata(channel)
  return <Artwork urls={[channel.logoUrl, metadata?.posterUrl]} />
}

function reasonLabel(reason: PickReason, categories: readonly Category[]): string {
  switch (reason.why) {
    case 'BECAUSE_OF': return t('tv_because_you_watched', reason.title)
    case 'POPULAR': return t('pick_reason_popular')
    case 'DIFFERENT': return t('pick_reason_different')
    case 'AT_RANDOM': return t('pick_reason_random')
    case 'FROM_CATEGORY': return t('pick_reason_category', categoryLabel(reason.title, categories))
  }
}

/** Why this one, what it is, and what it is about. */
function About({ card, categories }: { card: PickCard; categories: readonly Category[] }) {
  return (
    <>
      {/* The one card that is not there because of them says so in the accent, or it reads as a mistake. */}
      <p class={`reason ${card.reason.why === 'DIFFERENT' ? 'different' : ''}`} dir="auto">{reasonLabel(card.reason, categories)}</p>
      <PickFacts card={card} />
    </>
  )
}

/** The title, the score and the facts, and as much of the plot as there is room for. */
function PickFacts({ card: { channel } }: { card: PickCard }) {
  const metadata = useMetadata(channel, 0)
  const facts = factsLine(channel.name, metadata)
  return (
    <>
      <h1 dir="auto">{cleanedForDisplay(channel.name)}</h1>
      <p class="pick-facts">
        {metadata?.rating ? <b><Icon name="star" size={16} />{t('tv_pick_rating', metadata.rating)}</b> : null}
        <span>{facts}</span>
      </p>
      {metadata?.overview && <p class="plot" dir="auto">{metadata.overview}</p>}
    </>
  )
}

/** The year, what sort of thing it is, and how long: whatever of it is known, on one line (`PickWords.kt`). */
function factsLine(name: string, metadata: TitleMetadata | null): string {
  return [
    (releaseYearIn(name) ?? metadata?.releaseYear)?.toString(),
    metadata?.genres.slice(0, 2).join(', '),
    runtimeLabel((metadata?.runtimeMinutes ?? 0) * 60),
  ].filter(Boolean).join(' • ')
}

// --- After the cards -----------------------------------------------------------------------------------------

const TURNS = 2
const STEP_MILLIS = 130
/** How long the light stays where it stopped. */
const REST_MILLIS = 420

/** Three yeses, and one of them to choose. */
function Three({ deck }: { deck: Deck }) {
  const { wanted } = deck
  const [light, setLight] = useState<{ step: number; winner: number } | null>(null)
  const lit = light && light.step % wanted.length
  // Chosen before the light moves. What it does is say that somebody chose, which a page opening by itself does not.
  useEffect(() => {
    if (!light) return
    const isLast = light.step === TURNS * wanted.length + light.winner
    const timer = setTimeout(
      () => (isLast ? deck.choose(wanted[light.winner] ?? null) : setLight({ ...light, step: light.step + 1 })),
      isLast ? STEP_MILLIS + REST_MILLIS : STEP_MILLIS,
    )
    return () => clearTimeout(timer)
  }, [light])
  const unlessChoosing = (act: () => void) => () => { if (!light) act() }
  return (
    <div class="pick-page">
      <h1>{t('pick_three_title')}</h1>
      <p>{t('pick_three_body_remote')}</p>
      <div class={`pick-choices ${light ? 'choosing' : ''}`}>
        {wanted.map((card, i) => (
          <div
            key={card.channel.id} data-f tabIndex={-1} role="button" class={`pick-choice ${i === lit ? 'lit' : ''}`}
            onClick={unlessChoosing(() => deck.choose(card))}
          >
            <div><Cover card={card} /></div>
            <p dir="auto">{cleanedForDisplay(card.channel.name)}</p>
          </div>
        ))}
      </div>
      <Buttons>
        <DetailButton
          label={t('pick_let_quiblo_choose')} primary first
          onPress={unlessChoosing(() => setLight({ step: 0, winner: Math.floor(Math.random() * wanted.length) }))}
        />
        <DetailButton label={t('pick_start_over')} onPress={unlessChoosing(deck.startOver)} />
      </Buttons>
    </div>
  )
}

const Buttons = ({ children }: { children: ComponentChildren }) => <div class="detail-buttons">{children}</div>

/** The one. */
function Tonight({ card, onPlay, onKeepLooking }: { card: PickCard; onPlay: (card: PickCard) => void; onKeepLooking: () => void }) {
  return (
    <div class="pick-tonight">
      <div class="cover"><Cover card={card} /></div>
      <div class="pick-words">
        <p class="tonight">{t('pick_tonight')}</p>
        <PickFacts card={card} />
        <Buttons>
          <DetailButton
            label={t(card.channel.kind === 'SERIES' ? 'pick_see_episodes' : 'pick_play')} primary first onPress={() => onPlay(card)}
          />
          <DetailButton label={t('pick_keep_looking')} onPress={onKeepLooking} />
        </Buttons>
      </div>
    </div>
  )
}

/** Everything has been answered: says which of two things that means, and what to do about it. */
function NothingLeft({ deck }: { deck: Deck }) {
  const { hasRefusals } = deck
  const canSuggest = deck.from.deck !== 'QUIBLO'
  const isStuck = !canSuggest && !hasRefusals
  return (
    <div class="pick-page" {...(isStuck && { 'data-f': true, 'data-first': true, tabIndex: -1 })}>
      <h1>{t(hasRefusals ? 'pick_empty_title' : 'pick_empty_new_title')}</h1>
      <p>{t(hasRefusals ? 'pick_empty_body' : 'pick_empty_new_body')}</p>
      <Buttons>
        {canSuggest && <DetailButton label={t('pick_let_quiblo_suggest')} primary first onPress={() => deck.drawFrom(QUIBLO)} />}
        {hasRefusals && <DetailButton label={t('pick_show_again')} first={!canSuggest} onPress={deck.showAgain} />}
      </Buttons>
    </div>
  )
}
