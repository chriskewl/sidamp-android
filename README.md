# SIDAmp for Android (`org.sidamp.player`)

**SIDAmp** is a 100% free, GPLv3-licensed Commodore 64 / 128 Sidplayer chiptune player for Android and **Android Auto**, supporting `.SAX` single-file containers, classic `.MUS` / `.STR` / `.WDS` stereo & karaoke sets, and `.D64` / `.D71` / `.D81` / `.DNP` disk images.

## Highlights

* **Single-File `.SAX` Format v1:** Plays `.MUS` (Voices 1–3), `.STR` (Voices 4–6), and `.SA3`–`.SA8` (up to 8 concurrent SIDs), renders embedded **Koala** (`10,003` bytes) and **Doodle** (`9,218` bytes) C64 artwork, displays all 12 `.SAX` metadata tags, and honors exact `LN` tick duration and `ME` gapless cutoffs.
* **Classic `.MUS` / `.STR` / `.WDS` Auto-Pairing:** Point SIDAmp at any CGSC folder and it automatically pairs companion `.STR` stereo files and `.WDS` lyrics.
* **Direct Disk Image Mounting:** Open `.D64`, `.D71`, `.D81` (including 1581 CBM partitions), and `.DNP` images directly without extracting files first.
* **Selectable MOS 6581 vs. MOS 8580 SID Synthesis:** Switch between the warm analog nonlinear filter curve of the **MOS 6581** and the crisp exponential filter & combined waveforms of the **MOS 8580** live inside **Settings**.
* **First-Class Android Auto Support:** Browse *Favorites*, *All Songs*, *Folders & Disks*, or trigger voice search directly from your car's head unit with nearest-neighbor upscaled C64 pixel art.
* **100% FOSS & Store-Ready:** No ads, no tracking, no proprietary SDKs; it only uses the network when you ask it to (opt-in features, off by default, such as casting to a Chromecast on your own Wi-Fi, done with SIDAmp's own open code rather than Google's Cast library), and `dependenciesInfo` disabled for reproducible **F-Droid**, **IzzyOnDroid**, **Obtainium**, and **Google Play** builds.

---

## Building & Publishing Releases on GitHub

You do **not** need Android Studio installed locally to build `.apk` and `.aab` packages:

1. Create a new public GitHub repository (e.g., `sidamp-android`) and upload/push the contents of this archive.
2. GitHub Actions (`.github/workflows/build-release.yml`) automatically runs unit tests and builds Debug/Release APKs + Google Play `.aab` bundles on every push.
3. **Optional Signing Secrets (for Google Play, IzzyOnDroid & Obtainium):**
   Generate an upload/release keystore once:
   ```bash
   keytool -genkeypair -v -keystore sidamp-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias sidamp
   base64 -w 0 sidamp-release.jks > keystore.b64
   ```
   Add four repository secrets under **Settings -> Secrets and variables -> Actions**:
   * `ANDROID_KEYSTORE_BASE64` (contents of `keystore.b64`)
   * `ANDROID_KEYSTORE_PASSWORD`
   * `ANDROID_KEY_ALIAS` (`sidamp`)
   * `ANDROID_KEY_PASSWORD`
4. Tag any release (`git tag v1.0R2 && git push origin v1.0R2`) and GitHub Actions will automatically compile, sign, and attach the `.apk` and `.aab` files to **GitHub Releases**.

---

## Enabling Android Auto for F-Droid / GitHub APK Installs

Apps installed directly from **Google Play** appear on Android Auto automatically. If you install SIDAmp via **F-Droid**, **IzzyOnDroid**, **Obtainium**, or a direct GitHub `.apk`, Android Auto hides non-Play media apps until you flip one setting on your phone:

1. Open **Settings -> Connected devices -> Connection preferences -> Android Auto** on your Android phone.
2. Scroll to the bottom and tap **Version** 10 times to unlock Developer Mode.
3. Tap the three-dot menu (top right) -> **Developer settings** -> check **Unknown sources**.

*(Pro Tip for USB / ADB sideload testing: installing with `adb install -r -i "com.android.vending" app-debug.apk` marks the package with Play Store installer origin so Android Auto shows SIDAmp in your car launcher immediately!)*

---

## Credits & License

* **Creator & Original C64 SIDAmp / .SAX Architecture:** Chris Kewl
* **Co-Developer (Android & Android Auto Port):** Mr. Meeseeks (*"Caaan do!"*)
* **License:** GNU General Public License v3.0 (`LICENSE`).
