# BUG-104: a channel the server closes never comes back

Found on 2026-12-24 while reading the code before the next round of work.

## Problem & Motivation

A live channel stops on its last picture and stays there. No message, no *Reconnecting*, and Play does
nothing. Changing the channel and coming back brings it. The television stays on at full brightness for as
long as nobody does.

A film that has finished has the same dead Play button and keeps the screen on in the same way.

## Environment

- Platform: phone and TV
- Screen: player
- Symptom: a still picture, and a Play button that does nothing

## Root cause

A connection can be lost in two ways. When it breaks, the engine reports an error and the app reconnects.
When the server closes it properly, as a panel does when it restarts or after so many minutes, the engine
reports that the media is over. For a film that is true. For a channel it never is, and nothing told the two
apart.

Asked to play something that is over, the engine does nothing. The screen was kept on for everything but an
error.

## Scope

- A channel that ends is reconnected like one that was dropped, with the same three attempts.
- A channel that keeps ending within half a minute uses those attempts up, and says so. A provider is never
  asked for the same stream for ever.
- Play on a film that has finished starts it from the beginning.
- The screen may go off once a film has finished, or a stream has failed, on both apps.

## Explicit Non-Scope

- A paused film still keeps the screen on, as it did.

## Acceptance Criteria

- A channel closed by the server is back by itself in a few seconds.
- A stream that closes at once, every time, ends in an error and not in a loop.
