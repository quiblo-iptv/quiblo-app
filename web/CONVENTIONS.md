# Writing code in `web/`

The rules of [`CONTRIBUTING.md`](../CONTRIBUTING.md) hold here. These are the ones that need saying again for
TypeScript.

- **The Kotlin app is the reference.** Where a rule exists there, port it and name the file it came from. Do not
  invent a second answer to a question this project has already answered, and do not fix a bug here only.
- **Four layers.** `src/core` knows data and never touches the page. `src/platform` and `src/player` know the
  machine. `src/ui` draws, and reaches the rest through `core/library.ts` and `platform/platform.ts` alone.
  `test/boundaries.test.ts` fails when an import crosses.
- **Every file starts with the licence header**, as every Kotlin file does.
- **No word on a screen outside `src/ui/strings.ts`** (AC-NFR-08). It carries the television's own strings.
- **No provider's address, name or account anywhere**, tests included. `example.invalid` is the host (AC-LEGAL-04).
- **Comments say why**, in plain words, and cite the item number where there is one.
- **The oldest engine is Chromium 68** (webOS TV 5, 2020). The build rewrites syntax and not the library: anything
  newer than that has to be in `src/polyfills.ts` or not used. In styles, no `gap` in a flex box, no `inset`, no
  `aspect-ratio`, no `min()`/`clamp()`, no `:is()`, no `:focus-visible`.
- **A television has little memory and a slow processor.** A catalogue has a hundred thousand titles in it. No list
  is drawn whole, and nothing walks the catalogue for each key press.
- **Tests** are `vitest`, in `test/`, named for what they show. `npm run check` is what CI runs.
