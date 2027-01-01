# Keeproom

**A tablet workspace for narrated slideshows, notes and files.** Bring media in from Android's Share menu, arrange the messages and export a finished recording or video. Editing runs on the device. No account, ads or subscription.

[Download Keeproom 1.0 for Android](https://github.com/Rachakonda-Ravi/Keeproom/releases/download/v1.0/Keeproom-1.0.apk) · [Release notes and checksum](https://github.com/Rachakonda-Ravi/Keeproom/releases/tag/v1.0) · [Build guide](docs/BUILD.md) · [License](LICENSE)

![Manual Merge with the Coastline journal preview, media library and two editing tracks](docs/screenshots/timeline.png)

## Install

1. Use Android 10 or later. The tablet layout works best in landscape. Keeproom 1.0 was tested on a Samsung Galaxy Tab A11+.
2. Download the APK from the official release linked above. Compare its SHA-256 digest with the checksum attached to the release.
3. Open the APK. If Android asks, allow installation from the app you used to open it. You can turn this permission off immediately afterwards.
4. Open Keeproom. If updating from Merge Room, install over the existing app to preserve local data. The original package ID and signing identity are retained. Back up important work before updates.

## Make your first slideshow

Choose **+ → Project** in the Library and name it. Add a picture followed by its audio recording, then repeat. Each photo stays visible for its recording. Open the transition control next to the merge button to preview the effect. **Quick Merge** exports the result as a reply. Use **Save** to choose a destination or **Share** to send it to another app.

![A project with a photo, its audio and a finished 30-second merge](docs/screenshots/project.png)

- **Add several files** with the plus button in the bottom bar. You can also share directly from another app. Check the order, which depends on the sending app.
- **Collect multiple shares** groups several batches. Start collecting, keep Keeproom running, share each batch, then tap **Finish** and confirm the import. The temporary queue is held in memory.
- **Audio only** joins compatible recordings. **Video only** joins compatible clips without re-encoding. Use matching codecs, dimensions, track layouts and audio parameters. Slideshow quality and shape do not transcode existing videos.
- **Smart Merge** checks file order, compatibility, duration and duplicates. Review any warnings before exporting. It does not transcribe speech or verify that the narration matches the picture.
- **Manual Merge** opens a landscape editor. Drag clips, trim or split recordings, adjust photo boundaries and preview the timeline. Use the curved arrow to undo. Export returns to the project. A video used with photos supplies its soundtrack. This mode does not provide multi-layer video compositing.

## Arrange messages

Hold an input or use **Item options → Reorder**. Tap other inputs to select them. Drag the group or open the arrow beside **Drag**. To put two items in positions 19 and 20, choose **Send after number** and enter **18**. Use **0** for the beginning. Merged replies stay separate.

![Two selected inputs and the reorder menu](docs/screenshots/reorder.png)

**Suggest by number** checks a selected photo and nearby slides locally. It compares simple printed shapes for numbers 1–100 in Western, Devanagari and Telugu digits, plus a small set of ordinal words. It needs a clear, isolated label and two consistent neighbors. It can miss stylized or handwritten numbers. Review the proposal before moving anything.

## Keep notes and files

Choose **+ → Note** to write, paste, copy or share text and links. **+ → Save** adds arbitrary file attachments. Unknown formats can be stored even if no installed app can open them. Only open files you trust.

![Studio notes in a dark theme with a link and text messages](docs/screenshots/notes.png)

On tablets, swipe left across the Library to collapse it to initials. Swipe right on that strip to expand it. The sidebar button works with a mouse or a tap. Change this behavior under **Settings → Appearance**.

## Choose defaults or adjust one project

| Control | Starting value | Choices |
| --- | --- | --- |
| Merge mode | Quick Merge | Quick, Smart, Manual |
| Transition | Instant cut | 12 styles including Crossfade, Iris and Blinds |
| Slideshow quality | 720p | 720p, 1080p, 4K on supported encoders |
| Aspect ratio | Original | First photo, 16:9, 9:16, square |
| Transition duration | 0.5 s | 0.25–2 s, capped at half the incoming slide |

**New project defaults** are copied when a project is created. **Current project** changes only the selected project. The encoder can reject unsupported resolution and orientation combinations. If that happens, try a lower resolution or a standard aspect ratio.

![Project export settings in the tablet layout](docs/screenshots/settings.png)

Choose a theme per project or enable one theme for the library. There are eight color palettes and seven illustrated wallpapers plus a plain option.

![Color theme selection with the Lagoon theme active](docs/screenshots/theme.png)

Under **Export**, optional audio normalization estimates the level of each recording and limits gain by its peak. This converts the recordings to mono AAC and requires an extra decoding pass. Leave it off when the recording's original dynamics matter. Automatic saving adds a separate copy to Downloads/Keeproom.

## Backup and restore

![Backup and restore controls showing the local and cloud destinations](docs/screenshots/backup.png)

1. Open **Settings → Backup & restore** and decide whether to include merged replies.
2. Choose **Save locally** or **Save to cloud**. For cloud storage, open the Android file picker sidebar and choose an installed, signed-in document provider. Availability depends on the provider and device. Verify that the provider finishes uploading.
3. Keep the ZIP in a trusted location. It includes private content and **is not encrypted**. Backups are manual.
4. Select **Restore ZIP** and choose a Keeproom backup. Items are added as separate copies. Restoring preferences is optional. Network access and app lock are not imported.

Allow enough free space for the restored files. Version 1.0 limits backup metadata to 16 MiB and restores up to 1,000 library entries and 10,000 messages per entry. A ZIP is not proof of origin. Restore only backups you trust.

## Privacy and storage

- **Network access** is off by default. Turning it on permits title lookups for HTTPS links when sending notes. The destination website then receives a request. Offline links still show their domain. External browser and storage apps manage their own connections.
- **App lock** uses enrolled Android biometrics or device credentials when opening or returning to Keeproom. It also restricts screen capture. Files saved outside Keeproom and exported ZIPs are outside that lock.
- **Manage storage** lets you inspect large private files, clear temporary files and review downloads. Reset clears the app's private data. Files you saved elsewhere can survive reset or uninstall. Keep a verified backup before deleting data.
- The app uses Android's picker and share permissions for file access, a foreground service for long jobs, and optional completion notifications.

## Source and permissions

Built with native Android views and platform media codecs. See [the Windows build guide](docs/BUILD.md) for local builds and verification. The screenshots use a separate demonstration library with synthetic artwork and audio.

Keeproom is source-available under the [Keeproom Source-Available License 1.0](LICENSE). Private modifications and visibly linked GitHub source forks are permitted. Other publication or distribution, including APK redistribution, requires prior written permission. You may share links to this repository and its official releases. Your own content remains yours.
