# BUG-141: the light round the search field is a dash

Reported by the owner on 2026-12-25 with a picture, against the Android television app: there it is a point that glows
and flies round with a tail, and here it was a white line going round.

## Problem & Motivation

*The same UI, the same everything* is what the web app is for, and this is on the first thing in Search.

## Environment

- Platform: web app on the desktop, LG and Samsung
- Symptom: as above

## Root cause

`TravellingGlow.kt` turns a light about the middle of the field, and the edge shows what falls on it. So it is brightest
in one point, fades on both sides, is slow along a side and flies round a corner. The web app moved a dash of one
brightness along the edge at one speed. The main button of a film's page had a third thing, a shadow that breathed.

## Scope

- The light of the Android app, wherever it has one: the search field, *Save* in the forms, and the main button of a page.
- Its brightness in each place, which is Android's number too.

## Explicit Non-Scope

- The phone app's glow, which is the same code as the television's.

## Acceptance Criteria

- Stopped at the same moment, the two look the same.
