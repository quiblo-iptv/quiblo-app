# BUG-108: a large Play is drawn while the stream is playing

[Issue 126](https://github.com/quiblo-iptv/quiblo-app/issues/126), and found again on 2026-12-24 while reading
the code before the next round of work.

## Problem & Motivation

A channel from an M3U playlist, on a phone: the picture is moving, the controls are up, and the button in the
middle is *Play*. It should be *Pause*.

On the same kind of stream the controls never go away by themselves. And when a stream drops, *Reconnecting*
appears for an instant and leaves a still picture with nothing written on it until the next attempt.

## Environment

- Platform: phone and TV
- Screen: player controls, on a stream that stalls or drops
- Symptom: the wrong button, controls that stay, a message that vanishes

## Root cause

Three things were read from one word, *what the stream is doing*, when they were about *what the viewer asked
for*.

- The button was *Pause* only while the picture moved. A stream that stalls for a moment every few seconds, as
  many playlists do, spent much of its time under *Play*. Pressing it did nothing, because the player was
  already playing.
- The three seconds the controls stay for were started again by every stall.
- The engine reports that it has stopped just after it reports a failure. The second report took the place of
  *Reconnecting*, which had just been put there.

## Scope

- The player remembers whether the viewer has it playing, apart from what the stream does. The button, and
  what pressing it changes, follow that.
- The controls time out by the same, once the stream has played for the first time.
- *Reconnecting* stays until the attempt is made.

## Explicit Non-Scope

- A call that silences the player still shows *Play*, as it did: the picture is not moving and pressing it is
  how to go on.

## Acceptance Criteria

- *Play* is only drawn over a stream somebody has paused, or one that is over.
- Controls leave after three seconds on a stream that stalls.
- A stream that is being reconnected always says so.
