/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import type { ComponentChildren } from 'preact'
import { useState } from 'preact/hooks'
import type { Profile } from '../core/model'
import { BackButton } from './back'
import { Avatar, OFFERED_FACES, offeredFace } from './brand'
import { useLibrary, useLongPress, useRemote, useTopics } from './hooks'
import type { IconName } from './icons'
import { Icon } from './icons'
import { Strip, useFocusOn } from './pages'
import { Chip, TextField } from './parts'
import { t } from './strings'

type Stage = { readonly kind: 'choosing' } | { readonly kind: 'adding' } | { readonly kind: 'editing'; readonly profile: Profile }
const CHOOSING: Stage = { kind: 'choosing' }

/**
 * Who is watching: `TvProfileScreen.kt`. It is not a login. Guest is offered as plainly as anybody, for the visitor
 * who was handed the remote.
 */
export function ProfileScreen() {
  const { profiles } = useLibrary()
  useTopics('profiles')
  const [stage, setStage] = useState<Stage>(CHOOSING)
  const [isTaken, setTaken] = useState(false)
  const all = profiles.all()
  const go = (next: Stage) => {
    setTaken(false)
    setStage(next)
  }
  // Nothing is behind this screen, so Back means "not that, then" and is otherwise the app's.
  const screen = useRemote<HTMLDivElement>((key) => {
    if (key !== 'back' || stage.kind === 'choosing') return false
    go(CHOOSING)
    return true
  })
  useFocusOn(screen, stage)

  const add = (name: string, avatar: string | null) => {
    profiles.add(name, avatar).then((added) => (added ? profiles.select(added.id) : setTaken(true)), () => setTaken(true))
  }
  return (
    <div ref={screen} class="page profile-screen in-the-middle" tabIndex={-1}>
      <h1>{t(all.some((it) => !it.isGuest) ? 'tv_profile_who' : 'tv_profile_welcome')}</h1>
      <p class="about">{t('tv_profile_detail')}</p>
      {stage.kind !== 'choosing' && <BackButton />}
      {stage.kind === 'adding' && (
        <ProfileForm name="" isTaken={isTaken} onSave={(name, face) => add(name, face)} onCancel={() => go(CHOOSING)} />
      )}
      {stage.kind === 'editing' && <EditProfile key={stage.profile.id} profile={stage.profile} onDone={() => go(CHOOSING)} />}
      {stage.kind === 'choosing' && (
        <>
          <Strip centred class="crowd">
            {all.map((profile, i) => (
              <ProfileTile
                key={profile.id} label={profile.name} first={i === 0} onPress={() => void profiles.select(profile.id)}
                // A guest is a session and not somebody. It is not renamed or deleted, and it ends by leaving.
                onHold={profile.isGuest ? null : () => go({ kind: 'editing', profile })}
              >
                {profile.isGuest ? <Icon name="person" size={48} /> : <Avatar name={profile.name} avatar={profile.avatar} size={120} />}
              </ProfileTile>
            ))}
            <ActionTile key="add" icon="add" label={t('tv_profile_add')} onPress={() => go({ kind: 'adding' })} />
            <ActionTile
              key="guest" icon="person" label={t('tv_profile_guest')} detail={t('tv_profile_guest_detail')}
              onPress={() => void profiles.startGuest(t('tv_profile_guest'))}
            />
          </Strip>
          {all.some((it) => !it.isGuest) && <p class="hold-hint">{t('web_profile_manage_hint')}</p>}
        </>
      )}
    </div>
  )
}

function ProfileTile({ label, detail, first, onPress, onHold, children }: {
  label: string
  detail?: string
  first?: boolean
  onPress: () => void
  onHold: (() => void) | null
  children: ComponentChildren
}) {
  const ref = useLongPress<HTMLDivElement>(() => onHold?.())
  return (
    <div
      ref={ref} data-f data-first={first || undefined} data-long={onHold ? true : undefined} tabIndex={-1} role="button"
      aria-label={label} class="person" onClick={onPress}
      // A mouse has no OK to hold.
      onContextMenu={(event) => { event.preventDefault(); onHold?.() }}
    >
      <div class="grow">
        <div class="face">{children}</div>
        <p class="label" dir="auto">{label}</p>
        {detail && <p class="caption">{detail}</p>}
      </div>
    </div>
  )
}

function ActionTile({ icon, ...rest }: { icon: IconName; label: string; detail?: string; onPress: () => void }) {
  return <ProfileTile {...rest} onHold={null}><Icon name={icon} size={48} /></ProfileTile>
}

const NO_NEW_FACE = -1

/**
 * A name, and the faces it makes. The faces are drawn from the name as it is typed, so the choice is kept as a
 * place in the row: what somebody chose stays chosen while its picture changes.
 */
function ProfileForm({ name: initial, face = 0, isTaken, onSave, onCancel, extra }: {
  name: string
  face?: number
  isTaken: boolean
  /** The face is null when none of the offered ones was chosen. */
  onSave: (name: string, avatar: string | null) => void
  onCancel: () => void
  extra?: ComponentChildren
}) {
  const [name, setName] = useState(initial)
  const [chosen, setChosen] = useState(face)
  return (
    <div class="profile-form">
      <div class="name-field"><TextField first last value={name} onChange={setName} label={t('tv_profile_name')} /></div>
      {isTaken && <p class="error" role="alert">{t('web_profile_name_taken')}</p>}
      <p class="pick">{t('tv_profile_pick_avatar')}</p>
      <Strip centred class="faces">
        {Array.from({ length: OFFERED_FACES }, (_, index) => (
          <div
            key={index} data-f tabIndex={-1} role="button" aria-pressed={index === chosen}
            class={`choice ${index === chosen ? 'chosen' : ''}`} onClick={() => setChosen(index)}
          >
            <div class="grow"><Avatar name={name} avatar={offeredFace(name, index)} size={56} /></div>
          </div>
        ))}
      </Strip>
      {/* Entered at Save, because Delete can be the one under the middle of the faces. */}
      <div class="chips" data-group>
        <Chip
          current label={t('tv_profile_save')} selected={false}
          onPress={() => name.trim() && onSave(name, chosen === NO_NEW_FACE ? null : offeredFace(name, chosen))}
        />
        {extra}
        <Chip label={t('tv_profile_cancel')} selected={false} onPress={onCancel} />
      </div>
    </div>
  )
}

/**
 * One profile's name, face and way out of existence (`FEAT-039`), for the chooser and for the settings. No face is
 * chosen until one is pressed, so a new name keeps the old face. Deleting asks first.
 */
export function EditProfile({ profile, onDone }: { profile: Profile; onDone: () => void }) {
  const { profiles } = useLibrary()
  const [isAsking, setAsking] = useState(false)
  const [isTaken, setTaken] = useState(false)
  const ref = useRemote<HTMLDivElement>((key) => key === 'back' && isAsking && (setAsking(false), true))
  useFocusOn(ref, isAsking)

  const save = async (name: string, avatar: string | null) => {
    if (name.trim() !== profile.name && !(await profiles.rename(profile.id, name))) return setTaken(true)
    if (avatar !== null && avatar !== profile.avatar) await profiles.setAvatar(profile.id, avatar)
    onDone()
  }
  return (
    <div ref={ref} class="edit-profile">
      {isAsking ? (
        <>
          <h2 dir="auto">{t('tv_profile_delete_title', profile.name)}</h2>
          <p class="warning">{t('tv_profile_delete_detail')}</p>
          <div class="chips">
            {/* Keep first: the safe answer is the one a stray press of OK gives. */}
            <Chip first label={t('tv_profile_keep')} selected={false} onPress={() => setAsking(false)} />
            <Chip
              label={t('tv_profile_delete_confirm')} selected={false}
              onPress={() => { profiles.remove(profile.id).then(onDone, onDone) }}
            />
          </div>
        </>
      ) : (
        <ProfileForm
          name={profile.name} face={NO_NEW_FACE} isTaken={isTaken} onCancel={onDone}
          onSave={(name, avatar) => void save(name, avatar)}
          extra={<Chip label={t('tv_profile_delete')} selected={false} onPress={() => setAsking(true)} />}
        />
      )}
    </div>
  )
}
