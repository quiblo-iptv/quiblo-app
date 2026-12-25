# FEAT-051: the frame of the window is Quiblo's own

Asked for by the owner on 2026-12-25: the program draws its own frame, so that the edge and the buttons of the window
look good. And, on seeing the first one: no empty bar, the screen begins at the very top.

## Problem & Motivation

The desktop program was a dark room inside a light bar with Windows' own buttons. Everything else on the screen is
drawn by Quiblo.

## Scope

- Windows and Linux: no bar of the system. Three small buttons float in the top right corner, over the margin every
  screen leaves there. Close lights up in the colour of the mark's lamp.
- The top edge takes the window along, and two clicks on it make it as large as the screen and back.
- While something plays they go away with the mouse at rest, and they are not there in full screen.

## Explicit Non-Scope

- macOS, which keeps its own bar. Nobody here has a Mac to look at it on.
- Windows' picture of layouts when the mouse rests on *maximise*. Dragging to an edge and Windows+Z still do it.
- Reaching the buttons with the arrows. A keyboard has its own ways, and a phone that is the remote has a television's
  screen in mind.

## Acceptance Criteria

- Nothing on any screen is under a button of the window, at any size the window can have.
- The screens are laid out exactly as on a television of the same shape.
