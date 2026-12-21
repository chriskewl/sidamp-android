# SIDAmp for Android - notes for Claude

This repo is the Android edition of SIDAmp, by Chris Kewl (chriskewl.com). The C64 edition (SIDAmp and SIDAMP
STUDIO, 6502 assembly) lives in its own repo, `sidamp-cbm` (renamed from `sidamp`) and its own Claude chat.
**The C64 is the reference:** when this app and a real C64 running SIDAmp disagree, the C64 is right.

Chris tests on his phone and in Android Auto; you can't run the app here, so say what to check after a change.
Use American spelling everywhere, on-screen text included.
Menu items, setting names and choices are in Title Case ("Look and Lyrics", "Big Lyrics", "C64 Cover"; Chris,
2026-12-13); descriptions stay sentences; section headers are all capitals. Settings redesign: canvas page "Settings (new)".
Retro: one text size everywhere, as on a real C64 (14 px in the Settings mockups, about 25 characters a row), mixed case.

## Releases
- `app/build.gradle.kts` holds `versionName` (now `1.0R4`) and `versionCode`; bump both for a release.
- Pushing a tag matching `v*` or `1.*` runs `.github/workflows/build-release.yml`: it builds the signed APK and
  AAB and publishes a GitHub release (a pre-release for R/RC tags). Chris asks for "a cut"; you bump, commit,
  tag and push. This session can't push tags (403): Chris publishes the release on GitHub (Releases > Draft a
  new release, tag e.g. v1.0R4 on main, title "SIDAmp v1.0 R4", pre-release), which creates the tag and runs the build.
  Releases carry SIDAmp-<version>.apk/.aab (signed with the release key, secrets ANDROID_KEYSTORE_*, since R3).
- The README promises: no ads, no tracking, no proprietary SDKs; F-Droid / IzzyOnDroid / Obtainium / Google Play.
  Going online is allowed (Chris lifted the old "no internet" rule on 2026-12-06), but only for opt-in features that
  are off by default and send nothing about the user (keeps F-Droid's Tracking anti-feature away). Use free/open
  services (e.g. MusicBrainz), never one the app depends on to play music. Add the INTERNET permission only together
  with the first feature that needs it.

## Formats
- **.MUS / .STR / .WDS** (Compute!'s Sidplayer, as collected in the CGSC): .MUS = SID 1 (voices 1-3), .STR =
  SID 2 (voices 4-6), .WDS = lyrics, advanced by the song's FLG commands.
- **.SAX** (SIDAmp's one-file song): the spec is `docs/SAX-FORMAT.md`, a copy of the master in sidamp-cbm
  (`docs/SAX-FORMAT.md` on GitHub); re-copy it when Chris says the spec changed. Header `SAX`, format 1, minimum reader 1, header size 6; then sections of 2 letters + 2-byte
  length + value, ending with `EN`. `PT` parts 1-8 = .MUS, .STR, .SA3-.SA8 (each byte for byte, load address
  included). `FL` bits 0-2 = parts - 1, bits 3-4 = video (01 PAL, 10 NTSC), bit 5 = has lyrics. `WD` = the
  .WDS. `PI` = picture: type byte (1 Koala 10,003 bytes, 2 Doodle 9,218), then a **crop byte** (square album
  art: 0 middle, 1 left, 2 right), then the file. Files from before the crop byte are skipped (re-save them).
  `PU` = C64U picture. **Correction (SIDAmp C64 chat, 2026-12-21): the C64U full-color format is Aleksi Eeben's Upic**
  (384 x 256, a raw 49,152-byte `.upic` file plus a `.vpl` palette). `.FPI` is NOT the format: it is only Run Stop
  Restored's wrapper around the same pixels (its own 16-byte "FPIC" header, palette and stock-color fallback table);
  anything here that says "FPI" means Upic. PU (types 128/129 + crop byte) is to hold Upic data (pixels + palette),
  not an .FPI file byte for byte. **Don't change the PU code or the spec yet:** the exact layout (pixel order, how the
  .vpl palette is stored) is settled once Chris has Upic's own notes, and all three SIDAmps follow that one layout.
  Until then the app still reads PU type 128 as an .FPI (the 2026-12-11 spec: 16-byte header, flags 3 = 48-byte
  palette, 49,152 pixel bytes in 192 columns of 256 rows, low nibble = left pixel) in `format/FpiPicture.kt`.
  **Credit Aleksi Eeben (Upic) wherever the app shows, imports or makes these pictures.** Koala/Doodle (.PIC, PI)
  are not affected. Android uses PU, else PI, for art. `MX` = one byte per part (0 default, 1 left, 2 right, 3 center; the app honors it).
  Tags (TI AR AL YR RD SD GN BP CO LY AN SY TK) are ASCII, up to 64 bytes. Skip unknown sections;
  refuse an unknown section whose first letter has bit 7 set; never drop unknown sections when rewriting.
- **Library, disk images and .SID:** follow `docs/LIBRARY-AND-SID.md` (shared with SIDAmp Desktop: folders,
  disk images and multi-tune .SIDs are albums; disk images are read in place, never ripped; .SID endings).
- Commodore file names are at most 16 characters; warn when saving a longer .SAX name (a C64 drive won't see it).

## Timing rules (Sidplayer, as the C64 plays it)
- The player is called **60 times a second on both PAL and NTSC**: Sidplayer runs its own CIA timer (base
  16,421 cycles on PAL, 17,045 on NTSC; the `JIF` command shifts it by 64-cycle steps). Not 50 on PAL.
- Each part (each SID) has its **own** tempo (`TEM`, whole note = TEM ticks) and its **own** utility length
  (`UTL`), shared by that part's three voices - a UTL in one voice changes later utility-length notes in the
  other two voices of the same part. This app already does that (`SidplayerEngine.utl` per engine). Keep it.
- **`LN` / `ME` units (decided 2026-12-06, spec revised):** a tick is one player call; seconds = ticks / 60 on
  PAL and NTSC alike. **Never let FL's PAL/NTSC bits change the time bar** (Chris's rule): the length shown is
  the length listed. ME is where the last note ends: GAPLESS ends the song there. (Merged 2026-12-06.)

## Long songs (fixed 2026-12-13, with Chris's big-music-files: Fore Side 1/2, Symphony No. 5, Harpsichord...)
- Loose .MUS length: the pre-scan runs up to 2 hours of song time (it stopped at 54,000 calls: 13:05 for a 25:05 song).
  Unless Song endings is Full Length, the length ends at the last note (+ the ending's pause), as playback does.
- `isPastLastNote`: a repeat that starts after the last note (looped rests) and an unclosed DEF don't hold a song open.
- Phrase calls nest 4 deep per voice (DEF counts), as docs/MUS_SPEC.md in sidamp-cbm says (was 8).
- Checked with sidamp-cbm (SIDAmp R0's engine/build_engine.py, 2026-12-13): one phrase table per SID shared by its
  three voices; a 4-slot stack per voice (DEF takes a slot until END; CAL ignored when full or undefined; END on an
  empty stack ignored); one HED slot per voice. Only the .MUS's JIF drives the timer (one clock for both SIDs).
  harpsichordd.mus: voice 2 halts after 12:37 of calls / 60, about 19:43 of real time with its JIF (PAL), as here.
  SIDAmp's own time display counts calls / 60 (a bug on its R1 list); Android's real-time length is right.
- Desktop harness for the engine: /tmp/eng (Gradle, Kotlin JVM) with engine/*.kt, SaxParser, FpiPicture and
  PlayerPreferences' enums; rebuild it if gone.

## Font
- `app/src/main/res/font/c64_mono.ttf` (SIDAmp C64 Mono, GPL) is built from `tools/font/c64_mono.glyphs.txt` (8x8 grids,
  drawn by hand to match the C64 screen; never extracted from the Commodore character ROM) by
  `tools/font/build_font.py`. Edit the grids, run the script, commit both. `tools/font/charset-sheet.png` shows all
  256 characters of each set in the `POKE 1024+I,I` layout for comparing with a real C64.

## Portrait redesign (design canvas "SIDAmp Android landscape modes", pages Portrait (modern) / (retro))
- Two themes with the same screens and content: **Modern** (default; Inter-style sans, clean bolt A, "SIDAmp" in bold
  sans) and **Retro** (C64 font, C64 colors, square corners, the C64 edition's PETSCII buttons from sidamp-cbm's
  `screenkit.py` in the C64 order prev/play/pause/next, eject, shuffle/play mode; exact bolt from `bolt.py`).
- Landscape: same tap/swipe in both themes; only the control overlay's buttons follow the theme.
- App (launcher) icon: **B, the C64 bolt on black** (decided 2026-12-07), whatever the theme.
- Wordmark is "SIDAmp" (not SIDAMP). Song names: setting Title Case (default) / As written, display only.

## index.tsv / index.csv (cgsc-indexer)
- **Since cgsc-indexer 1.0R3 (2026-12-19) the files are tab-separated:** `index.tsv` (and `folders.tsv`); the indexer
  converts old .csv files and deletes them. The app reads `index.tsv` first, else `index.csv` (exact lower-case names).
  TSV: BOM skipped, lines on LF (trailing CR trimmed), fields on TAB, **no quoting** (`"Heroes"` keeps its quotes),
  short lines blank-filled. Columns by header name only (order changed: FILE, SOURCE, PARTS, LYRICS, LN, ME, TI, AR, AN
  first). Rows with `IDX` = 0 were written by SIDAmp on the C64 in a folder with no index: unverified, blank MATCH
  means nothing; use only TI, AR, LN, ME. Spec: cgsc-indexer `docs/INDEX-TSV.md`.
- A folder's index (github.com/chriskewl/cgsc-indexer) gives tags for its loose .MUS
  songs: read only, never written here. Row = `FILE` (the .MUS name, any case); `SOURCE=SAX` rows are skipped (a
  .SAX's own tags rule). Filled tags (TI AR AL YR GN BP CO LY AN SY TK) win over the title card; blank ones fall back.
  `LN`/`ME` set the length and gapless end; `PIC` names the picture (.PIC/.PGG/.PJJ, trimmed/unpacked by
  `C64PicFile`) and `CROP` its square (0 middle, 1 left, 2 right; blank = middle; added to cgsc-indexer 2026-12-07).
  A row whose `MUS_MD5` no longer matches the .MUS is ignored. `PART_FILES` (part order, then .wds) picks the
  song's files. `MATCH` auto/manual/original = all tags trusted; review/none/pending = only TI, the rest from the
  title card. `folders.csv` is not used: the app scans whole folder trees once and caches them in the library
  index, so it reads each index.csv during that scan. Code: `format/IndexCsv.kt`.

## Library index
- `library-index.json` (app files dir) lists every song found with its `TrackSource` (SAX file, MUS set, disk entry),
  so startup is instant; a background rescan then adds/drops songs. A folder or file that can't be read keeps its
  indexed songs. Built-in songs are not in the index.

## Stereo and 8 SIDs
- 1 part: mono (optionally mirrored to both SIDs). 2 parts: .MUS left, .STR right. A song's `MX` section overrides
  any part's placement; panning goes by the part's real number, not its position in the list.
- 8 parts (C64U layout, confirmed by the official "Tuneful Eight" config): odd parts left, even parts right.
  On the C64U: part 1 $D400, 2 $D420, 3 $D480, 4 $D4A0, 5 $D500, 6 $D520, 7 $D580, 8 $D5A0 (UltiSID 1 at $D400
  panned left and UltiSID 2 at $D420 panned right, range split 1/4 on A7,A8). This app already pans odd/even.

## Android Auto (design canvas page "Android Auto", approved 2026-12-07)
- Auto draws its own screens (Google's look), so the Modern/Retro theme doesn't reach the car; the app supplies
  tabs, names, art and buttons (`SidMediaService`). Tabs = the phone's Library filters: All songs, Favorites,
  Folders, Disks (Folders/Disks are album grids with the first song's cover). Names follow the Song names setting
  (`PlayableTrack.titleCaseNames`). Buttons: Favorite (a heart, since R4; hearts everywhere for favorites), SID chip, then shuffle and play mode, with our own icons
  (`res/drawable/ic_auto_*`).
- Car and lock-screen art (Settings > Android Auto and lock screen, `SongRepository.carArt`): Cover = Picture
  (default) / Title card / Both (the .MUS title card above the picture, one 600x600 square); No picture = C64 cover
  (default) / Title card. A song without title-card text gets the C64 cover. The phone itself always shows the
  picture or the C64 cover. Changing a setting bumps the art URI's `v`, so the car refetches.
- The SID arranger is always credited where a song plays (Chris: "they are the star here too"; `SongCredits`):
  car/lock screen subtitle "<artist> · SID by <AN> · <SD date> · 2 SID · Stereo" (`SongRepository.nowPlayingLine`),
  and a yellow "SID by <AN> · <date>" line under the artist on the phone's Now Playing. Earlier wording:
  "2 SID · Stereo · <AN arranger> · <SD SID date, e.g. Feb 1988>" (Chris, 2026-12-09: the arranger who made the rendition matters, the date is a time
  capsule). SD = the .SAX tag (spec of 2026-12-09: YYYY-MM or YYYY), else read from the .MUS title card (`SidDate`).
  Any SD before 1982 (typed, CSV or card: files can't tell them apart) is flagged, as cgsc-indexer does: left out of
  the credit line, shown with "⚠ before 1982" on the Info tab. Two-digit years: 20xx if that year has come, else 19xx.

## Pictures and Android Auto
- Koala/Doodle are 160x200 double-wide pixels (320x200 on screen). Scale with sharp pixels (nearest neighbor).
- Square album art (Android Auto, lock screen, landscape picture mode) is the picture's crop byte square:
  200x200 screen pixels of a Koala/Doodle (Koala columns 30-129 middle, 0-99 left, 60-159 right) scaled x3,
  or 256x256 of a PU picture scaled x2. The portrait player shows the whole picture.

## Test files (ask Chris for them) and what they must do
- `ROLLCALL8.SAX` (in `test-songs/`, attached to test releases, and built into debug builds as the third song via
  `app/src/debug/assets/demo/SAX Roll Call 8.sax`; release builds don't carry it): 8 parts, 10 bars of 120 ticks (20 s at 60 calls/s). Bar k = part k alone (C4 E4 G4 C5 E5 G5
  C6 E6, pulse), alternating left/right; bars 9-10 = all eight as a C major chord. Already plays right here.
  Updated 2026-12-09: now carries `MX` 01 02 03 03 01 02 00 00 (parts 3-4 center, 7-8 default) and AN Claude.
  A test file only: never one of the built-in demos (Chris, 2026-12-09).
- Built-in demos (`app/src/main/assets/demo/`, in this order at the top of the playlist): `SIDAmp Anthem.sax` and
  `Johnny B Goode.sax` (re-saved with LN in player calls; flagged NTSC).
- `SIDAMPANTHEM.SAX` (Chris's anthem, fixed .STR; built-in demo 1): stereo + lyrics + Koala (DJ Wags; PI crop byte 0 =
  middle since 2026-12-13, was 1 = left); all six voices end together at tick 3840. Updated 2026-12-09: LN 3840, ME 3816; AN Mr. Meeseeks.
- `JOHNNYBGOODE.SAX` (built-in demo 2), updated 2026-12-09: AN Jerry Roth (DrJ5), SY Chris Kewl, LN 9840, lyrics.
- The nine .SAX test songs (CHERRYBOMB, DIEDINYOUR, FASTCAR, GYPSY, HAZYSHADEOF, HERECOMES, IGETWEAK,
  JOHNNYBGOODE, VAN HALEN) - mono and stereo, most with lyrics. `FASTCAR.SAX` no longer carries a picture
  (removed 2026-12-06; its old PI had no crop byte).
- The CGSC folders (/CGSC/DC Star, DC Star and Cpr, DC Starr: hundreds of songs, sub-folders, long names).

## Casting (design canvas page "Casting", agreed 2026-12-12; step 1 built 2026-12-12, code in `cast/`)
- No Google Cast SDK (proprietary): our own Cast v2 client in Kotlin, devices found with Android's NsdManager
  (`_googlecast._tcp`). The phone keeps playing the SID and streams the sound over the local network; nothing
  leaves the home network. Settings > Casting "Cast to TVs and speakers" is off by default (no Cast button, no
  network use while off); INTERNET permission arrives with this feature.
- Phone: Cast button top right of Now Playing; device sheet; yellow "Playing on <TV>" bar; tap Cast again for
  (Stop casting: the player restarts its phone loop when it should be playing, stepping back `CAST_BEHIND_MS` 1.4 s.)
  TV screen, TV volume, Stop casting (back to the phone at the same spot), Switch device.
- Step 1: Google's Default Media Receiver (album and title). Step 2: a custom SIDAmp receiver page (Chris pays
  the $5 registration; hosted on GitHub Pages) with TV screens: Album and title (default), Picture, Title card
  and keys, Title card and lyrics, Big lyrics, SID voices, Screensaver (the .MUS title card alone, jumping to
  random spots; Normal or Double size), Auto, Cycle; plus a Next up card (last 10 s). No C64-screen mode.
  Title, artist and "SID by" show on every screen except the screensaver (its card carries the credit).
  TV lyrics follow the phone's lyric settings: font (Modern/C64), colors, and Current line
  (Highlight, Markers, Reverse, Larger).
- Step 1 code: `CastMessage` (hand-written protobuf framing), `CastSession` (TLS to port 8009, CONNECT, heartbeat,
  LAUNCH CC1AD845, LOAD/PAUSE/SET_VOLUME/STOP), `CastDiscovery` (NsdManager), `CastStreamServer` (live AAC/ADTS on
  a local port + /art), `AacStreamEncoder` (MediaCodec), `CastHub` (state for the UI). `SidAudioPlayer.runCastLoop`
  renders ~1 s ahead of the clock into the stream. A jump (pick, seek, resume) re-LOADs and waits for the TV to
  open the stream; a song that follows on its own keeps the stream and re-LOADs ~3.5 s later (`TV_DELAY_MS`), the
  reconnect replaying the new song from its first frame (server backlog), so no song end is cut.
- Step 2 started 2026-12-12: custom receiver **891460AF** (Chris's Cast console, unpublished: only his registered
  Chromecast can load it; others fall back to Google's player with a message) at `https://www.chriskewl.com/sidamp-cast/`
  (folder `sidamp-cast/` in the chriskewl.github.io repo; the site's CNAME is www.chriskewl.com). App and page talk
  on `urn:x-cast:org.sidamp.cast` (messages in that folder's README.md): one live stream for the whole cast, songs
  switched on the TV at their first note (`at`), state/positions about once a second. Casting holds a Wi-Fi lock.
- Learned on Chris's Chromecast (2026-12-13): the page may fetch from the phone over http (art and fetch work);
  seeking in the live <audio> stream stalls the sound; feeding AAC through Media Source plays **silently**. So the
  page lets <audio> fetch the stream itself (starts ~10 s behind, closes to ~1.5 s by playing 3% faster) and only
  pauses/plays locally (the fallback now; the page's `?direct=1` test flag is for the Media Source path).
- **Working (2026-12-13, Chris: "PCM! 1 second behind!"):** the phone also serves the sound uncompressed
  (`/pcm/live.raw`, 16-bit LE stereo at the player's rate, `CastStreamServer.broadcastPcm`; the AAC encoder rests
  while only PCM is taken). The page fetches it and plays it through an AudioWorklet (`pcm-worklet.js`, ~0.4 s held,
  drops the oldest sound past 1.2 s); song `at` = PCM frames sent / rate. Falls back to the AAC <audio> path if no
  sound within 3 s. TV waiting screen: the C64 sprite bolt and "SIDAmp" in the C64 font.
- TV page sizing (2026-12-13): Chris's Chromecast lays the page out at 1021x574 (devicePixelRatio 1.33), so C64
  images, C64-font text and the bolt are sized in whole *TV* pixels (`tvScale()`/`fitWhole()` in receiver.js), never
  page pixels; otherwise lines run through the lettering. Found 2026-12-13: with scale = devicePixelRatio, whole scales (odd too) look clean at 1021x574;
  at 961x540 x1.33 (exactly 720 tall) only even ones do (`needsEven()`). Assuming a fixed 1280x720 surface made banding. Same song resent: the page keeps its image
  addresses (new ones made the background flicker). C64-font reversed lyric spans are already reversed glyphs: color only, no background. Screen step 1 (Album, Picture, Title card, Screensaver)
  approved.
- Step 2 (built 2026-12-13): lyrics on TV. The song message carries `lyricsUrl`: the page fetches the lines (`cast/LyricsJson.kt`) from
  the phone like the pictures (inline in the Cast message, the demo songs broke the TV connection); the cast
  loop sends `lyric` {index, at} when the FLG count changes, stamped with the stream second (PCM frames sent / rate),
  and again every ~5 s; the page applies it when its played frames reach `at`. Screens Title card and lyrics,
  Big lyrics (TvScreen CARD_LYRICS/BIG_LYRICS); Picture and lyrics (PICTURE_LYRICS; Picture itself stays plain) shows the line before and the sung line in the picture's
  bottom two text rows (C64 font, at the picture's scale). TV volume: the page's own gain (`volume` message)
  while on the SIDAmp page.

## Playback speed
- 20 steps of 10%, from 10% to 200% (step 10 = 100%; `TEMPO_STEPS`/`TEMPO_NORMAL` in SongRepository), asked for by
  testers on 2026-12-12. This differs from the C64 edition's 9 uneven steps (50/62/75/87/100/112/125/150/200%).

