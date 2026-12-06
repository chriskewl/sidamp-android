# Privacy Policy for SIDAmp (`org.sidamp.player`)

**Effective Date:** December 5, 2026

SIDAmp is free, open-source software licensed under the GNU General Public License v3.0 (GPLv3).

1. **Zero Data Collection:** SIDAmp does **not** collect, transmit, store, or share any personal information, analytics, telemetry, crash logs, device identifiers, or usage data.
2. **Offline Operation:** SIDAmp does not request internet permission (`android.permission.INTERNET` is omitted from `AndroidManifest.xml`). All audio synthesis, `.SAX`/`.MUS`/`.STR`/`.WDS` parsing, and disk image reading happen 100% locally on your device.
3. **Storage Access:** When you select songs, folders, or Commodore disk images, SIDAmp uses Android's standard Storage Access Framework (SAF) strictly in read-only mode to play your local music files and remember your bookmarked folders and favorites locally on your device.
4. **Android Auto:** When connected to Android Auto, track metadata and album artwork are rendered locally to your vehicle's head unit via AndroidX Media3 without external network communication.

For questions or source code inspection, visit the official SIDAmp GitHub repository: https://github.com/chriskewl/sidamp-android
