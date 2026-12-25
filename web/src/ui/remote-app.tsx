/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { useContext, useEffect, useState } from 'preact/hooks'
import { AppContext } from './hooks'
import { useNavigation } from './navigation'
import { Page } from './pages'
import { Chip } from './parts'
import { Code } from './phone'
import type { Receiver, ReceiverState } from './receiver'
import { ActionRow } from './settings'
import { t } from './strings'

const APP_PAGE = 'https://github.com/quiblo-iptv/quiblo-app/releases/latest'

function useReceiver(): readonly [Receiver, ReceiverState] {
  const receiver = useContext(AppContext).receiver as Receiver
  const [state, setState] = useState(receiver.state())
  useEffect(() => receiver.watch(() => setState(receiver.state())), [receiver])
  return [receiver, state]
}

/** What differs with what carries it. */
const WORDS = {
  bluetooth: {
    find: 'tv_remote_step_find', starting: 'tv_remote_starting', off: 'web_remote_app_off', none: 'web_remote_app_none',
  },
  home: {
    find: 'web_remote_home_find', starting: 'web_remote_home_starting', off: 'web_remote_home_none',
    none: 'web_remote_home_none',
  },
} as const

/** The phone app Quiblo Remote: how to get it, the number that has to match, and the phones that may press (FEAT-052). */
export function RemoteAppScreen() {
  const [receiver, { radio, phones, connected, question }] = useReceiver()
  const navigation = useNavigation()
  const words = WORDS[receiver.way]
  useEffect(() => receiver.invite(), [receiver])
  const leave = () => navigation.pop()
  return (
    <Page onBack={leave} branch={question?.number} class="phone-remote">
      <h1>{t('tv_remote_app')}</h1>
      {question ? (
        <Code url={null} instead={question.number.replace(/(?=...$)/, ' ')}>
          <p>{t('tv_remote_question', question.phone)}</p>
          <p class="quiet">{t('tv_remote_question_detail')}</p>
          <div class="chips">
            <Chip label={t('tv_remote_yes')} selected first onPress={() => void receiver.answer(true)} />
            <Chip label={t('tv_remote_no')} selected={false} onPress={() => void receiver.answer(false)} />
          </div>
        </Code>
      ) : (
        <>
          <Code url={radio === 'on' ? APP_PAGE : null}>
            {radio === 'on' ? (
              <>
                <p>{t('tv_remote_step_install')}</p>
                <p>{t(words.find)}</p>
                <p>{t('tv_remote_step_number')}</p>
                <p class="quiet">{t('tv_remote_private')}</p>
              </>
            ) : (
              <p>{t(words[radio])}</p>
            )}
            <div class="chips"><Chip label={t('player_back')} selected first onPress={leave} /></div>
          </Code>
          {phones.map((phone) => (
            <ActionRow
              key={phone.key.join()} label={phone.name} action={t('tv_remote_forget')}
              detail={t(connected.includes(phone.name) ? 'tv_remote_is_on' : 'tv_remote_is_away')}
              onPress={() => void receiver.forget(phone)}
            />
          ))}
        </>
      )}
    </Page>
  )
}
