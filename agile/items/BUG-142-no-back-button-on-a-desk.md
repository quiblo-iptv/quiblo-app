# BUG-142: there is no Back button on Windows

Reported by the owner on 2026-12-25, against the desktop program of 0.39.0.

## Problem & Motivation

Everything in the app can be clicked, and nothing that was opened could be left again without the keyboard. Escape is
Back, and nothing on the screen says so.

## Environment

- Platform: web app on the desktop, and in a browser
- Symptom: a page, a film or the player opens with the mouse and stays

## Root cause

The app was drawn for a remote, which has a key for Back, and so does the pointer of an LG. A mouse has none, and
`FEAT-048` gave the desktop Escape and stopped there.

## Scope

- A round button in the margin at the left, on the line of the bar, on every screen that has something behind it.
- In the player it comes and goes with the controls, and one click leaves.

## Explicit Non-Scope

- Televisions and the Android apps, where the remote or the phone has Back.
- The arrows do not reach the button. Whoever has arrows has Escape.

## Acceptance Criteria

- With the mouse alone somebody goes from Home to a film, plays it, and comes back to Home.
- On a television nothing changed.
