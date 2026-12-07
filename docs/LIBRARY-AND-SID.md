# SIDAmp: library, disk images and .SID playback

Dec 6, 2026 · Chris Kewl · Design note, shared by SIDAmp for Android and SIDAmp Desktop

Both editions follow these rules, so a song, disk or .SID file shows up, plays and ends the same way in each.
Nothing here is built yet unless it says **(today)**. Items marked **Open** wait for Chris's decision.

## 1. What SIDAmp plays

| Kind | Where it can be | How it plays |
| --- | --- | --- |
| .SAX | folder, disk image | SIDAmp's own engine **(today)** |
| .MUS + .STR / .SA3-.SA8 + .WDS | folder, disk image | SIDAmp's own engine **(today)** |
| .SID (PSID / RSID) | folder, inside a disk image | C64 emulation (section 4) |

Ordinary C64 music programs (music collections, demos and other PRGs with their own player) are **not** played:
that needs the whole program run on an emulated C64, or each tune ripped by hand, which is what HVSC's rippers
do. A PRG that is really a .SID file (it starts with a PSID/RSID header) counts as a .SID.

## 2. Albums

The library has one idea of an album, used everywhere (Library, Android Auto, Desktop):

- **A folder** is an album of the songs in it **(today, as folder labels)**.
- **A disk image** (.D64, .D71, .D81, .DNP) is an album of the songs found on it.
- **A .SID file with several tunes** is an album; each subtune is a track **(decided)**.
- A .SID with one tune, a .SAX or a loose .MUS is a single song.

Playback treats albums like a CD in a playlist: Next goes through an album's tracks in order, then on to the next
album or song. Shuffle may mix tracks from different albums. Favorites belong to single tracks, so one good tune
on a disk or in a .SID can be starred on its own.

## 3. Disk images

- **Read in place, never ripped (decided).** Songs are read straight from the image when they play; nothing is
  copied out **(today)**. Ripping would double the storage and break favorites when a disk is added again.
- **IDs:** a song on a disk is the disk plus its path inside the image **(today)**, so favorites, last-played and
  play position stick to that song on that disk.
- **Album name:** the disk's own header name (what `LOAD"$",8` shows at the top), not the image's file name.
  Fallback: the file name.
- **Track order:** the order of the disk directory.
- **Lengths:** .SAX songs carry LN **(today)**. A .MUS on a disk is measured the same way as a loose .MUS
  (today it gets a placeholder 3:00).
- **.SID files on a disk:** found by their PSID/RSID header and listed as albums inside the disk's album.

## 4. .SID playback

- **Engine: libsidplayfp (proposed route).** Accurate, plays PSID and RSID, GPL like SIDAmp, so it fits F-Droid,
  IzzyOnDroid and Desktop alike. The Android edition builds it with the NDK; Desktop links it natively. A
  home-made 6510 emulator (PSID only) is the fallback if the native build turns out to be a problem.
- **The SID chip settings are SIDAmp's own:** 6581/8580, stereo width, the multi-SID panning rules in
  `SAX-FORMAT.md` (odd parts left, even right) apply to 2SID/3SID files too.
- **What a .SID has:** title, author and released (from its header), one or more tunes, a default tune, the
  speed (VBI or CIA) and the SID model it was made for.
- **What it doesn't have:** a length, lyrics, a title card or a picture. The player shows the .SID header as the
  title card, and the keyboard view works from the notes the program writes to the SID.
- **Tempo** works by changing how often the player is called.
- **Open:** does an album start at tune 1 (like a real album) or at the file's default tune? Proposed: tune 1,
  with the default tune marked in the track list.

## 5. Song endings for .SID

A .SID has no end marker: most tunes loop forever, some stop and leave silence, a few go quiet and start again.
SIDAmp works out each tune's ending in this order:

1. **The HVSC song-length list** (`Songlengths.md5`): a length for every tune of every HVSC file, matched by the
   file's fingerprint. Plain text, read from the device. (Going online is allowed for opt-in features, but playback never depends on it.)
   **Open:** bundle it with the app, or have the user point SIDAmp at their own copy?
2. **Scan ahead.** When a .SID is added (or first played), SIDAmp plays it silently, far faster than real time,
   for up to 10 minutes of song time, and watches for:
   - **Silence:** all voices off or the volume at zero for a few seconds: the true end. The song is cut right
     after the last note, like the Gap Killer does for .SAX.
   - **A loop:** the pattern of SID writes repeats exactly. SIDAmp then knows the loop point, plays the loop the
     set number of times and fades.

   The result is saved, so each tune is scanned once, and the time bar shows a real length from the start.
3. **Fallback:** a set length with a fade, for tunes that never repeat exactly and never go quiet.

Fades are for .SID only. .SAX songs keep their exact LN / ME endings (`SAX-FORMAT.md`).

**Config (proposed, a .SID section next to the Gap Killer):**

| Setting | Choices | Default |
| --- | --- | --- |
| Song end | length list, then scan, then fixed length | all three in that order |
| Loops before fading | 1, 2 | 1 |
| Fade | off, 5 s, 10 s | 5 s |
| Longest song | 2:00 to 10:00 | 3:00 |

## 6. Song titles and artists

The same rule for loose files and files on disk images, in both editions:

1. **.SAX tags win** (TI, AR, AL, YR, ...). .SAX is the way to carry correct titles (decided).
2. **Otherwise, the .MUS title card**, read with these rules:
   - skip lines with no letters, and lines that are only decoration (`****`, `----`, graphics characters);
   - skip date and copyright lines (`(C) ...`, `JANUARY 1988`);
   - **title** = the first line left, with decoration trimmed from both ends
     (`******HERE COMES THE SUN******` becomes `HERE COMES THE SUN`);
   - **artist** = a line starting `BY`, `RECORDED BY` or `MUSIC BY`, without those words;
   - `SID BY ...`, `6 VOICE BY ...` and similar name the **arranger** (AN), not the artist;
   - a title broken over two lines is joined while the lines keep spelling the file name
     (`THE WAY HE` / `MAKES ME FEEL` for `The_Way_He_makes_me_Feel.mus`);
   - if the first line doesn't match the file name and the file name is written as words (`Wedding_Rain`,
     lowercase or spaces), the file name is the title and that line is the artist (cards drawn in big
     PETSCII letters have no title text);
   - without a BY line, the artist is the first line left after the title;
   - graphics characters split the text, so big letters and frames never become stray letters;
   - capitals stay as written (it is C64 text).
3. **Last resort:** the file name (underscores become spaces); the artist is the folder or disk name.

Title cards are read when songs are added, not only when played, so the Library shows real titles (and the
length is measured at the same time, replacing today's 3:00 placeholder for .MUS).

**MusicBrainz lookup (planned).** With the cleaned title and artist, MusicBrainz can supply the original song's
title, artist, year and album (these are cover arrangements: the .MUS maker stays the arranger, AN).
- **PC tool (1.1):** looks up a whole folder, writes confident matches into .SAX tags and lists doubtful ones for
  review. Respects MusicBrainz's limit of about one lookup a second and identifies itself.
- **Android / Desktop:** an opt-in "Look up song info online" action, off by default, that sends only the title
  and artist. Playback never depends on it.
- **Optional:** the reviewed results for the CGSC folders as a bundled plain-text index, matched by file
  fingerprint (MusicBrainz core data is CC0). Ask Peter whether a CGSC title/author index already exists.

## 7. Timing and the time bar

The time bar always shows the length the song lists, never adjusted by a PAL/NTSC flag (Chris's rule). For
.SAX: LN / 60 seconds, since Sidplayer calls the player 60 times a second on PAL and NTSC alike. For .SID:
the length from section 5.

## 8. Order of work (proposed)

1. Disk images: header name, directory order, real .MUS lengths, album view.
2. .SID: libsidplayfp, PSID first, then RSID.
3. Subtunes as albums.
4. Song endings: length list, then scan ahead, then the Config section.

## index.csv (cgsc-indexer)

A folder may hold an `index.csv` written by cgsc-indexer (see that repository's `docs/INDEX-CSV.md`). Players read
it, never write it. For each loose .MUS whose name matches a row's `FILE` (and whose MD5 matches `MUS_MD5`, when
given), the row's filled-in tags replace what the title card says, `LN`/`ME` give the length and gapless end, and
`PIC` + `CROP` give the album art (CROP: 0 middle, 1 left, 2 right, as the .SAX PI crop byte; blank = middle).
Rows with `SOURCE` = `SAX` are skipped: a .SAX file's own tags rule.
