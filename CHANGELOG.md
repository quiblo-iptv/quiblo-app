# Changelog

What changed in Quiblo, in the words of the people who changed it.

Every released version has a section here, and the release workflow publishes that section as the
release notes. **A generated list of commit subjects is not release notes.** Somebody arriving at
the releases page wants to know what they get by installing this version, and a link to a diff
answers a different question — one they did not ask and cannot read.

Write the entry when you build the thing, not at release time. The version headings are added by
the release lane; put new lines under `Unreleased` and they move up on their own.

Formatted after [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versioned by
`docs/RELEASE-MANAGEMENT.md`.

## Unreleased

### Fixed

- **The ambient light in the player comes from the picture (`BUG-148`).** A colour at the edge of a film now goes on into
  the black bar beside it, and spreads and fades from there. It used to be a faint tint in two corners that had nothing to
  do with what was next to it. It also follows the film in under a second instead of over three. On phones, Android TV
  and computers.

## 0.40.2

### Changed

- **Random movie is only films, and Random series is only series.** The tile you press decides, so the *Movies* and
  *Series* switch inside is gone.
- **The two tiles on Home stand in the middle of the television's screen**, and the heading above them is gone.

### Fixed

- **You can keep a live channel on Android TV (`BUG-147`).** Hold OK on a channel and choose *Add to favourites*, or press
  the heart in the player while it is on. Your channels are in *Favourites*, next to *All channels* on Live, on the phone
  too. Reported in [issue 128](https://github.com/quiblo-iptv/quiblo-app/issues/128), with thanks.
- **Pressing a heart no longer makes a long list lose its place.**
- **Pick for me deals at once on a slow television.** Quiblo suggests used to read and compare your whole library
  before every hand. The library is now kept in memory and read again only when something in it has changed, and while
  that is happening for the first time you get a short hand to start with instead of a spinner.
- **Home opens with what it had.** Every row is now worked out on its own in the background: what you saw last time
  stays on the screen, and each row changes by itself when its new titles are ready.
- **Movies, Series and My List come back without a spinner.** A page you return to shows what it showed, and updates
  while you look at it.
- **Home no longer jumps up and down** when you move along *Continue watching* on the television.
- **Popular films named after a year**, like *Wonder Woman 1984*, are found in your library.

## 0.40.1

### Changed

- **Pick for me draws from real genres.** Choose Horror, Comedy, Drama and so on, instead of your provider's
  categories.
- **My List is for films and series.** Live channels are no longer shown there.

### Fixed

- **Pick for me opens faster**, mixes its cards better, and is where you left it when you come back the same
  evening.
- **The opening screen says what it is doing after an update.** It updates the database and indexes your library
  there, instead of slowing down the pages afterwards, and the choice of profiles waits for your profiles instead of
  looking empty.
- **The eye answers at once** when you mark something as watched or take it back, even with a very large playlist.
- **The ambient light round the picture is back in the player**, on the phone and on the television.
- **Covers load faster.**

## 0.40.0

### Added

- **Pick for me (`FEAT-055`).** Nothing comes to mind? Open *Random movie* or *Random series* on Home and Quiblo
  shows you one title at a time. Swipe right if you'd watch it and left for not now, or use the arrows of your
  remote. Three yeses make a short list, and if you still can't decide, let Quiblo choose. Draw from what you may
  like, from anything at all, or from one of your categories.
- **My List, with everything you have seen (`FEAT-054`).** The Favourites tab is now *My List* and has a second list
  beside your favourites: *Watched*. Finish a film or the last episode of a series and it leaves *Continue watching*
  and goes there by itself. Saw it somewhere else? Press the eye next to the heart. What you have seen is never
  suggested again, and you can still watch it again or keep it as a favourite. Films you finished before this
  version are already on it.

### Changed

- **A film in your favourites opens its page first**, on the phone as everywhere else, instead of starting at once.
- **On the television, the buttons on a title's page say what they are** while the remote is on them.

### Fixed

- **Better suggestions (`BUG-145`).** *You may like* could offer a film you had already seen, a second copy of the
  same one, or something that only had its decade in common with what you watched. It now knows everything you have
  watched, asks for a subject in common, and leaves out what most people thought was bad. Your stars and thumbs count
  even for titles you never played here, playlists without descriptions get suggestions too, and what you have
  ignored for two weeks makes room for something new.
- **"From the start" on a series starts from the start (`BUG-146`).** On Android TV it carried on from wherever you
  had left the first episode.

## 0.39.2

### Fixed

- **Every release has a file for your computer (`BUG-144`).** 0.39.1 came out without one for Windows, macOS or
  Linux, so its Back button and its sound never reached the computers they were made for. Here they are, and
  from now on they come with every release. For Android, LG and Samsung this is 0.39.1 again.

## 0.39.1

### Fixed

- **A Back button for the mouse (`BUG-142`).** On Windows, macOS, Linux and in a browser everything could be
  opened with a click and left only with Escape. There is a round button at the top left now, on every
  screen that has something behind it, and in the player beside the other controls.
- **The opening has its sound everywhere (`BUG-143`).** It was silent on computers, LG and Samsung. A browser may
  still keep it silent until you have clicked something.

## 0.39.0

### Added

- **On Windows, one *Allow* inside Quiblo lets your phone in (`FEAT-050`).** The firewall of Windows
  used to keep phones away from the QR code's page without saying so. Quiblo now looks first, and
  when it would, the screen has an *Allow* button. Press it, say Yes to Windows, and the code
  appears. It is for Quiblo alone and for devices on your own network.
- **The desktop program has a frame of its own (`FEAT-051`).** No more bar of the system over a dark
  room: the picture begins at the very top, and three quiet buttons float in the corner. They leave
  with the controls while you watch. On macOS the system's bar stays for now.
- **Quiblo Remote, an app of its own for your phone (`FEAT-052`).** The arrows, the volume and your
  own keyboard, in any language. It talks to Quiblo on Android TV and on Windows over Bluetooth: no
  Wi-Fi, no firewall, nothing to pair in the system's settings. Open *Quiblo Remote* in Quiblo's
  settings, compare a number once, and from then on it connects by itself. Whatever you
  type is sealed for that Quiblo alone. For Samsung it can be a Bluetooth keyboard, with English
  letters.
- **Quiblo Remote works on LG televisions too (`FEAT-053`).** An LG lets an app use no Bluetooth, so
  there the two talk over your own Wi-Fi: the same app, the same number to compare once, and your
  keyboard in any language. The phone has to be on the same Wi-Fi as the television. It calls nothing
  outside your home, and the television listens only while Quiblo is open in front of you.

### Fixed

- **The screen with the QR code says what to do when its page does not open (`BUG-140`).** Android
  17 and iPhones can keep your phone's browser away from your own network, and the browser only says
  that it cannot connect. The screen now names the permission to allow.
- **The light round the search field is the television app's (`BUG-141`).** On computers, LG and
  Samsung it was a white dash going round. Now it is a point that glows, fades behind itself and
  flies round the corners.

## 0.38.0

### Fixed

- **A slow provider no longer empties your films (`BUG-071`).** Every launch asks your provider what
  it has. If its list of films or series timed out, the app took that to mean there were none, and
  removed the ones you had until the next good answer. It now keeps them, and still brings the rest
  up to date. A playlist whose download was cut off half way is treated the same: you keep the whole
  one you had instead of half of the new one.
- **A film now shows what your provider says about it (`BUG-072`).** The plot, genre, cast and running
  time your provider sends with a film never reached its screen, and neither did the subtitles it
  lists. They were never asked for. You no longer need a Movie Database key to read what a film is
  about. Films you already have pick this up the next time the app opens.
- **A new provider's films no longer start where the old one's stopped (`BUG-073`).** Providers number
  their films from one, and the app remembered your place by that number alone. After changing provider,
  a film you had never opened could offer Resume, play from the middle, or show a subtitle you had
  picked for something else. Your place now belongs to the account it was made on. Everything you have
  part-watched is kept. If you remove an account and add the same one again, its films start over.
- **New episodes show up without restarting the app (`BUG-074`).** A series you had opened kept the
  episode list from that moment for as long as the app stayed in memory, which on a television is
  days. It is now read again after half an hour.
- **Every quality of a channel keeps working (`BUG-075`).** When a playlist lists a channel in several
  qualities, the check on opening the app updated the address of only one. The others stopped playing
  until you pressed refresh, and a newly added quality could replace one you had.
- **A series with more than a thousand episodes opens on Android 11 (`BUG-076`).** It closed the app.
- **No more missing seasons and episodes (`BUG-077`).** Some providers' answers left gaps: a new season
  the provider had not added to its own list, or an episode with no details, was dropped without a
  word. Everything the provider sends is now shown.
- **A provider that refuses you no longer blocks the others (`BUG-078`).** When a provider temporarily
  refuses requests, the app waits fifteen minutes before asking again. It was making every other
  provider wait too, including one you had just added.
- **Subtitles stay on after a hiccup in the connection (`BUG-079`).** Any playback error switched them off
  for the rest of the film and said the subtitle could not be loaded.
- **Merging duplicate titles no longer loses any (`BUG-080`).** A title could vanish when its first listing
  was in a hidden category, when you had favourited another version of it, or when you searched for a
  quality such as 4K.
- **Different titles are no longer taken for one (`BUG-081`).** Arabic series were told apart by their
  number alone, so with duplicates merged every second season became one title, and liking one liked them
  all. Titles in capitals lost their first word, so *BAD BOYS* and *THE BOYS* shared a poster. Channels
  are no longer merged at all: only films and series have a screen that offers the other copies.
- **Films with a year or an accent in their name are shown and found (`BUG-082`).** *1917* had no title on
  its tile, *Blade Runner 2049* lost its number and its poster, and *Amélie* was looked up as *Am lie*.
- **Accounts with a symbol in the password play (`BUG-083`).** With a `#`, `/`, `?`, `%` or space in it,
  everything was listed and nothing played.
- **Programme titles are no longer garbled (`BUG-084`).** With some providers a one-word title such as
  *News* was shown as symbols.
- **A playlist picked from the device keeps refreshing (`BUG-085`).** After the app was closed, every
  refresh said the file could not be read. A playlist added this way before this update has to be picked
  once more.
- **An account that has expired, or that its provider is blocking, is no longer asked again and again
  while the app is closed (`BUG-086`).** That could keep the block in place, and it downloaded every other
  source again each time.
- **The app opens again on a device that has lost its encryption keys (`BUG-087`).** After some restores
  from a backup and some system updates it closed on every start, until its data was cleared.
- **A channel logo list that cannot be downloaded is asked for once, not once for every channel on screen
  (`BUG-088`).**
- **Leaving the screen while an edited account is being checked puts it back as it was (`BUG-089`).** A
  mistyped address used to be kept, with nothing said, and the source stopped refreshing.
- **Home no longer closes the television app when two popular titles have the same name (`BUG-090`).**
- **The slider on the television's Home no longer takes the remote away (`BUG-091`).** It waits while the
  remote is on its buttons, and filling a heart no longer jumps back to the first title.
- **Changing channel from Favourites or Search stays on channels (`BUG-092`).** On the television, up and
  down went on into the films and series in the same list.
- **The television remote goes the way it points on a device set to Arabic, Hebrew or Persian
  (`BUG-093`).** Left and right were reversed on the tab bar and some player buttons could not be reached.
  The players' timelines run from the left in every language now.
- **Merging a series' seasons no longer empties its episode list on the television (`BUG-094`).** It
  happened after coming back from an episode of any season but the first.
- **A search is no longer left on screen for the next profile (`BUG-095`).** Its words, filters and the
  "include hidden" switch stayed until the app was closed.
- **Leaving the television app always closes it (`BUG-096`).** It could stop at the profile chooser
  instead, with the app still open.
- **Coming back from a channel lands on it (`BUG-097`).** The television's channel list started again from
  the top, a merged catalogue lost the remote's place, and the next tab could pull the remote off the bar.
- **Editing a field on the television starts at its end (`BUG-098`).** The cursor was in front of the first
  letter, so correcting an address meant walking past all of it.
- **A favourite series opens on the phone (`BUG-099`).** Pressing one in Favourites went straight to the
  player, which had nothing to play and showed an error.
- **A film no longer goes back when Android closes the app in the background (`BUG-100`).** It started
  again from where it had been opened, and that replaced the place the viewer had reached.
- **A paused film no longer starts by itself (`BUG-101`).** When its connection dropped and was mended it
  began to play, even with the app in the background.
- **Quick skips add up, and dragging the phone's timeline moves the film once (`BUG-102`).** Presses close
  together counted as one, and a drag asked the provider for every place it passed.
- **Home's slider no longer shows titles of a playlist that was removed (`BUG-103`).** Pressing the heart on
  one closed the app.
- **A film you finished leaves *Continue watching* (`BUG-105`).** It stayed first in the row, and *Resume*
  played the last of its credits. A series stays, for the next episode.
- **A channel the server closes comes back by itself (`BUG-104`).** It stopped on its last picture with no
  message. Play also works again on a film that has finished, and the screen may go off after one.
- **Choosing a subtitle while a film is loading no longer sends it to the beginning (`BUG-106`).**
- **The player shows Pause while a stream is playing, even when it stalls
  ([issue 126](https://github.com/quiblo-iptv/quiblo-app/issues/126), `BUG-108`).** The controls also leave after
  three seconds on such a stream, and *Reconnecting* stays until it has reconnected.
- **A profile no longer opens on what the last one had chosen (`BUG-107`).** The category, the search and Home's
  suggestions and slider stayed from one person to the next. A category you hide or merge while it is chosen
  also stops filtering the list.
- **An empty Favourites on the phone says how to fill it (`BUG-110`).** It was a blank screen.
- **Swiping for volume or brightness starts from where it is (`BUG-109`).** The volume jumped back to the last
  swipe after using the phone's keys, and the first touch on brightness set the screen to half.
- **Pulling the headphones out pauses (`BUG-111`).** The film went on through the speaker.
- **The guide says *Now* only of what is on (`BUG-112`).** In a gap it said so of the next programme.
- **Recently Added stays full when you hide a language (`BUG-113`).** Hidden titles took places in the row and
  were then left out of it.
- **Popular Series no longer stays missing for two days after one failed request (`BUG-114`).**
- **The remote's place is visible as soon as a page opens (`BUG-116`).** On the television the first button
  could be selected without showing it.
- **A playlist in your own home works on Android 17 (`BUG-115`).** Android 17 blocks an app from the
  home network until you allow it, and Quiblo never asked: a playlist on your computer or NAS simply
  could not be reached. It now asks before it loads one, on the phone and on the television. If your
  playlists are on the internet you will not see the question.
- **On the television, Down and OK after the last field saves the form (`BUG-117`).** It used to
  press *Not now*, and everything typed was lost.
- **A playlist without dates is no longer all new from its second day (`BUG-118`).** *Recently
  added* shows what arrived since, and one tile for a film listed in four qualities.
- **Suggestions offer a film once and follow what you watch (`BUG-119`).** Every quality of it used
  to be a tile of its own, and watching a title again did not change what it suggested.
- **A playlist is never named after a part of its password (`BUG-120`).** A `/` after the `?` of its
  address did that. And `#extgrp:` in small letters names a category as `#EXTGRP:` does.
- **The profile page of a new television opens with a tile selected (`BUG-121`).** The remote was on
  nothing until an arrow was pressed.
- **On the television, the first heading of Home is no longer behind the bar when there is no slider
  (`BUG-122`).** That is every television without a TMDB key.
- **What is on now can be read beside the television's channel list (`BUG-123`).** With the
  categories on the left it was an ellipsis.
- **A channel's listing keeps the remote and says what is on now (`BUG-124`).** Up used to walk the
  list behind it, and closing it left the channel.
- **The bar shows that it has the remote when Home opens (`BUG-125`).** Back from any tab landed on
  Home with nothing marked.
- **Settings and the playlists open with the remote on something (`BUG-126`).** The first press used
  to be lost, and Back from the playlists landed on the wrong half of Settings.
- **Titles no longer start with a loose bar or dash (`BUG-127`).** `EN | The Matrix` was shown as `|
  The Matrix`.
- **Right on the last search result stays there (`BUG-128`).** It used to jump up to *Advanced*.
- **The television's settings say *Movies* and not *Vod* (`BUG-129`).**
- **The television's settings no longer say that Quiblo never checks for updates (`BUG-130`),** next
  to the switch that makes it check.
- **Back takes one step at a time again on televisions with Android 16 (`BUG-131`).** With the
  controls up it left the film instead of hiding them, and in a form it threw away what had been
  typed.
- **A subtitle no longer stays on the screen after its film (`BUG-132`).** The line that was showing
  when a film was left stood over the next one.
- **Moving a category to the top of the list no longer shuts the list (`BUG-133`),** and one that is
  moved past the edge of the box stays in sight.
- **An episode that runs into the next one is counted as watched (`BUG-134`),** and its place is no
  longer written down under the next one's name.
- **A popular film named after a year, such as *Wonder Woman 1984*, is found in the catalogue
  (`BUG-135`).**
- **A backup brings back both accounts of two with the same provider (`BUG-136`),** each with its
  own favourites, and the live format chosen for each.
- **The number beside a category no longer counts titles in a hidden writing system (`BUG-137`),**
  and a category with nothing else in it is not offered.
- **A playlist that was mistyped no longer hides the right one (`BUG-138`).** The failed one was
  kept in front, and every screen was empty although the second had loaded.
- ***Continue watching* names a film as the other rows do (`BUG-139`),** and on a television a film
  whose artwork does not load has a tile again, not only a progress bar.

### Added

- **Set your television up from your phone (`FEAT-044`).** Point your phone's camera at the QR code on the
  television and type your playlist, account and Movie Database key there instead of with the remote. The page
  comes from the television itself over your home network. Nothing goes through a server, the page stops
  working as soon as you have saved, and what you type is sealed with a key that is only in the code.
- **Your phone can be the remote (`FEAT-046`).** Settings, *Phone as a remote*, turns your Android
  phone into a Bluetooth remote and keyboard for an LG, a Samsung, an Android TV or anything else
  that takes a Bluetooth keyboard. Type a long address on the phone and it lands in the field on the
  television. Nothing is installed on the television. New in this release and not yet tried on many
  sets, so tell us about yours.
- **Quiblo for computers, LG and Samsung televisions (`FEAT-045`).** The television app again, with
  the same screens, built for everything that is not Android and driven with four arrows, OK and
  Back. **These are previews.** Nobody on this project owns an LG or a Samsung, so neither has run
  on a real one yet: if you have one, we would like to hear.
- **Quiblo for Windows, macOS and Linux (`FEAT-047`).** Installed like any other program, with
  nothing to host. Scan the QR code on its screen and your phone fills in your account, or becomes
  its remote, in the phone's own browser with nothing to install.
- **A package for LG televisions (`FEAT-048`), as a preview.** An `.ipk` for sets from 2020 on, on
  the releases page. It is installed in LG's developer mode, and `web/webos/README.md` has the
  steps.
- **A package for Samsung televisions (`FEAT-049`), as a preview.** A `.wgt` for sets from 2020 on,
  on the releases page. Samsung wants every app signed with your own certificate, and
  `web/tizen/README.md` has the steps.

## 0.37.0

### Added

- **The phone has a Home, like the television's.** It is the first tab and where the app now
  opens. Across the top, featured titles from your own catalogue, with their picture, score and
  plot; swipe between them, tap Play or the heart, or shuffle for five more. Under them, what you
  were halfway through, then the television's shelves: *Popular Movies* and *Popular Series* — what
  the world is watching, of what your provider carries, numbered — *Recently Added*, and *You May
  Like*, which says under each title what you watched that put it there. A popular title your
  provider does not carry keeps its place and says *Not available yet* when tapped. Shelves that
  need The Movie Database only appear once you have added a key, and a shelf with nothing on it is
  not drawn. Home cannot be hidden; Live, Movies, Series and Favourites still can, and the tab
  names shrink a touch rather than get cut off on a narrow phone (FEAT-043).

## 0.36.2

### Fixed

- **What your provider published today is in the app today.** The catalogue was only re-read every
  four days, so a new episode or a new film could take that long to appear unless you found the
  refresh button in Sources. Quiblo now asks every provider what is new each time it is opened,
  while the splash is on screen. If the answer comes quickly the app opens already up to date; on
  a very large account it opens after five seconds at most and the new titles arrive a moment
  later. Nothing is lost by it: favourites, Continue Watching and the order of Recently Added are
  kept, and when there is nothing new, nothing is touched. Coming back to an app you left open
  asks too, if it has been more than a quarter of an hour, so a television left on Quiblo
  overnight is up to date when you pick up the remote (BUG-069).
- **A film you backed out of no longer starts playing behind the catalogue.** Pressing back while
  a film was still opening could leave its sound running under whatever you did next, with no
  screen to stop it from. The same happened if you pressed Home at that moment, or picked a
  subtitle and left before it loaded. And of two channels pressed quickly, the second now always
  wins (BUG-070).

## 0.36.1

### Changed

- **Choosing who is watching on the phone now looks like the television.** Round tiles for each
  profile, then *Add profile*, then *Guest*, centred under one question. Adding somebody is a step
  of its own: type a name and pick one of twelve faces made from it, the same twelve the television
  offers for that name. Renaming a profile or changing its face offers the same faces. The old
  symbols (a star, a paw, a rocket…) are no longer offered, but a profile that has one keeps it.

### Fixed

- **No more text standing one letter to a line on the phone.** *Get a key* in Settings → Film
  information ran down the edge of the card, and in portrait the player's title ran from the top of
  the screen to the bottom. Buttons that do not fit now move to the next line. In portrait the
  player's buttons sit on their own line under a title of up to two lines. Profile, backup,
  category and series buttons wrap the same way at large font sizes.
- **The player's buttons no longer hide under the lock** when the lock is moved to the right.

## 0.36.0

### Changed

- **The phone now looks like the television.** The same ink background, warm white text and one
  amber light; titles, tabs and headings in Outfit, the television's typeface.
- **A new bar across the top of the phone.** The logo comes first, with Settings and your own
  profile face at the other end. Tap the face to switch who is watching.
- **A new tab bar at the bottom.** It floats over the catalogue, and one soft pill slides to the
  tab you choose, as on the television.
- **The room is lit.** When nothing on screen has colours to give, a slow glow drifts behind the
  catalogue, the same light the television's search screen has. Touching a poster lights the room
  from that poster.
- **Posters lift when you touch them.** They rise towards you with a thin frame and settle back
  when you let go, the television's focus movement made for a finger. Titles now sit under the
  poster instead of over it.
- **Search glows while it waits.** A light travels round the edge of the search box until you
  start typing, as it does on the television.
- **The app's own colours are now the default on Android 12 and later.** Colours taken from your
  wallpaper replaced the brand's amber, so they are now off unless you switch them on in
  Settings → Appearance.

### Fixed

- **The first screens on the phone are readable on the new dark look (`BUG-067`).** A fresh install
  opened on an empty dark page with only a *Next* button: the words of the first-launch screens,
  and the title of the profile chooser after them, were drawn black on ink. They are now the same
  warm white as the rest of the app, and no longer sit under the status bar.
- **An episode the provider answers with nothing is asked again, and is no longer called a format
  Quiblo cannot play (`BUG-066`).** A provider sometimes answers a film or an episode with an empty
  reply — when the account's one screen is still counted, or when the file is not really there.
  Quiblo read that as an unknown format and never asked again. It is now retried twice, and if it
  still fails the screen says the provider refused.

## 0.34.1

### Fixed

- **Walking the bar on the television no longer drops you into the search box.** Going right
  from Home onto Search and pressing right again now moves on to Live and Movies, as it should,
  instead of putting the remote in the search field.

## 0.34.0

### Changed

- **A new bar across the top on the television.** The logo comes first, then Home, Search, Live,
  Movies, Series and Favourites as words. One soft pill slides to the selected tab and lifts while
  the remote is on the bar. Back now comes to rest on Home, where the app opens.
- **Search keeps the field at the top left.** The logo and the field in the middle of the screen
  are gone. **Include TV** is there on every search now, so live channels can be hidden without
  opening Advanced.
- **The name is drawn on the mark's grid.** Its q, b and o are small screens like the mark, on the
  intro, the bar and the TV banner.

## 0.33.0

### Changed

- **A new look for Quiblo.** The mark is now a television screen whose corner turns into the tail
  of a Q, in place of the ring and play button that read as a magnifying glass. The name is
  written in lowercase in Outfit, and the colours are ink, warm white and one warm amber light
  where the indigo and purple were. New launcher icons on phone and TV, including themed icons,
  and a new Android TV banner.
- **The intro flies into the app.** The mark draws itself, lands on one hit with the light coming
  on inside it, and the camera dives through the screen into the catalogue — the real one,
  already drawn behind it. On a slow start it holds on the glowing mark until the catalogue is
  ready. The sound is new and is written to the picture: it is never cut off, because its second
  half plays when the dive does.

## 0.32.0

### Changed

- **The cover above Movies and Series stands in the corner of the screen.** It used to float inside
  its banner, faded on all four sides, and still read as a rectangle — worse while a new one was
  loading. It now sits in the top right of the screen, under the tabs, with only the left and the
  bottom fading away, and a new title's picture dissolves in once it has loaded rather than before.

### Fixed

- **Posters whose link is dead now show the TMDB poster.** A provider's artwork link that would not
  load left a grey box, because a link that existed always won over the poster the metadata service
  had already found. The tile now falls back to that poster when the provider's will not load, and
  remembers the dead link for the session. The detail screens do the same.
- **"Reload info" shows the poster it finds.** It fetched a fresh TMDB poster and then kept showing
  the provider's broken one; it now tries every picture again and lands on one that loads.

## 0.31.0

### Changed

- **The focus frame is thinner and glides.** It used to stop and start on every press when the
  remote was held; it now carries its speed from one poster to the next as one movement.
- **The cover above Movies and Series has no edges.** It runs past its banner up under the tabs and
  out to the edge of the screen, fading away on every side like a cloud, and most of all on the left
  where the title and plot are written.
- **Rows glide.** Moving left and right used to snap the row a whole poster at a time; it now
  glides there, and holding the remote is one smooth run.
- **The numbers on the popular rows are bigger and part of the poster.** Each figure is larger,
  outlined, and tucked under the edge of its cover instead of standing beside it.

## 0.30.0

### Added

- **Focus slides from poster to poster on the television.** The white frame round the focused
  poster used to vanish from one and appear on the next. It now travels there, along a row and
  between rows, while the poster still grows as before.
- **A preview of the focused title above Movies and Series.** Its picture on the right, fading in
  from the middle, and its name, year, age rating, score and plot on the left. The shelves move
  down to make room. The plot is asked for only once you rest on a title, so walking a row costs
  nothing.

### Changed

- **The light around the picture drifts slowly now, the way YouTube's does.** It used to follow
  every cut within a third of a second, which made the black bars flicker. It now takes a couple
  of seconds to settle into the colours of the scene.

### Fixed

- **Films and episodes no longer stutter after a skip or when resumed (`BUG-065`).** A film played
  from its start was smooth, and the same film after skipping, or picked up from the middle,
  dropped frames for as long as it played. Skips and resumes now land on a keyframe — the next one
  going forward, the one before going back or resuming — so the picture starts the way it does
  from the beginning.

## 0.29.0

### Added

- **The television switches to the film's frame rate (`FEAT-041`).** A 24 frames-a-second film on a
  60 Hz screen holds its frames for two refreshes and then three, and that uneven beat shows as a
  stutter on every pan, even with no frame dropped. While something plays, the television now moves
  to a refresh rate the film divides evenly — 24 Hz for a film, 50 Hz for a 25 fps channel — and
  back when you leave. The screen may go black for a moment as it switches. On by default; Settings →
  Match frame rate turns it off. Playback info now lists the refresh rates your screen offers,
  shows how evenly frames reach the screen (the gap between them, and how much it wanders), and says
  why each decoder was started.

## 0.28.1

### Fixed

- **The second film on the television no longer plays at a low frame rate (`BUG-064`).** Found
  with the new playback info: after backing out of a film and playing another, the television
  dropped about one frame in five for as long as it played, until the app was force-closed. Leaving
  a film used to pause the player and keep it, and the next film played on that kept player.
  Leaving a film now lets the player go, and every film starts on a fresh one; Resume still picks
  up where you were. Playback info now also shows how many items the player has played, keeps
  showing the decoder in use, and reads the screen's refresh rate live.

## 0.28.0

### Added

- **Playback info, for when something plays badly (`FEAT-040`).** A new button in the player — the
  top bar on the phone, the end of the options row on the television — opens a see-through panel
  over the video with everything the player knows: the decoder in use and whether it is hardware or
  software, frames shown and dropped each second, how much is buffered, how fast data is arriving,
  every automatic retry and reload, and the screen's refresh rate against the film's frame rate.
  What would explain a stutter is in amber. It is meant to be screenshotted for a bug report, and
  it never shows a stream's address or an account.

## 0.27.4

### Fixed

- **Favourites show up on the phone again (#91).** Marking a film, a series or a channel as a
  favourite saved it, but the phone's Favourites tab drew an empty grid: since the catalogue
  screens moved to paging, that tab was handed the paged list, which is empty for everything but
  the catalogue. It now gets its own list. The television was not affected.
- **Search and the grid switch are visible in the dark theme again (#90).** On the phone, icons
  nothing else coloured were drawn black over the dark background — Search most noticeably —
  since the app's background was opened up for the ambient light behind detail screens. They now
  take the theme's own text colour, as everything else does. The light theme was not affected.

## 0.27.3

### Fixed

- **A film that stutters after a skip forward or back recovers on its own (`BUG-063`).** On some
  films, a seek left the picture playing at a fraction of its rate for as long as it was watched.
  Quiblo now watches how many frames are being dropped, and a film or an episode that drops a
  quarter of them for six seconds is loaded again from the same moment, with a fresh decoder and a
  fresh connection — at most twice, so a film the device cannot play smoothly is left to play.
  **HEVC, VP9, AV1 and Dolby Vision no longer slip onto the slow software decoder.** When the
  television's hardware decoder was not free at that instant, the film was handed to the CPU
  without a word. It is now tried again first, and software is only used if it fails twice.

## 0.27.2

### Fixed

- **A film or an episode that is slow to start is no longer given up on after twelve seconds
  (`BUG-062`).** On a panel slow to answer, most films ended on *Not sure* with `no engine error
  (load timed out) · data received`: the server was sending, and Quiblo stopped waiting before the
  film could begin. A film that is still receiving data is now waited for, up to forty seconds, and
  one whose server sends the start and then goes quiet is loaded again once, from the same moment.
  Live channels, and anything that sends nothing at all, still fail at twelve seconds. **After a
  timeout, *Try again* works.** The load given up on used to keep running behind the error, holding
  the account's screen, and *Try again* left it to carry on; it is now closed when the error is shown.

## 0.27.1

### Fixed

- **0.27.0 no longer gets stuck on an empty "who is watching" screen (`BUG-061`).** Upgrading to
  0.27.0 rewrites every stored Xtream address so the password is no longer kept inside it
  (`BUG-041`), and it did that one row at a time with nothing to look each row up by. On a real
  Xtream catalogue, with tens of thousands of channels and films, the upgrade took minutes to hours.
  Until it finished, every screen waited: the chooser showed no profiles and could not be passed,
  and closing the app started the upgrade again from the beginning. It now takes seconds, and
  nothing about the result changes — every profile, favourite and resume point is where it was.
  **The update offer now appears on the chooser too, on both apps.** It used to be shown only
  after a profile was picked, so a viewer stuck on the chooser was never offered the fix.

## 0.27.0

### Added

- **When a stream fails, Quiblo says whose side the problem is on (`FEAT-035`).** Every failure
  used to be described in terms of "this stream", in the same words whether the subscription had
  ended, the provider's server was down, or Quiblo had a bug — so a viewer could not tell whom to
  call. The error screen now appears as before, says *Checking why…*, and then names the side —
  **your connection**, **your subscription**, **your provider** or **Quiblo** — with one sentence and
  one thing to do: *Your subscription ended on 2 October*, *Your account is already in use on 2 of
  2 allowed screens*, *Your provider's server is not responding*. To find out, Quiblo asks the
  provider about the account once, at most once a minute. **It never guesses:** when the evidence
  does not settle it, it says *Not sure* and shows what it found. Underneath is one line of
  technical detail for a report — the host and never the username, password or path — with **Copy
  details** on the phone, and the last twenty are kept in memory under Settings → App → Playback
  log on both apps.
- **Profiles can be deleted, renamed and given a new face, on both apps (`FEAT-039`).** Deleting a
  profile was built and never reachable — no screen on either app offered it. Settings → Profile now
  has **Manage profiles**: every named profile, each with its name, its face and **Delete**, which
  asks first and says what goes with it. The same is under a long press on a profile in the
  chooser — on the television, hold OK or press Menu. A guest is not listed anywhere: it ends by
  leaving.
- **A profile can be renamed, and its face changed, without losing anything (`FEAT-038`).** The
  name was fixed when the profile was made, so a typo typed on a remote — or a child's profile that
  had grown up — could only be fixed by deleting the profile and making it again, which took its
  favourites, its place in every film and its settings with it. Renaming keeps all of that, and the
  new name shows everywhere at once. A guest is not renamed: it ends by leaving.
- **An account whose subscription date has passed is recognised as expired** even when the panel
  still calls it active, which many do. A refresh now says so instead of loading a catalogue that
  will not play.

### Changed

- **A source can be edited — its name, address, username and password — without losing anything
  (`BUG-042`).** Providers change their server addresses and passwords, and the only way to tell
  Quiblo was to delete the source and add it again, which deleted every favourite and every place
  in a film along with it. Sources now have **Edit**. The password field starts empty and leaving it
  empty keeps the current one, which is never shown. If the provider does not accept the change,
  nothing is changed.

### Security

- **Your Xtream password is no longer stored in plain text (`BUG-041`).** It was meant to live only
  in the encrypted store, and it did — but it was also written into the database inside the address
  of every channel, film and episode, and from there into your watch history and your backups. What
  is stored now names the stream and nothing else; the address with your password in it is put
  together at the moment something plays, and kept only in memory. Updating rewrites what older
  versions stored, and your place in every series is kept.

### Fixed

- **A film no longer stops because its subtitle link is broken (`BUG-045`).** Providers often list
  subtitles whose links no longer work, and turning one on — or having captions switched on in your
  device's accessibility settings — stopped the whole film with *no longer available*, though the
  film itself was fine. Quiblo now fetches a provider's subtitle when you choose it, and shows it
  once it has arrived, a second later, from the same moment. One that cannot be fetched is marked
  *unavailable* in Subtitles and the film plays on; if a subtitle still fails while it is showing,
  Quiblo switches subtitles off and carries on instead of stopping.
- **Playlist entries that are HLS without saying so in the address now play (`BUG-044`).** An M3U
  entry such as `…/play.php?file=index.m3u8`, `…/stream?output=m3u8` or a path with no extension
  at all failed with *a format Quiblo cannot play*, while the same address played in VLC or mpv.
  Quiblo only recognised HLS by an address ending in `.m3u8`. It now also sees it anywhere in the
  query, and when an address gives no hint and the stream is not a format it recognises, it tries
  once more as HLS before giving up, within the same fifteen seconds.
- **Live channels play on accounts that only allow HLS, and use HLS where they can (`BUG-043`).**
  Every live channel was asked for as a raw `.ts` stream, so an account whose provider allows only
  HLS could not play a single one. Quiblo now reads which formats your account may use and asks for
  HLS when it is allowed — the steadier of the two on a phone — and TS otherwise. Each Xtream source
  has a **Live channels** setting (Automatic, HLS or TS) for the provider that says one thing and
  serves another.
- **Deleting a profile, or ending a guest session, deletes everything it kept (`BUG-040`).** Its
  favourites and its place in films went with it; its "not for me" marks, its remembered For You
  rows and every setting it had chosen did not. For a guest that broke the one promise guest makes —
  that nothing outlives the session. All of it now goes, and settings left behind by profiles
  deleted before this version are cleared the next time the app opens. Nobody else's are touched.
- **A live channel you are not watching no longer holds your account's connection (`BUG-037`).** A
  paused channel kept downloading, so sending the app to the background, switching the television
  to another input, or backing out of the player on the television left it holding a connection —
  and on an account allowed one screen, every other device was refused for as long as it sat there.
  A live channel is now let go of when you stop watching it and started again, at live, when you
  come back. Changing channel closes the old connection before opening the new one. Films and
  episodes still pause and keep their place.
- **A live channel that falls behind no longer fails after three reconnects (`BUG-036`).** After a
  pause, a stall or a trip to the home screen, a live HLS channel asks for a moment its playlist has
  already dropped. Quiblo kept asking for that same moment — three times, and then an error — and
  pressing Try again asked once more. It now jumps to live, which is the only place a live channel
  can resume from, and does not count that as a failure.
- **A stream the provider refuses is asked again, and is no longer called "no longer available"
  (`BUG-034`).** Every refusal a server can give — a rejected password, a connection limit, an
  overloaded panel — was reported in the same words as a channel that had been taken down, and was
  never tried again. The commonest of them is a panel that has not yet released the account's one
  connection after a channel change, and two seconds later it would have played. A refusal before
  the first frame is now tried twice more, inside the same fifteen seconds a dead stream has always
  been given, and only a 404 says the stream is gone. A rejected password says so. A host that does
  not exist says it could not be reached, which it never did before.

## 0.26.3

### Fixed

- **The scheduled sync no longer collapses a whole catalogue into one category (`BUG-033`).** A
  category list that failed to load was treated as an optional loss: every channel, film and
  series was then stored as `__ungrouped__`, the sync reported success, and it wrote that over a
  catalogue that had been grouped correctly — visible to a household as everything they own in one
  heap, recoverable only by refreshing by hand. Categories are the `groupTitle` on each row and
  nothing else, so there was nothing left to recover from. A category list that fails now fails the
  whole refresh, which leaves the stored catalogue exactly as it was. An account that carries no
  films is unaffected, because an empty list needs no grouping.

## 0.26.2

### Fixed

- **Back hides the television player controls again when they are focused (`BUG-032`).**
  First Back closes what is on top (track menu, then controls, then the next-episode
  offer); second Back leaves playback. Some remotes only deliver Back as a key to the
  focused button, so hide now runs from that path as well as from `BackHandler`, and
  focus repair stands down before the controls tear down so it cannot fight the hide.

## 0.26.1

### Changed

- **The television's launch screen is the loading, rather than something in front of it.** It ran for a fixed five seconds and the catalogue was opened afterwards, so a viewer paid twice: the mark, and then a spinner over a database being read for the first time since the box was switched on. The same seconds now warm what the first screen reads, and the mark leaves as soon as that is done — never before a second and a half, never after five. Switching profile warms it again, because every catalogue query is filtered by who is watching.
- **A tab you come back to does not read the catalogue again.** Only the tab on screen is drawn, and a feed stopped reading five seconds after being left — so a minute in Movies and a press of Home meant paying for the Home query from cold. Feeds now keep their answer for five minutes.
- **The merged grid fits more posters across.** It drew the shelves' poster width, which is chosen for a row that is walked sideways. A grid is asked "what is in here", so the tiles are smaller: seven across a television panel where there were five.

### Fixed

- **The merged grid says it is loading instead of saying the catalogue is empty.** With shelves merged into one grid, Movies and Series opened on *Nothing here yet* and filled in only if you left the tab and came back. The screen was reading a loading flag that belongs to the categories and the ratings, not to the paged grid, and that flag goes false long before the first page of titles arrives. It now reads the grid's own state: a spinner while the first page is being read, and — new — a *Try again* the remote can reach when the read fails, instead of a catalogue of thirty thousand films described as empty.
- **A poster left blank by a failed lookup is asked about again.** A film with no cover of its own gets one from the Movie Database, and a screen remembers which tiles it has asked about so that scrolling does not ask twice. A rate limit or a dropped connection was remembered as though it were an answer, so one bad moment left a tile blank for the rest of the session while the very same title opened with a cover on its own screen — which fetches for itself. A refusal is no longer mistaken for "there is nothing".
- **The heart on the television's hero slider fills when you press it.** The slider holds the five titles it chose, so the favourite state on those copies was as old as the choice: the press wrote the favourite and nothing on screen moved. The hearts now follow the favourites themselves. The control has also lost its plate and its border — it is the heart, which grows and brightens when the remote reaches it.

## 0.26.0

### Added

- **Settings are yours, not the television's.** Every setting a person chooses — theme, playback tuning, subtitle style, hidden writing systems, channel logos, the merge settings, which tabs you see and which shelves you have hidden — now belongs to the profile that chose it, and switching profile redraws the app immediately. The settings screen is in two halves so it says which is which: **Profile** for what you chose, **App** for the television itself — sources, the Movie Database key, backup and updates. Everything already configured is shown to every profile, so nothing changes until somebody changes it.
- **Hide the tabs you never use.** Live, Movies, Series and Favourites can each be switched off in Settings, per profile. An M3U with no films no longer shows a Movies tab that opens on nothing. Search, Sources and the television's Home stay, and the last visible tab cannot be turned off.
- **One grid instead of shelves.** A second switch beside *Merge duplicate titles*: providers file the same film under `FILMS HD`, `FILMS 4K` and `FILMS AR`, so merging the copies still left it reachable from three shelves. Turn this on and the shelves go, leaving one grid of everything.
- **The app tells you when there is a newer version.** Quiblo is installed from an APK and has no store behind it, so a build eight months old had no way of saying so. It now asks its own releases page once each time it opens and offers *Update now* or *Later*. The television downloads and verifies the release exactly as the button in Settings does; the phone opens the releases page. **It says nothing at all** unless there is something newer — not "up to date", not "could not reach". One switch in Settings turns the whole thing off, and off means no request is made.

### Fixed

- **Hiding a category now hides it.** Switching a category off removed it from the category list and from search, and left every title in it sitting in the catalogue — in the phone's grid, in the television's rows and in Recently Added. The browse queries never looked at the setting at all. They do now, and hidden shelves are hidden everywhere except Favourites, where something you picked by hand is never removed.
- **A film or series screen on the television is lit again.** The ambient light belonged to the shell, and the shell is taken down whenever a detail screen opens over it — so the two screens with the best artwork in the app were the two that stayed black. The light moved up a level and covers everything the app can show.
- **The favourite control on the television's hero slider is no longer red.** A filled icon, a red tint, a red panel and a red border all said the same thing four times, in the one colour a television uses for errors. The heart is filled when a title is a favourite and hollow when it is not, and the chrome around it follows focus like every other control on that row.
- **Search result headings stay on screen on a real television panel.** *Live*, *Movies* and *Series* were there on a phone and on the emulator and gone on the television: the poster row was a fixed size, so on a shorter panel it did not fit under the search field and the list scrolled the heading away. The tiles are now sized from the room the row is actually given.

## 0.25.1

### Fixed

- **Merging duplicate titles no longer stops the Live, Movies and Series tabs from loading.** The merge asked one question per row — *is this the provider's first listing of its identity?* — with no index to order it by, so the database sorted each group of same-named rows once for every row in that group. Four copies of a film cost nothing; the thousand separator rows a panel pads its live list with cost seconds each time anything changed. The index that fixes it takes a query that ran for 6.7 seconds down to 21 milliseconds over the same catalogue.
- **A merged title's copies are labelled without a stray bracket.** A provider that writes the year one way in one listing and another way in the next left the chips reading `2009) HD`: the shared beginning was cut in the middle of `(2009)` and only the opening bracket was tidied away. Brackets left without their partner are now dropped, so the chip reads `2009 HD`.
- **The television's poster rows follow the merge setting, like everything beside them.** They were the one catalogue list left out of it, so a shelf whose count had merged four copies of a film into one still drew all four underneath.
- **The ambient light on a film or series screen fills the screen instead of stopping in a hard edge.** It was painted by the detail screen, which is drawn inside the shell's padding, so the light was inset on every side with plain surface colour around it — a lit rectangle rather than a lit room. The shell paints it now, on both the phone and the television, which is where the television's other screens already had it.

## 0.25.0

### Added

- **Merge duplicate titles, in Settings.** A provider that lists one film in SD, HD, FHD and 4K sends four rows; turn this on and the catalogue, the search results, the recently-added row and the category counts show it once. The copies that were folded away are offered on the film's or series' own screen, so switching to the 4K one is a press. Off by default, because merging hides rows a provider sent.
- **First launch asks for a Movie Database key, and offers to open the page that makes one.** A fourth page after the playlist, skippable in one press: nothing on screen said a key existed, so anybody who never opened Settings never found out why their films had no posters. Settings has the same *Get a key* button on both the phone and the television.
- **Advanced search on the television filters by year.** The Years chip beside Genres lists every year the app has metadata for, newest first, and narrows films and series to it — on its own or together with a genre. It shares the one chip strip rather than taking a row of its own, because a second row is what pushes a focused result off the bottom of the screen.

### Changed

- **Hiding, renaming and reordering categories now belongs to the profile that did it.** One person hiding the adult shelves, or renaming one into their own language, used to decide it for everybody on the device. Everything that existed is copied to every profile on upgrade, so nobody's list changes; they go their own way from there. Switching profile redraws the shelves immediately.
- **The launch screen, the ambient light and the brand mark are one implementation each, shared by the phone and the television.** They were a copy each, which is how the television's mark came to be drawn wrong while the phone's was right.

### Fixed

- **The button that changes the featured titles is back on the television home screen.** It was removed while the hero slider was being tidied and the code behind it was left in place, so the slider offered whatever five titles it had picked and no way to ask for five more.
- **The launch screen no longer plays again every time the screen rotates.** Rotating a phone, or changing the theme, recreates the app's window; the splash treated that as a fresh start and put five seconds in front of an app the viewer was already inside.
- **The Quiblo mark on the launch screen is the app's own mark again.** Both launch screens had drawn a hand-made copy of it with the ring, the tail and the play triangle in the wrong places.
- **The television build is a megabyte smaller.** It shipped the launch sound twice — once compressed, once not.

## 0.24.0

### Added

- **TV UI Improvements and Polish.** Outlined rating thumbs when unselected, dedicated icon-only action buttons for start-over and remove-history across Movie and Series detail screens.
- **Series Detail Auto-Scroll & Season Selector.** Enhanced Android TV series screen with automatic header scrolling on focus and refined season row navigation.
- **Compact TV Search Bar.** Optical centering and compact filter spacing for fast D-pad searching on television screens.

### Fixed

- **TV Tab Order & Remote Navigation.** Aligned `TvTab` enum order (Search, For You, Live, Movies, Series, Favourites) and updated verification tests.
- **Code Quality & Complexity.** Refactored `DetailButton` and `Loaded` composables in TV UI to comply with detekt cyclomatic complexity rules.

## 0.23.0

### Added

- **Cinematic TV splash screen with audio sting and Netflix-style zoom.** An animated 5-second launch screen with pure white branding, orbiting ambient light, and a high-impact zoom-through synchronized to the audio crescendo.
- **Dedicated TV splash screen component.** Separated the TV launch screen into its own dedicated package (`dev.quiblo.tv.ui.splash`) for fine-grained television tuning.

### Fixed

- **TV tab ordering and remote navigation.** Restored the Live and For You tab order on Android TV.
- **TV search and detail screen polish.** Refined search bar layout with compact spacing, icon-based detail action buttons, and automatic header scrolling on series detail views.

## 0.21.0

### Added

- **Animated branding splash screen with version indicator.** A glowing, animated launch screen with the signature Quiblo mark, title, tagline, and version number positioned at the bottom right welcomes viewers before smoothly transitioning into the app.
- **Ambient lighting backdrop on movie and series detail screens.** Detail screens for films and television series now extract ambient color accents from poster artwork and softly project them onto the background for an immersive cinematic backdrop on both TV and mobile.
- **A featured hero slider on Android TV with D-pad navigation.** The TV browse home features a full-bleed hero slider with a 6-step D-pad navigation flow across top controls, play, in-slider favorites, and slide pagination indicators.
- **Toggle favorites directly from the TV hero slider.** A heart button beside the play button allows adding or removing featured movies and series from your favorites without leaving the hero banner.
- **High-resolution backdrops and artwork.** Movie and series backdrop images are upgraded to full resolution and posters to high-definition formats for sharp display on large television screens.

### Changed

- **Polished TV home screen layout and styling.** Content shelves are ordered (Popular Movies, Popular Series, Recently Added, You May Like) with title-cased headings, and a subtle dark gradient scrim keeps top bar navigation clear over full-bleed backdrops.

## 0.20.2

### Fixed

- **Pressing back in the player exits playback immediately.** The player controls no longer intercept the back button to only hide themselves, so backing out of a stream returns you straight to the previous screen without requiring multiple back presses.

## 0.20.1

### Fixed

- **Backing out of a film puts you back on the tile you opened it from.** The television used to
  land you at the top of the catalogue, so finding your place again meant scrolling the row you
  had just been in. Every tab keeps its own place too, and switching between them no longer
  snatches the remote off the tab bar.
- **The remote can no longer be left on nothing inside the player.** The controls arrive with the
  stream — the seek buttons, the timeline, the subtitle button — so a button could disappear from
  under the cursor and leave presses going nowhere. The player insists on holding focus, and asks
  again the moment nothing inside the controls has it.
- **Scrubbing the timeline shows you where you are going.** The mark has a handle, and it sits in
  a lane of its own so the buttons underneath do not shift as it grows.
- **A focused search result is no longer sliced along its title.** The room a tile reserves to
  grow into now belongs to the tile itself, so the list brings all of it into view instead of
  stopping ten millimetres short.
- **"You may like" appears for people who star titles and finish none of them.** A favourite is
  evidence about your taste, and the row now treats it as such — a starred film nobody has played
  is a reason to suggest something in its own right.

### Changed

- **Advanced search can look at live channels from the search screen.** It is a switch beside the
  field, rather than a setting two screens away.
- **Include hidden is a switch, not a chip.** It sits beside the field instead of behind the
  suggestions, and the sentence saying what is being searched moves under the field, where it is
  read.
- **A genre chip chooses, and Clear unchooses.** Pressing a chip a second time no longer takes it
  off, which made a list of chips behave differently depending on where you had been.

## 0.20.0

### Added

- **The television asks for your playlist on the first screen, instead of leaving you to find
  it.** Setting Quiblo up used to end at the terms and drop you into an app with nothing in it,
  where the next thing to do was four presses deep in Settings. There is a third page now: add
  the playlist or account you already have and it loads before the app opens, or skip it and do
  it later. If the playlist will not load, it says so and offers to try again — rather than
  letting you in and leaving you to work out that nothing arrived.
- **You can drag the film's timeline with the remote.** The progress bar takes focus now, one
  press below play and pause. Left and right move a mark along it and **the presses stack**: six
  presses are one jump of six, made half a second after you stop, instead of six separate jumps
  and six re-buffers. Hold a direction and it speeds up, so crossing a two-hour film takes a few
  seconds — while the first few presses are still worth exactly the skip interval you chose in
  Settings, because that is what a small correction is for. Live channels have no timeline, since
  there is nothing to move through.
- **The television can tell you when there is a newer Quiblo, and fetch it.** A television has no
  store to update this app from, so Settings → About now has a **Check now** button. It looks at
  this project's own releases page, tells you if a newer version is there, downloads it, and
  **checks it against the published checksum before offering to install it** — a download that
  does not match is deleted rather than handed to the installer. Your set still asks its own
  permission before anything is installed, and if it refuses outright, the file is downloaded and
  named so you can install it from a file manager. **Nothing is checked unless you press the
  button**: Quiblo does not look at anything on its own, and that has not changed.
- **You may like actually looks at what you watched.** It scored on genre and nothing else, which
  is why watching One Piece produced The Boys, The Umbrella Academy and a dubbed Arabic family
  drama: at the level of "series, Action & Adventure" those are the same thing. It now weighs
  thirteen things — including whether something is **anime** rather than merely animated, what
  language it was made in, the words in its description, how many times you watched it, at what
  hour, whether you searched for it or took it off a shelf, whether it is a favourite, and what you
  said about it. Each of your strongest few titles proposes its own four, so somebody who watches
  anime and one cookery programme gets suggestions from both rather than from the average of them.
- **And it waits until it has something to say.** Below five titles watched, three of them most of
  the way through, the row is not drawn at all. One thing watched cannot produce four honest
  suggestions, and a confident wrong answer is worse than no answer.
- **You can say what you thought.** A thumbs up and a thumbs down on every film and series, on both
  apps. Pressing the lit one again takes it back. A thumbs down stops that title suggesting
  anything and stops it being suggested; a thumbs up makes it count for more. Nothing leaves the
  device — there is nowhere for it to go.
- **Quiblo keeps your catalogue up to date on its own.** Until now the only way a new film reached
  the app was somebody opening Settings and pressing Refresh, so "Recently added" was really
  answering "what has your provider added since you last thought to check". It now syncs every four
  days in the background, and it *merges* rather than rebuilding: a title that is still there keeps
  its place and the date it first appeared, a title that has just arrived is dated now, and one your
  provider has dropped goes. That last part is what gives an M3U playlist a recently-added row at
  all — an M3U carries no dates, so the only honest answer is when Quiblo first saw it.
- **And it checks what is popular every forty hours.** That check used to happen only when you
  opened For You, which made "what is popular now" a question about how often you opened a tab. It
  still costs at most two requests in that window, and still nothing at all without your own Movie
  Database key.
- **You can put your categories in your own order.** Settings has had "hide" and "rename" since it
  had a category list; it now has move up and move down as well, on the phone and on the
  television. The order you set is the order Live, Movies, Series and Favourites draw their rows
  in, on both apps. Categories you have not moved stay in your provider's own order, behind the
  ones you have — so ordering three shelves out of ninety moves three shelves and leaves the rest
  alone. Your order survives a refresh, because it is stored against your provider's own name for
  the category rather than against anything that gets renumbered.
- **Now popular is two rows, and each is a top ten.** Films and series came from two different
  lists and were drawn as one row of five and five, numbered 1 to 5 twice with a badge to tell the
  halves apart. They are now **Popular films** and **Popular series**, ten each, numbered once, and
  the number stands beside the poster where you can read it from the sofa.
- **A popular title your provider does not carry now says so instead of disappearing.** The row
  used to quietly drop them, so a top ten arrived with four films in it and no way to tell whether
  the other six were unpopular or simply absent from your account. Every place is filled: an
  unavailable title keeps its number, shows its poster dimmed with an "Unavailable" mark, and says
  **Not available yet** under it when you press it. Nothing is fetched for it and nothing tries to
  play. As before, none of this exists at all without your own Movie Database key.

### Changed

- **The playlist screen sits in the middle of the television, and Save is lit like Search.** It
  started at the left edge and ran to some fraction of whatever panel it found itself on, which on
  a fifty-inch set meant a form full of long URLs pressed against the bezel with half the screen
  empty beside it. It is a centred column now. Save carries the same travelling light that Search
  and Play have — dimmer than Search's, because Search is the only thing on its screen and Save
  sits beside a form you are still filling in.
- **Search's light now fills the screen like every other tab's.** It was drawn on the search
  screen rather than behind the whole app, so it stopped dead at the margins and left a dark band
  under the tab bar — a lit rectangle on a dark screen rather than light in a room. It reaches all
  four corners and passes behind the bar now, exactly as the light from a poster does.
- **For You draws last night's rows the moment it opens.** Now popular and You may like were both
  worked out from scratch every time the tab was opened — a whole catalogue matched against a
  popular list, and a scoring pass over every film and series you have — while you watched an empty
  shelf. Both are remembered now and drawn straight away, then quietly brought up to date behind
  what is on screen. They are remembered per profile, so nobody sees anybody else's.
- **You may like grows rather than reshuffling.** The same viewing scored twice a fortnight apart
  gives mostly the same titles in a different order, and a shelf that rearranges itself for no
  visible reason is one nobody learns the shape of. What is there stays where it is and new
  suggestions arrive on the end. Two things do leave it: a suggestion whose cause you have watched
  again since — a second viewing is the strongest thing you can tell it, and it should move that
  title's suggestions rather than leave a fortnight-old answer in front of them — and a suggestion
  your provider no longer carries.
- **Recently Added holds fifteen.** It held forty, which was chosen as more than anyone would walk
  through rather than as an answer to "what is new".
### Fixed

- **"Resume from" is there when you come back.** Watching four minutes of something and pressing
  back regularly gave you a **Play** button, as though you had never opened it — and the only way
  to get the right button was to leave the screen and go back into it. Three things were wrong and
  all three are fixed. The screen asked where you had got to at the same moment the player was
  writing it down, and nothing decided which happened first; it now watches the answer instead of
  asking once, so a position that arrives a moment late still moves the button. On the phone the
  back press that made the position worth saving was also what cancelled the save; it is now
  written somewhere the screen going away cannot reach. And a position is written down every ten
  seconds of playback rather than only when you stop, so a television switched off at the wall or
  an app killed for memory no longer loses everything since you pressed play.
- **A film's details sit in the middle of the television screen.** A series fills the screen with
  its episodes and a film has nothing below its buttons, so a film's details were pressed against
  the top with the whole lower half of the panel empty. A long description still starts at the top
  and scrolls exactly as before.

- **Hiding a writing system now applies to For You as well.** Now popular and You may like were the
  two rows that ignored the setting entirely: hide Arabic, and the catalogue, the search results and
  Recently Added would all respect it while those two carried on proposing Arabic titles. They were
  the worst two rows to get it wrong in, because they are the ones that offer something you did not
  ask for. Both now honour it. A row can come out shorter than its usual length when a hidden title
  would have filled a place — the alternative was letting the setting decide which titles count as
  popular, which is a different claim entirely.

## 0.19.0

### Added

### Changed

- **The ambient light keeps up with the picture.** It read the screen a little under twice a second
  and then took most of another second to change, so at worst the glow was around two seconds
  behind the frame it came from — near enough to look deliberate, far enough to look like two
  separate things. It now reads four times as often and settles twice as fast, which is close
  enough to read as the picture's own light. A hard cut is still a fade rather than a flash.
- **And the light behind the catalogue keeps up with the remote.** It took most of a second to
  change colour, which was set that way so that holding right along a row would not strobe — but
  nothing is even asked for until the remote has rested on a tile, so there was never a queue of
  colours to strobe between. It now settles as quickly as the player's.
- **Search and Live put out the light the catalogue left on.** The glow behind the app comes from
  whatever poster the remote is resting on, and neither of those screens has one — so arriving at
  either of them left the colours of a film you looked at two tabs ago sitting behind an empty
  search box. They now fade it out on the way in.
- **And Search lights itself instead.** Two soft pools that travel round the screen on the same
  six-second circuit as the highlight going round the search box, turning slowly through the
  colours as they go. It is exactly as bright as a poster's light and it needs nothing from the
  network.
- **Generated profile pictures are faces now.** They were four coloured shapes; they are a face on
  a coloured tile — the same generator library, a different one of its styles. Every profile
  already wearing a generated picture becomes a face the next time the app opens, and it is the
  same face on your phone, on the television, and after a restore, because what is stored is still
  only the seed. Pictures picked from the illustrated set are untouched.
- **Advanced search answers a genre instead of thinking about it.** Filtering by a genre used to
  read every film and series on your account and re-clean all of their titles from scratch — fifty
  thousand of them on a large provider, every single time you pressed a genre, with nothing kept
  between presses. It looked like the app had hung; it was working, extremely hard, on a question
  it had already answered once. Each title's cleaned name is now worked out when your playlist is
  loaded and remembered, so a genre is one indexed lookup.
- **Hiding a writing system no longer costs anything to read.** The same change underneath: which
  scripts a title is written in is worked out once and stored, rather than re-read letter by letter
  for every row of every screen, every time the screen changes. Movies, Series and Live all draw
  sooner for it, and a title you have hidden is no longer fetched from the database only to be
  thrown away.
- **The "how much of your catalogue is described" figure is counted rather than derived**, which
  was the third thing making the search screen slow to open.
- **Movies, Series and Live load a screenful rather than a catalogue.** Opening a tab used to read
  every single title of that kind out of the database — tens of thousands of rows on a large
  account — build an object for each, and hand the lot to a list that draws about a dozen. It now
  loads pages as you scroll. On the television the poster grid asks for the first forty titles of
  each category, which is what a row can show anyway: nobody presses right forty times.
- **The channel list on the television pages too**, and still asks for the guide of the first ten
  channels the moment it opens, so the list is not blank until you rest on a row.

One consequence worth knowing: pressing a title now hands the player the titles loaded so far to
zap along, rather than every title in the catalogue. The old list was only complete because the
screen was paying to load all of it.

Upgrading keeps your catalogue exactly as it is. The new information is filled in quietly after the
app starts, and until it is, hiding works exactly as it did before — nothing appears or disappears
in the meantime.
- **Back twice on Search closes Quiblo, and it asks first.** Backing out used to hand the press to
  the system, which puts the app in the background rather than closing it — so the next launch
  carried on as whoever was watching last, and there was no way to get the "who is watching"
  screen back. The first press now says "Press back again to close" along the bottom, the second
  closes, and closing forgets who was watching so the next launch asks.

### Fixed

- **Now popular no longer goes missing on the television.** The row is fetched with your Movie
  Database key, and the key is kept encrypted — which means reading it takes a moment. For You
  was built before that moment had passed, found no key, fetched nothing, and had no way to ask
  again for as long as the tab stayed open. It now waits for the key, and a key pasted into
  Settings while the tab is open fills the row straight away instead of waiting for a restart.
- **The settings and profile buttons are highlighted again.** Sometimes the app opened, or came
  back from Settings, with nothing on the top bar lit and the remote apparently doing nothing — the
  selected tab kept its underline, which made it look as though the bar was awake when it was not.
  The app was asking the bar to take focus a moment before the bar existed, and not noticing it had
  been refused. It now asks again until it lands.

## 0.18.0

### Added

- **The television's Recently Added tab is now For You, and holds three rows.** The first is
  Recently Added itself, unchanged. The second, **Now popular**, is what the world is watching of
  the things your own provider actually carries — five films and five series, numbered, from The
  Movie Database's weekly lists. The third, **You may like**, suggests titles from what has been
  watched on your profile, and every tile says which of your own choices put it there.
- **Suggestions are worked out on the device and nowhere else.** No account, no server, nothing
  sent anywhere: it is arithmetic over the genres already in your cache, weighted by how much of
  each thing you actually watched and by how recently. It is per profile, so nobody in the house
  sees anybody else's viewing.
- **A row that has nothing to say is not drawn.** No Movie Database key, a catalogue nobody has
  scanned yet, a profile that has not watched anything: each of those simply removes a row rather
  than leaving an empty shelf or a spinner that never finishes.
- **Now popular costs two requests a week.** The lists are kept for seven days, so opening the app
  every evening asks for nothing extra, and a service that refuses leaves last week's row standing
  rather than emptying it.

### Fixed

- **Hiding a writing system now hides a title with any of it in.** It read the first letter of a
  title and stopped, so anything a provider had prefixed in English — a quality marker, a channel
  number, a stray "The" — came back in full for somebody who had asked not to be shown that
  script. A tag in brackets on the end is still ignored, because `Oppenheimer [عربي]` is an
  English film with an Arabic dub and hiding Arabic should not lose it. The same tag written
  without brackets cannot be told apart from a title, and that one is hidden.
- **A hidden category is hidden from search too.** Switching a category off in Settings took it
  out of the category list and nowhere else, so every search kept answering from it — the one
  place you are least able to tell where a result came from. Advanced search has an Include
  hidden switch for the times you want to look there anyway; it covers hidden writing systems in
  the same press.
- **Advanced search returns films *and* series.** A genre search read a fixed number of titles
  from the catalogue and only then split them into the two rows — and because a provider's films
  are all stored ahead of its series, on any real account those titles were all films and the
  series row came back empty. Which row was empty depended on nothing you could see, which is why
  it looked random. Each row now takes its own share.
- **Hiding a writing system no longer shortens the results.** The filter ran after the database
  had already cut the list to a screenful, so a search with plenty of matches could show one.

### Changed

- **Advanced search leaves live channels out.** A live channel carries no genre and never will,
  so a genre filter could only match one on the words in its name — which filled a row nobody
  filtering by genre had asked for. Settings has a switch for anyone who wants it back, and with
  it off the channels are not looked up at all rather than looked up and discarded.
- **The television asks before it types.** Every text field on the television — the search box,
  the playlist and account forms, the metadata key, a profile's name — used to throw the
  on-screen keyboard over the screen the moment the remote landed on it, so walking down the
  settings list opened and dismissed a keyboard at every field on the way. A field now rests
  under focus and opens its keyboard when it is pressed, the same way a field on a phone is
  tapped before it is typed into.
- **The category editor is a room you enter, not a list you walk through.** It was a scroller
  among the settings rows, so passing it on the way to anything below cost one press per
  category — two hundred of them on a real account. It is now shut by default and says how many
  categories there are and how many are hidden; one press opens it, Back closes it, and walking
  off either end closes it behind you. The rows inside have room to breathe, which they did not.

## 0.17.0

### Added

- **Recently Added says what each poster is.** A row that mixes films and series is the one row
  in the app where the screen cannot already say which is which, so each tile carries a Movie or
  Series label in the corner opposite its score.
- **Recently Added covers the last thirty days**, rather than the newest forty titles whenever
  they arrived. A service that added nothing this month now says so instead of showing last
  spring.
- **A playlist that carries no dates gets the end of its own list** — the latest films and series
  in the order the provider lists them, interleaved so neither crowds the other out. The row is
  headed "Latest in your playlist" rather than "Recently added", because where something sits in
  a playlist is not a date and the screen does not pretend otherwise. It replaces the empty tab
  0.16.0 shipped for a playlist with no dates in it.
- **A film says what year it is from and how long it runs**, beside its score and certificate.
  Both come from the playlist where the panel supplies them and from The Movie Database where it
  does not, so the line fills in for an M3U playlist too. The year replaces the full release date
  the television used to print: nobody choosing a film needs the day of the month.
- **A series says what year it began**, on both apps, and it says so whether or not a metadata
  key is configured — the year is usually the panel's own.
- **Every episode says how long it is.** Read from either field panels use for it, including the
  written `00:47:15` form, and omitted rather than shown as zero where a provider does not time
  its episodes.

### Fixed

- **The television's channel list shows what is on now without being prodded.** The guide was
  fetched only for the row the remote had come to rest on, and nothing has focus when Live opens
  — so the whole list drew with no programme against any channel until you happened to stop on
  one. The top of a fresh list is now asked about straight away. It is a fixed ten channels and
  no more, because "fetch for every visible row" against a large account is what gets a provider
  to start refusing an app.
- **A guide that is not arriving says why.** A provider refusing guide requests, and a provider
  that simply has no listings for your channels, both used to look exactly like a blank line —
  which reads as Quiblo being broken. They are now two different sentences, and one of them is
  worth taking to your provider.
- **An hour of looking up films and series is not thrown away by a restart.** A scan that had
  finished could come back reporting nothing done and a search screen describing none of the
  catalogue. Two causes, both closed: work already looked up now counts as looked up whatever
  its age, so a device whose clock is wrong when it starts up — a television that boots before
  it fetches the time — can no longer age the whole cache at once; and the scan pushes what it
  has learned onto the disk as it goes rather than leaving it in a log a power cut can take
  back. Settings on both apps now shows how many titles are held, which is the number to read
  before switching off and again afterwards.
- **Saving the same TMDB key twice no longer empties the cache.** Clearing on a *changed* key is
  deliberate — a different key can answer differently — but re-entering the key already saved
  threw away every lookup standing behind it.

## 0.16.0

### Added

- **A Recently Added tab on the television**, between Live and Movies, holding the newest films
  and series on the service in one row rather than one row each — somebody wondering what is new
  is not also choosing between two formats. Xtream accounts fill it, because a panel says when it
  added each title and the app now keeps that date; M3U playlists carry no dates at all and the
  tab says so instead of showing a list ordered by nothing. It costs no extra request to the
  provider: the dates arrive inside the film and series lists the app already fetches.

## 0.15.1

### Fixed

- **The television's launcher tile is a banner rather than a cropped icon.** It was the square
  app icon dropped into a 16:9 frame, which left a dark bar down each side and a mark stretched
  to the top and bottom edges. It is now drawn at 320x180 with the name beside the mark, which
  is what a viewer picks the app out by from across a room.
- **The gear and the profile picture sit together at the end of the top bar.** They were spaced
  as far apart as two tab labels and read as two unrelated controls.
- **Advanced sits under the search field at rest, and the whole resting screen is centred.** It
  was beside the field, balanced by an invisible copy of itself, which centred the field while
  leaving what a viewer actually sees hanging to the right of the middle. The block also sits a
  little above the half-way line rather than on it, because a block on the true middle of a
  television reads as low.

## 0.15.0

### Added

- **Pick a face for a profile on the television.** Creating a profile offers a row of generated
  pictures rather than the fixed set of drawn faces, so a household of five is not choosing
  between five things that look alike from the sofa. A profile made before this still shows its
  initial, and one made on the television draws the same on the phone.
- **The profile icon is on the top bar**, to the right of the gear, and it does the one thing a
  household reaches for: hand the remote to somebody else. Right from the gear reaches it, Left
  goes back.

### Fixed

- **The resting search screen is centred on the panel, and stays centred if the bar above it
  grows.** It is measured from both ends now instead of from the name in the middle of it.

## 0.14.3

### Fixed

- **The search screen is centred, on any panel.** It was a fixed gap under the tab bar, then a
  sum worked out from the window's height — the first moved every time the mark or the name was
  resized, the second was right on one screen and wrong on others. Both the area and the block
  are measured now, so there is no number left in it to be wrong.
- **The mark is the size it says it is.** It was drawn from the launcher icon, which keeps its
  outer third as margin for a launcher to crop, so a large logo came out filling about sixty per
  cent of its space. It fills the space now, and the name under it is smaller than it is.

## 0.14.2
### Fixed

- **The mark on the search screen is the size it says it is.** It was drawn from the launcher
  icon, which reserves its outer third as margin for a launcher to crop — so asking for a large
  logo produced one filling about sixty per cent of its space, and it looked small beside its own
  wordmark. It now fills the box, and the word under it is smaller than it is.
- **The search field sits on the middle of the screen.** The invisible spacer balancing Advanced
  was a copy of its text and not of the control, so it was short by the button's padding and the
  field sat thirty pixels left of the mark above it.
- **The travelling highlight travels.** It was a gradient rotated behind the box, which spreads
  colour evenly by angle — on a field ten times wider than it is tall the light crawled the short
  ends and leapt across the long ones. It now moves along the outline itself at a constant speed,
  and it is softer than the first attempt, which read as a loading bar rather than as light.

### Changed

- **The television's text boxes are plain boxes now.** They were Material's outlined fields,
  whose label floats up out of the box and leaves a strip of empty space above it — which is
  where the search field's highlight was being drawn. The box is the box; the label sits inside
  it and the typed text replaces it.
- **The mark and the name on the search screen are bigger**, and sized against a television
  rather than a laptop.
- **Important buttons carry the same highlight, at a third of the brightness.** Play, Resume,
  Save and Try again say "this is the one" without competing with wherever the remote is.

### Fixed

- **The background light keeps up with the remote now.** It was fetching each poster again from
  the provider rather than reusing the one already on screen, so the colours arrived seconds
  after the tile did. Every poster's colours are worked out once and kept, and nothing starts
  until focus settles — so walking back along a row is instant and flying through one costs
  nothing at all.
## 0.14.1

### Fixed

- **Search only offers Advanced once now.** It was on screen twice — beside the field and again
  in the row under it — which on a television reads as two controls rather than as one with two
  ways in. Press right from the search box to reach it.
- **The search box sits on the middle of the screen again.** Putting Advanced next to it had
  pushed it left of the mark and the name above it.
- **The search box's highlight is visible from a sofa.** It was a hairline drawn just inside the
  outline, which from across a room looked like a smudge beside the field rather than the field
  lighting up. It now traces the outline itself and carries a soft halo.

## 0.14.0

### Added

- **The television is not black any more.** Whatever has focus lights the screen behind it — the
  poster you are looking at tints the corners of the catalogue, and in the player the picture
  lights its own letterbox bars, so a film in 2.35:1 or a channel in 4:3 sits in a room rather
  than in a void. It is light added to the black, never a replacement for it: artwork with no
  usable colour in it leaves the screen exactly as it was.
- **Search shows the app's own mark above the name**, and **Advanced now sits beside the field**
  as well as under it — press right from the search box to reach it.
- **The search field has a slow travelling highlight** while the remote is somewhere else. It
  stops the moment the field takes focus, because the focus ring is the one moving thing on a
  television that must never be competed with.

## 0.13.1

### Fixed

- **"On now" no longer freezes at the moment you opened the screen.** The guide asked what the
  time was once, when the list was built, and then kept re-answering with it — so a channel list
  left open went on showing whatever was airing when you opened it.
- **Errors say what went wrong again in released builds.** Every typed playback and network error
  — timed out, unreachable, unsupported format — was being decided by a class name that the
  release build renames, so a shipped APK could only ever say "something went wrong". Debug
  builds were unaffected, which is why it went unseen.
- **A cancelled request is no longer reported as a provider failure.** Leaving a screen while it
  was loading produced an error about your playlist, and the work carried on in the background
  after it had been cancelled.
- **Skipping and browsing recover from the clock going backwards.** Both request limiters
  measured against a clock that a time correction can move backwards — routine on a television
  box with no battery-backed clock — and a backward jump stopped them letting anything through
  until it caught up.
- **An episode no longer restarts from the beginning when the screen is rebuilt.** The guard
  against reloading recognised films and channels and quietly exempted every episode, so
  returning to one lost your place in it and any subtitle file you had attached.
- **A subtitle file that is too large is refused instead of crashing.** The size limit was
  checked after the whole file had been read into memory, so the one case it exists for was the
  one case it could not prevent.
- **Searching for a title containing `%` or `_` finds that title.** They were being read as
  wildcards, so those searches matched far more than they should.
- **Restoring a backup is all-or-nothing.** A failure part-way through used to leave half an
  import behind.
- **The app recovers when the encrypted credential store will not open** — after a restore to a
  new device, say — instead of failing every playlist that needs a password with no way forward.
- **Films and series with the same name no longer share a detail screen.** Two titles a provider
  filed under one name could show each other's plot and artwork.
- **Xtream addresses with IPv6 or a username in them are accepted.**

### Changed

- **A large playlist is parsed off the screen's thread and read as it arrives** rather than held
  in memory whole. A 67,000-entry playlist was parsed on the frame you were looking at.
- **The next-episode banner no longer flickers back on after starting the next episode.** Pressing
  next, or letting the countdown run out, replaced the episode straight away while the player was
  still reporting the previous one as finished — so for the moment in between, the banner slid
  back in offering the episode that had just started. It never got far enough to do anything; it
  looked wrong, and it happened between every pair of episodes of a series watched through.

## 0.13.0

### Added

- **Next and previous episode, on the television.** A series now travels with the player, so the
  buttons either side of the transport move along it — in the order the episodes were made,
  whichever order the list happens to be sorted in. They stop at the first and last episode
  rather than wrapping round; a series is a thing that finishes.
- **The next episode starts on its own.** When one ends, a banner slides in at the top right
  counting down, with Stop and Play now under it. The count is set under Settings → Playback →
  "Start the next episode after", from three seconds to fifteen, or Off — off still offers the
  next episode and waits for you to choose it. Back cancels it on the way out.
- **The television player has real controls now.** Play and pause sit in the middle of the screen
  with the two skips either side of them and the episode steps outside those, and subtitles,
  audio and picture fit are a row underneath. Press down for them, down again to reach the second
  row, and the D-pad walks between them. Subtitles and audio open the same panel at their own
  heading rather than at the top of it.
- Every button says what it is to TalkBack, which an icon on its own does not.

### Changed

- The remote's own keys still do everything they did with nothing on screen — play, skip, change
  channel — so the fast way to pause has not moved. What changed is that the arrows belong to the
  controls while the controls are up, which is what makes them reachable at all.
- The controls stay up for six seconds rather than four, counted from the last press rather than
  from when they opened. They are something to navigate now, not something to read.
- Picture fit no longer has to be reached through the Menu key or a spare press of Up. Those still
  work; there is a button for it now, which is what that pairing was always standing in for.

## 0.12.0

### Added

- **Subtitles are drawn.** They were not before: the player selected a text track and showed
  nothing, because nothing on screen was drawing the cues. Every subtitle track the app has ever
  offered was invisible.
- **Subtitle size, colour and background, set from inside the player.** In Audio and subtitles,
  while a subtitle is showing, so the effect is visible as it is chosen rather than guessed at
  from a settings screen. Starts from the caption style set in Android's own accessibility
  settings, and "Match system" goes back to it.
- **A channel's whole programme guide, on a timeline.** Long-press a channel — with a finger on
  the phone, by holding the centre button on the television — and the listing is laid out against
  the clock: an hour behind, half a day ahead, each programme as wide as it is long. What is on
  now is marked, and the times are the television's own, whatever zone the panel keeps.
- The phone opens the strip scrolled to now and writes out whichever programme you tap, since a
  half-hour block has room for a title and not for a plot. The television walks the strip with the
  D-pad and shows the same detail above it, with no dialog: the channel list stays behind the
  panel and Back closes it.
- The full listing is asked of the provider only when a viewer asks for it, and once per channel
  per session. Browsing a list still fetches nothing but now and next.

## 0.11.0

### Added

- **Subtitle files, from a panel or from the device.** A film whose panel supplies subtitle files
  now offers them in the player's subtitle list. Any film can also be given one from the device:
  pick a `.srt`, `.vtt`, `.ass` or `.ttml`, and it joins the list beside whatever the stream
  already carried. The choice is remembered against the title, so it is still there next time.
- **Subtitle files are read in the encoding they were written in.** An Arabic `.srt` in
  windows-1256 — which is most of them — used to be a screen of symbols, because the player
  assumed UTF-8. Files are now read in the encoding the bytes actually indicate, and stored
  readable.
- A picked file is copied into the app rather than referenced, so it survives the picker's
  permission expiring and the file being moved or renamed later.

## 0.10.0

### Added

- **Hide titles written in a script you do not read.** Settings offers ten writing systems —
  Arabic, Chinese, Cyrillic, Greek, Hebrew, Japanese, Korean, Latin, Thai, Devanagari — and hiding
  one removes those titles from browse and from search. Nothing is hidden until you hide it, and
  favourites and what you have half-watched are never filtered: those are titles you picked by
  hand.

## 0.9.0

### Added

- **Right-to-left titles are laid out right-to-left.** A film or a channel whose name is written in
  Arabic or Hebrew now reads from the correct edge, on both the phone and the television, without
  turning the rest of the screen around it.

## 0.8.0

### Added

- **Forget a title from Continue watching, on the television.** Long-press a tile and it goes.
- **Search suggests as you type**, from what has already been loaded, so it costs no extra request
  to the panel.

### Fixed

- The category list in Settings no longer grows past the screen on either app.

## 0.7.0

Nothing user-facing. Published by the release lane on a merge that changed only documentation.

## 0.6.0

### Added

- **Read a long-running series the way you want to.** Seasons can be merged into one continuous
  list, and the order reversed so the newest episode is first. Remembered per person, per series.
- **A refresh button on both detail screens**, on both apps, for a title whose artwork or plot
  came back wrong or not at all.

---

Versions before 0.6.0 predate this file. Their releases are on the
[releases page](https://github.com/quiblo-iptv/quiblo-app/releases).
