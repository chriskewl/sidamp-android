# SIDAmp .SAX File Format Spec

Draft, December 2026 · by Chris Kewl · part of SIDAmp. Copied from sidamp-cbm/docs/SAX-FORMAT.md (the master copy; keep in step).

## Overview

A .SAX file is one Sidplayer song in one file: the .MUS, the .STR (stereo), up to six more parts for more SIDs (.SA3-.SA8), the .WDS (lyrics), the tags and the timing, packed in typed sections that any reader can skip. It is the same bytes on a disk image, an SD card or a PC, so a song can be copied, mailed or archived without losing its parts.

- **SIDAmp** plays .SAX directly (reader in MAIN.OBJ, in the room the 12K song buffer freed), next to .MUS.
- **SIDAmp Studio** packs .MUS/.STR/.WDS plus tags into .SAX, extracts them back, and opens a .SAX for editing.
- **The PC tool (1.1)** reads and writes .SAX, converts .SAX to MP3/FLAC with an .LRC lyrics file and ID3 tags, and converts .SID to and from .SAX.

Design rules: every part of the song is stored byte-for-byte as its own file would be, so extracting gives identical .MUS/.STR/.WDS files; a reader skips any section it doesn't know; the header says which reader version a file needs.

## File layout

A .SAX file is a 6-byte header followed by sections, ending with an EN section. On a C64 disk it is a PRG file; the first two bytes ("SA") are where a PRG keeps its load address, so the PC file and the C64 file are the same bytes.

| Offset | Size | Value | Meaning |
| --- | --- | --- | --- |
| 0 | 3 | $53 $41 $58 ("SAX") | Magic |
| 3 | 1 | $01 | Format version (raised whenever sections are added) |
| 4 | 1 | $01 | Minimum reader version (raised only when an older reader would play the file wrongly) |
| 5 | 1 | $06 | Header size: readers skip to this offset for the first section |
| 6 | ... | sections | Type, length, value, repeated until EN |

All numbers are little-endian (low byte first), as on the C64. Tag text is plain ASCII (see Tags).

## Section format

Every section is a 2-letter type, a 2-byte length and that many bytes of value, so a reader can step over any section in one jump.

| Bytes | Meaning |
| --- | --- |
| 2 | Type: two PETSCII capitals, e.g. PT, WD, TI |
| 2 | Length of the value in bytes, 0-65535 |
| length | The value |

Rules:

- **Must-understand sections:** if the first letter of the type has bit 7 set, a reader that doesn't know the type must refuse the file. Otherwise a reader skips any type it doesn't know.
- **Each type at most once**, except PT, which appears once per music part. If a file holds a type (or a part number) more than once anyway, readers use the first and ignore the rest.
- **Writers use the canonical order** (FL, tags, LN, ME, MX, PT parts in order, WD, PI, EN): small facts first so a reader can list a song without reading its music, and the optional picture last so a reader can stop early. Readers accept any order.
- **EN (length 0) ends the file.** A file that ends without EN is cut short; a reader may still play it if part 1 arrived whole.
- **Bad data never stops playback when the music is intact.** A section whose length runs past the end of the file ends the file there. FL, LN or ME with the wrong length is ignored. A PT with a part number outside 1-8 is skipped. A PI with a picture of the wrong size is skipped. Text with characters outside the tag set is shown with a space in their place.

## Section types (format version 1)

PT part 1 is the only required section; everything else is optional.

| Type | Value | Notes |
| --- | --- | --- |
| FL | 1 byte of flags | Bits 0-2: number of music parts minus 1 (0 mono, 1 stereo, up to 7 for 8 parts). Bits 3-4: video, 00 unknown, 01 PAL, 10 NTSC, for information only, since timing is the same on both (Studio writes the machine it ran on; the PC tool writes unknown). Bit 5: the file has lyrics (WD), so a player can tell from the first block. Bits 6-7: 0 |
| PT | 1 byte part number, then that music file byte for byte (load address included) | Part 1 = .MUS (required; left SID, voices 1-3). Part 2 = .STR (right SID, voices 4-6). Parts 3-8 = .SA3-.SA8, one more SID each, for the C64U/Ultimate 64's up to 8 SIDs. Default stereo placement: odd parts (1, 3, 5, 7) left, even parts (2, 4, 6, 8) right. One PT per part, in part order. A player plays the parts it has SIDs for and skips the rest |
| WD | The .WDS file, byte for byte | Lyrics; extended words (graphics cells appended) are stored as they are |
| LN | 3 bytes: song length in player ticks | Written by Studio, read by SIDAmp for the time bar (no SONGTIME file needed) |
| ME | 3 bytes: music end in player ticks | Where the last note finishes; SIDAmp's GAPLESS ends the song here |
| PI | 1 byte picture type, 1 crop byte, then the picture file byte for byte | Type 1: Koala, 10003 bytes, loads at $6000. Type 2: Doodle, 9218 bytes, loads at $5C00. Types 3-255 reserved for other stock pictures. C64U pictures (.FPI) go in PU (see Pictures and album art). A reader skips a type it doesn't know |
| WR | Text: what wrote the file | e.g. "SIDAMP STUDIO V1.00", "SAXTOOL 1.1" |
| MX | 1 byte per music part, in part order: 0 default, 1 left, 2 right, 3 center | How the song wants its parts mixed. All parts center = a mono mix of a stereo (or 8-part) song. Without MX, or for a part with no byte or 0, the default applies: odd parts left, even parts right. For players that mix in software (Android, Desktop); on the C64 the hardware decides which speaker each SID feeds, so SIDAmp may only show it. (Added 2026-12-06.) |
| EN | Nothing (length 0) | End of the file |

**Music type (reserved for format version 2, added 2026-12-18).** Every file in format version 1 holds Compute!'s Sidplayer music (the PT parts above). Version 2 is meant to carry other kinds of music in the same container (for example a newer, tracker-friendly song format), and the kind is named by a **TY** section:

- **A file without TY holds Sidplayer music.** So every version 1 file is already a correct version 2 file, and writers of Sidplayer songs never need TY.
- **TY value:** 1 byte, the music type. 1 = Sidplayer (may be written, means the same as no TY). Other values are reserved until version 2 defines them.
- **Any music type other than Sidplayer goes in a must-understand TY** (the T with bit 7 set) and raises the minimum reader version, so an older reader refuses the file ("needs a newer player") instead of playing other data as Sidplayer music.
- The tag, length, lyrics and picture sections mean the same for every music type.
- **Every music type must be playable on a Commodore machine.** No type is defined without a Commodore player; players for PCs and phones may exist too, but never only them.

**Tags** are text sections, up to 64 bytes each, with no end byte (the length says where they stop). The text is plain ASCII limited to what both a PC and a C64 can show: space, A-Z, a-z, 0-9 and punctuation except \\ ^ \_ \` { | } \~. A PC reads it as is; Studio converts to and from PETSCII on load and save, so capitals come out right on both. The PC tool turns accented letters into plain ones (é becomes e) and refuses any other character with a warning. Readers show any character outside the set as a space:

| Type | Tag | ID3 frame (PC tool) |
| --- | --- | --- |
| TK | Track ("3" or "3/12") | TRCK |
| TI | Title | TIT2 |
| AR | Artist | TPE1 |
| AL | Album | TALB |
| YR | Year of the song | TYER / TDRC |
| RD | Released: the date the file was packaged (YYYY-MM-DD) | TXXX "RELEASED" |
| SD | SID date: when the arrangement was released, from its title card (YYYY-MM, or YYYY when only the year is known) | TXXX "SID DATE" |
| GN | Genre | TCON |
| BP | BPM | TBPM |
| CO | Composer | TCOM |
| LY | Lyricist | TEXT |
| AN | Arranger (SIDranged by) | TPE4 |
| SY | Synced by (who timed the lyrics) | TXXX "SYNCED BY" |

**Dates.** RD and SD use ISO 8601 with dashes, so they sort as plain text.

- **RD:** the day the file was packaged, YYYY-MM-DD.
- **SD:** when the SID arrangement came out, YYYY-MM, or YYYY when only the year is known. No month is made up.
- **YR:** the original song's year.
- **Reading a title card:**
    - Month names, abbreviations, misspellings and numbers all count; a full date keeps only month and year.
    - A two-digit year is 20xx if that year has already come, otherwise 19xx: "10/10/11" is 2011-10, "(C) '58" is 1958.
    - Halloween = 10, Christmas = 12.
    - The .MUS title card wins over the .WDS.
    - An SD before 1982 (before the C64 came out) is filled in but flagged, since it is probably the original song's year.
    - A typed SD is never overwritten.
- **Display:** players may show SD any way they like, such as 03/1987 or MARCH 1987.

A player tick is one call of the music player. Sidplayer runs the music on its own CIA timer, not on the video frame, so the player is called 60 times a second on both PAL and NTSC. Three bytes cover over 3 days of playing time. A PC tool gets seconds by dividing by 60. (Revised 2026-12-06: the first draft said 50 a second on PAL.)

## Pictures and album art (proposal, not final)

A .SAX can carry two pictures, one per kind, each in its own section: PI for every C64 and PU for the C64U. A reader skips the kind it can't show without opening it.

| Section | Holds | Size | Shown by |
| --- | --- | --- | --- |
| PI | Classic picture: type byte (1 Koala, 2 Doodle), crop byte, then the picture file byte for byte | Koala 10,003 bytes, Doodle 9,218 | Every C64; Android and Desktop as a fallback |
| PU | C64U enhanced picture: type byte (128 = an .FPI file), crop byte, then the .FPI file byte for byte | 384 x 256, 16 colors a pixel: 49,168 bytes, or more with a palette (see FPI below) | SIDAmp C64U edition; Android and Desktop as a fallback |

- **Crop byte (album art):** the byte after the type says where players that show square art take the square from: 0 = middle (default), 1 = left, 2 = right; other values reserved. On a Koala the square is 200 x 200 on screen (100 Koala pixels across); a centered square leaves 60 screen pixels on each side.
- **PU holds an .FPI file** (the C64U picture format made by Chris Kewl's converter), copied in unchanged, so a C64U player can show it directly. Types 129-255 are reserved for other C64U formats; a reader skips a type it doesn't know.
- **FPI layout** (as read from real files; the converter's own notes are the final word):
  - Header, 16 bytes: "FPIC", version (1), flags, width (384, 2 bytes low first), height (256, 2 bytes low first), 1 byte (1), byte-columns (192), 4 bytes of 0.
  - Flags 3: the picture's own palette follows the header: 48 bytes, 16 colors as red, green, blue (0-255), color 0 first. Without it, the standard C64 colors.
  - Pixels, 49,152 bytes, in columns: 192 columns, each one byte (two pixels) wide and 256 rows tall, top to bottom, left column first. In each byte the low nibble is the left pixel, the high nibble the right one.
  - Some files end with 304 more bytes (a 256-byte color table and a 48-byte palette, for older firmware). Readers that don't need it ignore it.
- **Order:** the pictures go last, as WD, PI, PU, EN. The C64 reads only what it needs and closes the file: a stock C64 stops after PI, a C64U after PU.
- **Which picture a player uses:** players on phones and PCs may use an online cover if the user allows lookups, else a crop of PU, else a crop of PI. The SIDAmp C64U edition uses PU, else PI. A stock C64 uses PI only.
- **No modern image section (JPG/PNG).** Most CGSC songs are covers of commercial songs, so their real album art is copyrighted and should not travel inside the file. Art drawn for the C64 is new work. Readers already skip unknown sections, so a cover section can still be added in a later format version.
- **Keeping pictures:** any writer that saves a .SAX copies PI and PU through unchanged.

## Compatibility and versioning

Old players keep playing new files, and new players play every old file, as long as the minimum reader version allows it.

- **A reader checks byte 4 first.** If the file needs a newer reader than it is, it shows NEEDS NEWER SIDAMP (or STUDIO) and stops; it never guesses.
- **New information goes in new section types.** That raises the format version (byte 3) but not the minimum reader version, so older readers skip the new sections and play the song.
- **The minimum reader version rises only** when a change would make an older reader play wrongly; the change then also uses a must-understand type (bit 7 set), so the refusal is explicit.
- **The header can grow:** readers start at the offset in byte 5, so later versions can add header bytes without breaking anything.
- **Writers never drop sections they don't understand** when they rewrite a file (Studio re-saving a .SAX made by a newer tool keeps those sections as they were).

## Reading and writing

**SIDAmp**

- Lists .SAX files in the playlist next to .MUS; the title comes from TI when present, else the file name. The part count comes from FL, lyrics from the presence of WD. .SA3-.SA8 files are companion files like .STR and .WDS and are never listed as songs.
- Plays by streaming the file once: part 1 to the song buffer at $0801, part 2 right after it, WD to the lyrics buffer, LN and ME to the time bar and GAPLESS. The 12K limit for parts 1 and 2 together is the same as for .MUS plus .STR. SIDAmp 1.x skips parts 3-8.
- Pictures: on a stock machine, Config chooses LYRICS or PICTURES, since memory holds one or the other; an enhanced machine shows both. Until picture display is built, SIDAmp skips PI.
- Skips any section it doesn't know.
- Caches a .SAX in the REU like a .MUS.

**SIDAmp Studio**

- **Pack:** writes NAME.SAX from NAME.MUS/.STR/.SA3-.SA8/.WDS plus the tags and timing it knows (title card, song length, music end, video system).
- **Extract:** writes the loose files back out, byte-identical; the tags are not kept in those files.
- **Edit tags:** tags are typed on the C64 in Studio. Saving writes a fresh file: tags first, then the music parts copied through untouched, and any section Studio doesn't know (a picture added on a PC, say) kept as it was.
- **Save box:** three choices: classic .MUS / .STR / .WDS, .SAX, or both. The highlighted default is the format the song was loaded in. Before saving both, Studio checks the free blocks and says so if they won't fit.
- **Work copies** (.WIP, .WIN) and backups (.BAK) use the same container, so a work copy carries its tags too.

**PC tool (1.1)**

- Packs and extracts like Studio, with tags edited on the PC and kept within the shared ASCII set above.
- Converts .SAX to MP3 or FLAC with an .LRC file (timed lyrics from WD) and ID3 tags from the tag table above.
- Converts .SID to and from .SAX where the .SID holds Sidplayer music.

## Worked example: VAN HALEN.SAX

VAN HALEN.MUS (10,487 bytes, mono, no lyrics) packed with a title becomes a 10,535-byte .SAX: 48 bytes more than the .MUS.

```
0000: 53 41 58 01 01 06 46 4C 01 00 08 54 49 09 00 56
0010: 41 4E 20 48 41 4C 45 4E 57 52 0B 00 53 41 58 54
0020: 4F 4F 4C 20 30 2E 31 50 54 F8 28 01 33 10 8C 17
...
2917: 29 2D 32 36 33 2D 30 38 35 38 0D 00 45 4E 00 00
```

| Offset | Bytes | Meaning |
| --- | --- | --- |
| $0000 | 53 41 58 01 01 06 | "SAX", format 1, needs reader 1, sections start at 6 |
| $0006 | 46 4C 01 00 08 | FL, 1 byte: $08 = 1 part (mono), PAL |
| $000B | 54 49 09 00 + 9 bytes | TI, "VAN HALEN" |
| $0018 | 57 52 0B 00 + 11 bytes | WR, "SAXTOOL 0.1" |
| $0027 | 50 54 F8 28 01 + 10,487 bytes | PT part 1, the .MUS file as it is (starting with its own load address 33 10) |
| $2923 | 45 4E 00 00 | EN, end of file |

## Decisions (signed off 2026-12-03)

- **Timing:** LN and ME in player ticks (player calls), 60 a second on PAL and NTSC; a PC divides by 60. (Changed 2026-12-06.)
- **Tag text:** plain ASCII in the set both a PC and a C64 can show; Studio converts to PETSCII, the PC tool keeps tags within the set.
- **Tag length:** 64 bytes.
- **Disk file type:** PRG, like .SID and .MUS files.
- **Pictures on a stock machine:** lyrics or pictures, chosen in Config; the file always keeps PI.
- **Studio's save:** classic files, .SAX, or both.
- **Music parts:** 1-8 (.MUS, .STR, .SA3-.SA8), so the C64U port can add SIDs without a format change. Odd parts play left, even parts right, unless the song's MX section says otherwise (Android and Desktop honor MX; the C64's hardware decides). (Added 2026-12-06.)

---

*Note: .SAX is also SIDAmp's internal format. Studio's work-in-progress songs (.WIP, .WIN) and backups (.BAK) are .SAX files under another extension, so one reader and one writer handle songs, work copies and backups alike.*
