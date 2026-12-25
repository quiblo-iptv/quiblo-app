/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren } from 'preact'
import { useCallback, useEffect, useRef, useState } from 'preact/hooks'
import type { NewSource, RefreshOutcome } from '../core/library'
import type { LiveFormat, Source } from '../core/model'
import type { PhoneSetup as SetupForm } from '../platform/platform'
import { useLibrary, usePlatform, useTopics } from './hooks'
import { Scroller } from './lists'
import { useNavigation } from './navigation'
import { Glow, Page } from './pages'
import { Chip, FocusRow, TextField } from './parts'
import { PhoneSetup } from './phone'
import type { StringId } from './strings'
import { t } from './strings'

/** What the last thing asked of a source came to: `AddSourceState` in `SourcesViewModel.kt`. */
export type SourceWork =
  | { readonly kind: 'idle' }
  | { readonly kind: 'working' }
  | { readonly kind: 'added'; readonly count: number }
  | { readonly kind: 'failed' }

const IDLE: SourceWork = { kind: 'idle' }

/** Follows one piece of work at a time. An answer nobody waits for any more changes nothing on the screen. */
export function useSourceWork() {
  const [work, setWork] = useState<SourceWork>(IDLE)
  const turn = useRef(0)
  useEffect(() => () => { turn.current++ }, [])
  /** Says whether there was anything to wait for: a form that is not complete is refused at once. */
  const follow = useCallback((answer: Promise<RefreshOutcome> | null): boolean => {
    if (!answer) return false
    const mine = ++turn.current
    setWork({ kind: 'working' })
    answer.then(
      (outcome) => mine === turn.current && setWork(outcome.ok ? { kind: 'added', count: outcome.count } : { kind: 'failed' }),
      () => mine === turn.current && setWork({ kind: 'failed' }),
    )
    return true
  }, [])
  const dismiss = useCallback(() => {
    turn.current++
    setWork(IDLE)
  }, [])
  const fail = useCallback(() => {
    turn.current++
    setWork({ kind: 'failed' })
  }, [])
  return { work, follow, dismiss, fail }
}

export const sourceOf = ({ name, url, username, password }: SetupForm): NewSource => ({ name, url, username, password })

/** The playlists and accounts: `TvSourcesScreen.kt`. */
export function SourcesScreen() {
  const library = useLibrary()
  const { phone } = usePlatform()
  const navigation = useNavigation()
  useTopics('sources')
  const { work, follow, dismiss } = useSourceWork()
  const [entry, setEntry] = useState<'list' | 'phone' | 'form'>('list')
  // The stored account name is read before the form is drawn, or it would be filled in under somebody's fingers.
  const [editing, setEditing] = useState<{ source: Source; username: string } | null>(null)
  const isWorking = work.kind === 'working'

  const edit = (source: Source) => {
    const show = (username: string) => setEditing({ source, username })
    library.sources.username(source.id).then(show, () => show(''))
  }
  const back = () => {
    if (isWorking) navigation.pop()
    else if (editing) setEditing(null)
    else if (entry !== 'list') setEntry('list')
    else navigation.pop()
  }
  const branch = isWorking ? 'working' : editing ? `edit-${editing.source.id}` : entry
  return (
    <Page onBack={back} branch={branch}>
      {isWorking ? <Working /> : editing ? (
        <Centred key={branch}>
          <EditSourceForm
            source={editing.source} username={editing.username} onCancel={() => setEditing(null)}
            onSubmit={(form, format) => {
              const isTaken = follow(library.sources.edit(editing.source.id, form, format))
              if (isTaken) setEditing(null)
              return isTaken
            }}
          />
        </Centred>
      ) : entry === 'phone' ? (
        <Centred key={branch}>
          <PhoneSetup
            onTypeInstead={() => setEntry('form')}
            onForm={(form) => {
              setEntry('list')
              if (form.tmdbKey.trim()) void library.titles.saveKey(form.tmdbKey.trim())
              if (form.url.trim()) follow(library.sources.add(sourceOf(form)))
            }}
          />
        </Centred>
      ) : entry === 'form' ? (
        <Centred key={branch}>
          <AddSourceForm
            onCancel={() => setEntry('list')}
            onSubmit={(form) => {
              const isTaken = follow(library.sources.add(form))
              if (isTaken) setEntry('list')
              return isTaken
            }}
          />
        </Centred>
      ) : (
        <Centred key="list">
          <h1 class="heading">{t('tv_sources_title')}</h1>
          {(work.kind === 'added' || work.kind === 'failed') && (
            <FocusRow onPress={dismiss}>
              {work.kind === 'added' ? t('tv_sources_added', work.count) : t('tv_sources_failed')}
            </FocusRow>
          )}
          {phone && <FocusRow first onPress={() => setEntry('phone')}>{t('tv_sources_add_phone')}</FocusRow>}
          <FocusRow first={!phone} onPress={() => setEntry('form')}>{t('tv_sources_add')}</FocusRow>
          {library.sources.all().map((source) => (
            <div key={source.id} class="source">
              <h2 dir="auto">{source.name}</h2>
              <p>{t(source.kind === 'XTREAM' ? 'tv_sources_kind_xtream' : 'tv_sources_kind_m3u')}</p>
              <div class="form-buttons">
                <FocusRow onPress={() => follow(library.sources.refresh(source.id))}>{t('tv_sources_refresh')}</FocusRow>
                <FocusRow onPress={() => edit(source)}>{t('tv_sources_edit')}</FocusRow>
                <FocusRow onPress={() => void library.sources.remove(source.id)}>{t('tv_sources_delete')}</FocusRow>
              </div>
            </div>
          ))}
          {!library.sources.all().length && <p class="none">{t('tv_sources_empty')}</p>}
        </Centred>
      )}
    </Page>
  )
}

/** One column of a form's width in the middle of the panel. */
function Centred({ children }: { children: ComponentChildren }) {
  return <Scroller><div class="form-column">{children}</div></Scroller>
}

function Working() {
  return <div class="working"><div class="wheel" role="status" /><p>{t('tv_sources_working')}</p></div>
}

// --- The forms -------------------------------------------------------------------------------------------------

/**
 * Adds a source: `TvAddSourceForm.kt`. One form for a playlist and an account, because the fields left empty say
 * which was meant. [onSubmit] says whether the form was complete enough to be tried.
 */
export function AddSourceForm({ onSubmit, onCancel, cancelLabel = t('tv_sources_cancel') }: {
  onSubmit: (form: NewSource) => boolean
  onCancel: () => void
  cancelLabel?: string
}) {
  const [name, setName] = useState('')
  const [url, setUrl] = useState('')
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [wasRejected, setRejected] = useState(false)
  return (
    <div class="source-form">
      <p class="hint">{t('tv_sources_form_hint')}</p>
      {wasRejected && <p class="error" role="alert">{t('tv_sources_incomplete')}</p>}
      <TextField first value={name} onChange={setName} label={t('tv_sources_name')} />
      <TextField type="url" value={url} onChange={setUrl} label={t('tv_sources_url')} />
      <TextField value={username} onChange={setUsername} label={t('tv_sources_username')} />
      <TextField type="password" last value={password} onChange={setPassword} label={t('tv_sources_password')} />
      <FormButtons
        save={t('tv_sources_save')} cancel={cancelLabel} onCancel={onCancel}
        onSave={() => setRejected(!isComplete(url, username, password) || !onSubmit({ name, url, username, password }))}
      />
    </div>
  )
}

/** An address alone is a playlist. An account needs both of its halves. */
const isComplete = (url: string, username: string, password: string) =>
  Boolean(url.trim()) && Boolean(username.trim()) === Boolean(password.trim())

const formats: readonly { format: LiveFormat; label: StringId }[] = [
  { format: 'AUTO', label: 'tv_sources_live_format_auto' },
  { format: 'HLS', label: 'tv_sources_live_format_hls' },
  { format: 'TS', label: 'tv_sources_live_format_ts' },
]

/**
 * The same fields filled in, for a source there is (`BUG-042`). The password starts empty and empty keeps the
 * stored one, so that it is never read back onto a screen in front of whoever is in the room (AC-XT-04).
 */
function EditSourceForm({ source, username: storedUsername, onSubmit, onCancel }: {
  source: Source
  username: string
  onSubmit: (form: NewSource, format: LiveFormat) => boolean
  onCancel: () => void
}) {
  const isAccount = source.kind === 'XTREAM'
  const [name, setName] = useState(source.name)
  const [url, setUrl] = useState(source.url)
  const [username, setUsername] = useState(storedUsername)
  const [password, setPassword] = useState('')
  const [format, setFormat] = useState(source.liveFormat)
  const [wasRejected, setRejected] = useState(false)
  const save = () => {
    const isWhole = Boolean(url.trim()) && (!isAccount || Boolean(username.trim()))
    setRejected(!isWhole || !onSubmit({ name, url, username, password }, format))
  }
  return (
    <div class="source-form">
      <p class="hint">{t('tv_sources_edit_hint')}</p>
      {wasRejected && <p class="error" role="alert">{t('tv_sources_incomplete')}</p>}
      <TextField first value={name} onChange={setName} label={t('tv_sources_name')} />
      <TextField type="url" last={!isAccount} value={url} onChange={setUrl} label={t('tv_sources_url')} />
      {isAccount && (
        <>
          <TextField value={username} onChange={setUsername} label={t('tv_sources_username')} />
          <TextField type="password" last value={password} onChange={setPassword} label={t('tv_sources_password_keep')} />
          <p class="hint">{t('tv_sources_live_format')}</p>
          <div class="chips">
            {formats.map((it) => (
              <Chip key={it.format} label={t(it.label)} selected={it.format === format} onPress={() => setFormat(it.format)} />
            ))}
          </div>
        </>
      )}
      <FormButtons save={t('tv_sources_edit_save')} cancel={t('tv_sources_cancel')} onSave={save} onCancel={onCancel} />
    </div>
  )
}

function FormButtons({ save, cancel, onSave, onCancel }: { save: string; cancel: string; onSave: () => void; onCancel: () => void }) {
  return (
    // Entered at Save. Cancel is nearer to the middle of the field above, and would throw away what was just typed.
    <div class="form-buttons" data-group>
      <div class="glowing"><FocusRow current onPress={onSave}>{save}</FocusRow><Glow radius={10} intensity={0.6} /></div>
      <FocusRow onPress={onCancel}>{cancel}</FocusRow>
    </div>
  )
}
