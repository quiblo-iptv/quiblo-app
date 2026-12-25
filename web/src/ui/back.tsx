/*
 * Quiblo — a free, open source IPTV player.
 * Copyright (C) 2026 The Quiblo Authors
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE.
 */
import { usePlatform } from './hooks'
import { backFrom } from './remote'
import { t } from './strings'

/**
 * Back, for somebody who has only a mouse in the hand. A remote has a key for it, and so does LG's pointer.
 *
 * It lies in the margin at the left, beside the bar, and belongs to the screen it leaves: whatever opens over that
 * screen covers it. The arrows do not reach it, because whoever has arrows has Escape or Back too.
 */
export function BackButton({ onPress }: { onPress?: () => void }) {
  const { hasNoBackKey } = usePlatform()
  if (!hasNoBackKey) return null
  const onClick = (event: MouseEvent) => {
    // Under a player a click is a pause.
    event.stopPropagation()
    if (onPress) onPress()
    else backFrom(event.currentTarget as HTMLElement)
  }
  return (
    <div class="back-button" role="button" title={t('player_back')} aria-label={t('player_back')} onClick={onClick}>
      <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M14.5 5.5L8 12l6.5 6.5" /></svg>
    </div>
  )
}
