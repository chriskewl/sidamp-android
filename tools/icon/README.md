# Launcher icon

The app icon is the C64 edition's bolt (`bolt.py`, copied from sidamp-cbm `tools/bolt.py`) on black.
`python3 tools/icon/build_icon.py` writes `res/drawable/ic_launcher_foreground.xml` and
`ic_launcher_monochrome.xml` (Android 13+ themed icons). The same pixels are in
`format/C64Bolt.kt` for the covers and the Retro theme.
