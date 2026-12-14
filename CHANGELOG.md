# Changelog

SIDAmp for Android, by Chris Kewl (chriskewl.com). Newest first.

## 1.0R4 (2026-12-14)

### Casting (new, opt-in)
- Cast to Chromecast TVs and speakers: Settings > Casting > Cast to TVs and Speakers (off by default). Our own Cast
  client, no Google SDK; the phone plays the song and streams the sound over your Wi-Fi, and nothing leaves your
  home network.
- SIDAmp's own TV page with about a second of delay, and these TV screens: Album and Title, Picture, Picture and
  Lyrics, Title Card, Title Card and Lyrics, Big Lyrics, Screensaver (normal or double size).
- Lyrics on the TV, timed to the TV's sound, in the phone's lyric font, colors and Current Line style.
- TV volume, Stop Casting (the song comes back to the phone at the same spot) and Switch Device in the Cast card.

### Settings
- Redesigned: a short main list with one page per group (Library, Sound, Look and Lyrics, Casting, Android Auto
  and Lock Screen). Choices with several options are radio buttons with a line about each.
- Menus, settings and choices in Title Case.
- The Song Names example follows the choice (As Written keeps the capitals).
- The "Look up song info" row is gone for now.

### Retro theme
- One text size everywhere (14), as on a real C64; lyrics and title cards keep their own sizes.
- Settings drawn C64 style: yellow section bars, reverse-bar choices, cells, On/Off.
- Find, Add and Settings as C64 keys; no Android icons next to Folder Order and Shuffle.
- Mixed case throughout; the Up Next, Lyrics and Info tabs always fit on Now Playing.
- No buttons on the bottom player bar or atop the sheet, no font switch on the Lyrics tab.
- A square, C64-style Cast card.

### Playback
- Long songs: true lengths past 15 minutes, songs end at their last note instead of playing padded rests, and
  phrase calls nest 4 deep as on the C64 (checked against SIDAmp R0's engine).
- Shuffle and song picks queue only the songs in view (All Songs, Favorites, a folder or disk, search results);
  Up Next says where the queue is from. Shuffle reorders the queue, and Up Next, the car and next/previous follow it.
- Speed in 10% steps from 10% to 200%; the time bar follows the speed.
- No snippet of the old song when you pick a song or tap Shuffle.

### Pictures and songs
- PU pictures: reads the .FPI file the .SAX spec now puts there.
- New SIDAmp Anthem demo picture.

### Look
- Hearts for favorites (red; C64 light red in Retro), on the phone and in Android Auto.
- Now Playing: swipe down to close; the Cast button shows when you're casting.
- Info tab: the PETSCII TITLE CARD first, then the METADATA.
- The status bar's clock and icons stay visible when the phone is in light mode.
- Landscape controls get the speed control and the favorite heart.

## 1.0R3

- New look: Modern and Retro themes, with the C64 edition's PETSCII buttons in Retro.
- Android Auto: tabs, album grids, covers, and the SID arranger and date on Now Playing.
- Reads cgsc-indexer's index.csv: tags, lengths, pictures and crops for .MUS songs.
- Volume setting, faster rescans, remove folders, SID dates (SD).
- First build signed with the release key: uninstall older test builds once.
