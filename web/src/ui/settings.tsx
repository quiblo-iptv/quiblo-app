/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren } from 'preact'
import { useLayoutEffect, useMemo, useRef, useState } from 'preact/hooks'
import type { AppTab, BufferMode, Category, MediaKind, Settings, TitleScript } from '../core/model'
import { UNGROUPED } from '../core/model'
import { useLibrary, usePlatform, useRemote, useTopics } from './hooks'
import type { IconName } from './icons'
import { Icon } from './icons'
import { DESKTOP_LICENCES, LICENCES } from './licences'
import type { Section } from './lists'
import { Column, Scroller } from './lists'
import { useNavigation } from './navigation'
import { Page } from './pages'
import { Chip, TextField } from './parts'
import { usePhoneIsRemote } from './phone'
import { EditProfile } from './profiles'
import { focus, focusFirst } from './remote'
import type { StringId } from './strings'
import { t } from './strings'
import { TMDB_API_KEY_URL, TmdbKeyRow, useKeyCheck } from './tmdb-key'
import { rem } from './units'
import type { UpdateCheck } from './update'
import { checkForUpdate, RELEASES_PAGE, versionNumber } from './update'

/**
 * Settings, on a remote: `TvSettingsScreen.kt`. One half belongs to whoever is watching and the other to the app.
 *
 * Not here, because these machines cannot do it or the core does not offer it: matching the frame rate, backup files,
 * installing an update, the scan of the whole catalogue and the playback log.
 */
export function SettingsScreen() {
  const navigation = useNavigation()
  const [half, setHalf] = useState<'profile' | 'app'>('profile')
  return (
    <Page onBack={() => navigation.pop()} branch="settings">
      <Scroller>
        <h1 class="heading">{t('tv_settings')}</h1>
        <div class="chips halves">
          <Chip first label={t('tv_settings_section_profile')} selected={half === 'profile'} onPress={() => setHalf('profile')} />
          <Chip label={t('tv_settings_section_app')} selected={half === 'app'} onPress={() => setHalf('app')} />
        </div>
        {half === 'profile' ? <ProfileHalf /> : <AppHalf />}
      </Scroller>
    </Page>
  )
}

// --- What a person chooses -------------------------------------------------------------------------------------

const seconds = (value: number) => (value ? t('tv_settings_seconds', value) : t('tv_settings_off'))
const onOff = [false, true]
const offOnLabel = (on: boolean) => t(on ? 'tv_settings_on' : 'tv_settings_off')
const MBPS = 1_000_000

const tabs: readonly (readonly [AppTab, StringId])[] = [
  ['LIVE', 'tv_tab_live'], ['MOVIES', 'tv_tab_movies'], ['SERIES', 'tv_tab_series'], ['FAVOURITES', 'tv_tab_favourites'],
]
const buffers: Record<BufferMode, StringId> = {
  LOW: 'tv_settings_buffer_low', BALANCED: 'tv_settings_buffer_balanced', HIGH: 'tv_settings_buffer_high',
}
const scripts: readonly (readonly [TitleScript, StringId])[] = [
  ['Latin', 'tv_settings_script_latin'], ['Arabic', 'tv_settings_script_arabic'], ['Hebrew', 'tv_settings_script_hebrew'],
  ['Cyrillic', 'tv_settings_script_cyrillic'], ['Greek', 'tv_settings_script_greek'], ['Han', 'tv_settings_script_han'],
  ['Kana', 'tv_settings_script_kana'], ['Hangul', 'tv_settings_script_hangul'],
  ['Devanagari', 'tv_settings_script_devanagari'], ['Thai', 'tv_settings_script_thai'],
]
const kinds: Record<MediaKind, StringId> = { LIVE: 'tv_tab_live', VOD: 'tv_tab_movies', SERIES: 'tv_tab_series' }

function ProfileHalf() {
  const library = useLibrary()
  useTopics('settings', 'profiles')
  const [kind, setKind] = useState<MediaKind>('LIVE')
  const settings = library.settings.current()
  const change = <K extends keyof Settings>(key: K) => (value: Settings[K]) => void library.settings.set(key, value)
  const { hiddenTabs, hiddenScripts } = settings
  return (
    <>
      <Heading id="tv_settings_profile" />
      <ActionRow
        label={library.profiles.active()?.name ?? t('tv_profile_guest')} detail={t('tv_settings_profile_detail')}
        action={t('tv_settings_profile_switch')} onPress={() => void library.profiles.signOut()}
      />
      <ManageProfiles />

      <Heading id="tv_settings_tabs" />
      <Note>{t('web_settings_tabs_detail')}</Note>
      {/* What is on and not what is hidden. The last one left cannot be switched off: the store refuses it. */}
      <div class="chips tab-chips">
        {tabs.map(([tab, label]) => (
          <Chip
            key={tab} label={t(label)} selected={!hiddenTabs.includes(tab)}
            onPress={() => void library.settings.setTabHidden(tab, !hiddenTabs.includes(tab))}
          />
        ))}
      </div>

      <Heading id="tv_settings_playback" />
      <OptionRow
        label={t('tv_settings_seek_interval')} options={[5, 10, 15, 30] as const} selected={settings.seekSeconds}
        labelOf={seconds} onSelect={change('seekSeconds')}
      />
      <OptionRow
        label={t('tv_settings_auto_next')} detail={t('tv_settings_auto_next_detail')} options={[0, 3, 5, 10, 15] as const}
        selected={settings.autoNextSeconds} labelOf={seconds} onSelect={change('autoNextSeconds')}
      />
      <OptionRow
        label={t('tv_settings_buffer')} options={['LOW', 'BALANCED', 'HIGH'] as const} selected={settings.bufferMode}
        labelOf={(it) => t(buffers[it])} onSelect={change('bufferMode')}
      />
      <OptionRow
        label={t('tv_settings_ambient')} detail={t('tv_settings_ambient_detail')} options={[true, false]}
        selected={settings.ambientPlayer} labelOf={offOnLabel} onSelect={change('ambientPlayer')}
      />
      <OptionRow
        label={t('tv_settings_bitrate')} options={[null, 8 * MBPS, 4 * MBPS, 2 * MBPS]} selected={settings.maxBitrate}
        labelOf={(it) => (it === null ? t('tv_settings_unlimited') : t('tv_settings_mbps', it / MBPS))}
        onSelect={change('maxBitrate')}
      />

      <Heading id="tv_settings_scripts" />
      <Setting label={t('tv_settings_scripts')} detail={t('tv_settings_scripts_description')}>
        <div class="chips">
          {scripts.map(([script, label]) => {
            const isHidden = hiddenScripts.includes(script)
            return (
              <Chip
                key={script} label={t(label)} selected={isHidden}
                onPress={() => change('hiddenScripts')(isHidden ? hiddenScripts.filter((it) => it !== script) : [...hiddenScripts, script])}
              />
            )
          })}
        </div>
      </Setting>
      {hiddenScripts.length > 0 && (
        <ActionRow
          label={t('tv_settings_scripts_show_all')} detail={t('tv_settings_scripts_hidden_count', hiddenScripts.length)}
          action={t('tv_settings_scripts_show_all_action')} onPress={() => change('hiddenScripts')([])}
        />
      )}

      <Heading id="tv_settings_search" />
      <OptionRow
        label={t('tv_settings_search_live')} detail={t('tv_settings_search_live_detail')} options={onOff}
        selected={settings.showLiveInSearch} labelOf={offOnLabel} onSelect={change('showLiveInSearch')}
      />
      <OptionRow
        label={t('tv_settings_merge_titles')} detail={t('tv_settings_merge_titles_detail')} options={onOff}
        selected={settings.mergeDuplicateTitles} labelOf={offOnLabel} onSelect={change('mergeDuplicateTitles')}
      />
      {/* One grid with every copy of every film in it is nobody's wish, so this waits for the one above. */}
      {settings.mergeDuplicateTitles && (
        <OptionRow
          label={t('tv_settings_merge_categories')} detail={t('tv_settings_merge_categories_detail')} options={onOff}
          selected={settings.mergeCategories} labelOf={offOnLabel} onSelect={change('mergeCategories')}
        />
      )}

      <Heading id="tv_settings_categories" />
      <Note>{t('web_settings_category_whose')}</Note>
      <OptionRow
        label={t('tv_settings_category_kind')} options={['LIVE', 'VOD', 'SERIES'] as const} selected={kind}
        labelOf={(it) => t(kinds[it])} onSelect={setKind}
      />
      <CategoryBox key={kind} kind={kind} />
    </>
  )
}

/**
 * Everybody with a profile, to rename, re-face or delete: `manageProfiles`. In this list and not on a page of its own,
 * and the one being edited becomes the chooser's own editor in place. Guest is not listed: it ends by leaving.
 */
function ManageProfiles() {
  const { profiles } = useLibrary()
  const [isOpen, setOpen] = useState(false)
  const [editing, setEditing] = useState<number | null>(null)
  const last = useRef<number | null>(null)
  const ref = useRemote<HTMLDivElement>((key) => key === 'back' && editing !== null && (setEditing(null), true))
  // Back on the one that was edited, or on what opened them all when that one is gone.
  useLayoutEffect(() => {
    if (editing === null && last.current !== null && ref.current) {
      focusFirst(ref.current.querySelector<HTMLElement>(`[data-profile="${last.current}"]`) ?? ref.current)
    }
    last.current = editing
  }, [editing])
  const people = profiles.all().filter((it) => !it.isGuest)
  if (!people.length) return null
  return (
    <div ref={ref}>
      <ActionRow
        label={t('tv_settings_profiles_manage')} detail={t('tv_settings_profiles_manage_detail')}
        action={t(isOpen ? 'tv_settings_profiles_hide' : 'tv_settings_profiles_show')} onPress={() => setOpen(!isOpen)}
      />
      {isOpen && people.map((profile) => (
        <div key={profile.id} data-profile={profile.id}>
          {profile.id === editing
            ? <div class="in-the-middle editor"><EditProfile profile={profile} onDone={() => setEditing(null)} /></div>
            : (
              <ActionRow
                label={profile.name} detail={t('tv_profile_manage_hint')} action={t('tv_settings_profiles_edit')}
                onPress={() => setEditing(profile.id)}
              />
            )}
        </div>
      ))}
    </div>
  )
}

// --- What belongs to the app -----------------------------------------------------------------------------------

function AppHalf() {
  const library = useLibrary()
  const platform = usePlatform()
  const navigation = useNavigation()
  useTopics('settings')
  const check = useKeyCheck()
  const isRemote = usePhoneIsRemote()
  const [areLicencesShown, setLicencesShown] = useState(false)
  return (
    <>
      <Heading id="tv_settings_sources" />
      <ActionRow
        label={t('tv_settings_sources_label')} detail={t('tv_settings_sources_detail')}
        action={t('tv_settings_sources_manage')} onPress={() => navigation.push({ kind: 'sources' })}
      />

      <Heading id="tv_settings_remote" />
      {platform.remote && (
        <ActionRow
          label={t('tv_remote_app')} action={t('tv_remote_open')}
          detail={t(platform.remote.way === 'home' ? 'web_remote_home_detail' : 'tv_remote_app_detail')}
          onPress={() => navigation.push({ kind: 'remote-app' })}
        />
      )}
      {(platform.phone || !platform.remote) && (
        <ActionRow
          label={t('web_phone_remote')}
          detail={t(isRemote ? 'web_phone_remote_kept' : platform.phone ? 'web_phone_remote_detail' : 'web_phone_remote_bluetooth')}
          action={t('tv_remote_open')} onPress={() => navigation.push({ kind: 'phone' })}
        />
      )}

      <Heading id="tv_settings_metadata" />
      <TmdbKeyRow check={check} />
      {!platform.openOutside && <Note>{t('tv_settings_tmdb_open')}: {TMDB_API_KEY_URL}</Note>}
      <Note>{t('tv_settings_tmdb_attribution')}</Note>

      {platform.openOutside && (
        <>
          <Heading id="tv_settings_updates" />
          <OptionRow
            label={t('tv_settings_update_on_launch')} detail={t('web_settings_update_on_launch_detail')} options={onOff}
            selected={library.settings.current().checkUpdates} labelOf={offOnLabel}
            onSelect={(on) => void library.settings.set('checkUpdates', on)}
          />
        </>
      )}

      <Heading id="tv_settings_about" />
      <div class="setting">
        <div class="setting-name">
          <p>{t('tv_app_name')}</p>
          <p class="detail-line">{t('tv_settings_version_detail', platform.version.replace(/^Quiblo\//, ''))}</p>
        </div>
      </div>
      {platform.openOutside && <UpdateRow />}
      <ActionRow
        label={t('tv_settings_licenses_label')} detail={t('tv_settings_licenses_detail')}
        action={t(areLicencesShown ? 'tv_settings_licenses_hide' : 'tv_settings_licenses_show')}
        onPress={() => setLicencesShown(!areLicencesShown)}
      />
      <Note>{t('web_gpl_text')}</Note>
      {/* They can have the focus though there is nothing to press: that is how a remote brings them on the screen. */}
      {areLicencesShown && (platform.kind === 'desktop' ? [...LICENCES, ...DESKTOP_LICENCES] : LICENCES).map((it) => (
        <div key={it.name} data-f tabIndex={-1} class="read-row">
          <p>{it.name}</p>
          <p class="detail-line">{it.notes}</p>
          <p class="fine-print">{it.coordinates}<br />{it.licence}<br />{it.url}</p>
        </div>
      ))}
    </>
  )
}

/** *Check now*, under the version it checks (`TvUpdateRow.kt`). What is found is fetched in a browser. */
function UpdateRow() {
  const platform = usePlatform()
  const [answer, setAnswer] = useState<UpdateCheck | { readonly kind: 'idle' | 'checking' }>({ kind: 'idle' })
  const ask = () => {
    if (answer.kind === 'checking') return
    setAnswer({ kind: 'checking' })
    void checkForUpdate(platform).then(setAnswer)
  }
  const detail = answer.kind === 'available' ? t('tv_settings_update_available', versionNumber(answer.version))
    : answer.kind === 'checking' ? t('tv_settings_update_checking')
      : answer.kind === 'current' ? t('tv_settings_update_current')
        : answer.kind === 'failed' ? t(answer.reason === 'malformed' ? 'tv_settings_update_malformed' : 'tv_settings_update_unreachable')
          : t('tv_settings_update_idle')
  return answer.kind === 'available' ? (
    <ActionRow
      label={t('tv_settings_update_label')} detail={detail} action={t('tv_update_now')} isMarked
      onPress={() => platform.openOutside?.(RELEASES_PAGE)}
    />
  ) : (
    <ActionRow label={t('tv_settings_update_label')} detail={detail} action={t('tv_settings_update_check')} onPress={ask} />
  )
}

// --- The rows --------------------------------------------------------------------------------------------------

function Heading({ id }: { id: StringId }) {
  return <h2 class="section-heading">{t(id)}</h2>
}

/** A sentence about what is under it. It cannot be pressed, and so the remote does not stop at it. */
function Note({ children }: { children: ComponentChildren }) {
  return <p class="note">{children}</p>
}

/** A name on the left and what can be done about it on the right. */
function Setting({ label, detail, children }: { label: string; detail?: string; children: ComponentChildren }) {
  return (
    <div class="setting">
      <div class="setting-name"><p dir="auto">{label}</p>{detail && <p class="detail-line">{detail}</p>}</div>
      <div class="setting-value">{children}</div>
    </div>
  )
}

/** Every value on the screen, because seeing the others is most of how a setting is understood. */
function OptionRow<T extends string | number | boolean | null>({ label, detail, options, selected, labelOf, onSelect }: {
  label: string
  detail?: string
  options: readonly T[]
  selected: T
  labelOf: (value: T) => string
  onSelect: (value: T) => void
}) {
  return (
    <Setting label={label} detail={detail}>
      <div class="chips">
        {options.map((it) => <Chip key={String(it)} label={labelOf(it)} selected={it === selected} onPress={() => onSelect(it)} />)}
      </div>
    </Setting>
  )
}

export function ActionRow({ label, detail, action, isMarked = false, onPress }: {
  label: string
  detail: string
  action: string
  isMarked?: boolean
  onPress: () => void
}) {
  return (
    <Setting label={label} detail={detail}>
      <div class="chips"><Chip label={action} selected={isMarked} onPress={onPress} /></div>
    </Setting>
  )
}

// --- The categories -------------------------------------------------------------------------------------------

type Control = 'edit' | 'up' | 'down'

/** In dp: a row, what a rename adds to it, the line above them, the air inside the border. */
const ROW = 52
const RENAME = 66
const LEAVE = 32
const BOX = { least: 220, most: 420, air: 24 }

/**
 * The category editor: a room to enter and not a list to walk through, or everybody on the way past it would pay for
 * its two hundred rows. Back shuts it and stays; walking out of it shuts it and goes on.
 */
function CategoryBox({ kind }: { kind: MediaKind }) {
  const { catalogue } = useLibrary()
  const version = useTopics('categories', 'catalogue', 'sources')
  const categories = useMemo(() => catalogue.categories(kind, true), [catalogue, kind, version])
  const [isOpen, setOpen] = useState(false)
  const [renaming, setRenaming] = useState<string | null>(null)
  /** Where the focus belongs once what was pressed has been drawn. */
  const next = useRef<'box' | { title: string; control: Control } | null>(null)
  const box = useRemote<HTMLDivElement>((key) => {
    if (key !== 'back' || !isOpen) return false
    next.current = 'box'
    shut()
    return true
  })
  const shut = () => {
    setOpen(false)
    setRenaming(null)
  }

  // A moved row takes its button with it, and a button that is moved in the page loses the focus.
  useLayoutEffect(() => {
    const wanted = next.current
    if (!wanted || !box.current) return
    next.current = null
    if (wanted === 'box') {
      focusFirst(box.current)
      return
    }
    const row = Array.from(box.current.querySelectorAll<HTMLElement>('.category')).find((it) => it.dataset['title'] === wanted.title)
    const button = row?.querySelector<HTMLElement>(`[data-control=${wanted.control}]`)
      // At the end of the list there is no further to go, and the way back is beside it.
      ?? row?.querySelector<HTMLElement>('[data-control=up], [data-control=down]')
    if (button) focus(button)
  }, [isOpen, renaming, categories])

  if (!isOpen) {
    const hidden = categories.filter((it) => it.isHidden).length
    return (
      <div ref={box} class="category-box">
        <div
          data-f tabIndex={-1} role="button" class="category-summary"
          onClick={() => {
            if (!categories.length) return
            next.current = 'box'
            setOpen(true)
          }}
        >
          <p>{categories.length ? t('tv_settings_category_summary', categories.length, hidden) : t('tv_settings_category_empty')}</p>
          <span>{t('tv_settings_category_enter')}</span>
        </div>
      </div>
    )
  }

  const sections: Section[] = [
    { key: 'leave', height: LEAVE, render: () => <p class="category-leave">{t('tv_settings_category_leave')}</p> },
    ...categories.map((category, index) => ({
      key: `c-${category.title}`,
      height: ROW + (renaming === category.title ? RENAME : 0),
      render: () => (
        <CategoryRow
          category={category} isRenaming={renaming === category.title}
          isFirst={index === 0} isLast={index === categories.length - 1}
          onHide={() => void catalogue.hideCategory(kind, category.title, !category.isHidden)}
          onEdit={() => setRenaming(renaming === category.title ? null : category.title)}
          onMove={(by) => {
            next.current = { title: category.title, control: by < 0 ? 'up' : 'down' }
            void catalogue.moveCategory(kind, category.title, by)
          }}
          onRename={(name) => {
            next.current = { title: category.title, control: 'edit' }
            void catalogue.renameCategory(kind, category.title, name)
            setRenaming(null)
          }}
        />
      ),
    })),
  ]
  const whole = sections.reduce((sum, it) => sum + it.height, BOX.air)
  return (
    <div
      ref={box} class="category-box open" style={{ height: rem(Math.max(BOX.least, Math.min(BOX.most, whole))) }}
      onFocusOut={(event) => {
        if (event.relatedTarget instanceof Node && !event.currentTarget.contains(event.relatedTarget)) shut()
      }}
    >
      <Column sections={sections} />
    </div>
  )
}

function CategoryRow({ category, isRenaming, isFirst, isLast, onHide, onEdit, onMove, onRename }: {
  category: Category
  isRenaming: boolean
  isFirst: boolean
  isLast: boolean
  onHide: () => void
  onEdit: () => void
  onMove: (by: -1 | 1) => void
  /** Null is the provider's own name again. */
  onRename: (name: string | null) => void
}) {
  const custom = category.displayTitle === category.title ? null : category.displayTitle
  const [draft, setDraft] = useState(custom ?? '')
  const title = category.title === UNGROUPED ? t('tv_category_ungrouped') : category.title
  return (
    <div class={`category ${category.isHidden ? 'hidden' : ''}`} data-title={category.title}>
      <div class="category-line">
        <div class="setting-name"><p dir="auto">{custom ?? title}</p>{custom && <small dir="auto">{title}</small>}</div>
        <IconChip control="edit" icon="edit" label={t('tv_settings_rename_field')} isActive={isRenaming} onPress={onEdit} />
        <Chip label={t(category.isHidden ? 'tv_settings_show' : 'tv_settings_hide')} selected={category.isHidden} onPress={onHide} />
        {/* Drawn only where there is somewhere to go: from a sofa nobody sees that a button is switched off. */}
        {!isFirst && <IconChip control="up" icon="up" label={t('tv_settings_move_up')} onPress={() => onMove(-1)} />}
        {!isLast && <IconChip control="down" icon="down" label={t('tv_settings_move_down')} onPress={() => onMove(1)} />}
      </div>
      {isRenaming && (
        <div class="category-rename">
          <div><TextField last value={draft} onChange={setDraft} label={t('tv_settings_rename_field')} /></div>
          <Chip label={t('tv_settings_apply')} selected={false} onPress={() => onRename(draft.trim() || null)} />
        </div>
      )}
    </div>
  )
}

function IconChip({ control, icon, label, isActive = false, onPress }: {
  control: Control
  icon: IconName
  label: string
  isActive?: boolean
  onPress: () => void
}) {
  return (
    <div
      data-f data-control={control} tabIndex={-1} role="button" aria-label={label} onClick={onPress}
      class={`icon-chip ${isActive ? 'active' : ''}`}
    >
      <Icon name={icon} size={19} />
    </div>
  )
}
