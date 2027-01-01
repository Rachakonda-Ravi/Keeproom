# Build Keeproom 1.1 locally

Use Windows, PowerShell 7, a JDK with Java 11 compilation support, Android SDK Platform 35 and Android SDK Build Tools 35.0.0. The published build was compiled with JDK 26.0.2. The minimum supported Android version is 10 (API 29). No Gradle dependencies, network keys or backend services are required.

## Compile and sign

1. Install a JDK and [Android SDK tools](https://developer.android.com/tools). Set JAVA_HOME to the JDK folder and ANDROID_HOME to the Android SDK folder.
2. Install platforms Android 35 and build-tools 35.0.0 with SDK Manager.
3. In the repository root, run the following in PowerShell 7.

~~~powershell
./build.ps1
~~~

If the SDK is in a nonstandard location, pass the paths explicitly.

~~~powershell
./build.ps1 -Jar "$env:ANDROID_HOME/platforms/android-35/android.jar" -Tools "$env:ANDROID_HOME/build-tools/35.0.0" -Jdk $env:JAVA_HOME
~~~

The script prompts for a signing password. It creates a private local signing key in .local/private.jks on the first build, then signs and verifies build/Keeproom.apk. Back up your local key privately and use the same password on later builds. Never commit a keystore or password. The official signing key is not included.

## Test safely

Use an emulator or a separate test device with USB debugging authorized.

~~~powershell
adb devices
adb install -r build/Keeproom.apk
adb shell am start -n in.omkar.merge/.Main
~~~

A self-signed build cannot update an official build with a different key. Uninstalling clears the private library. Keep your existing installation and use a separate device if you have data you need.

- Create a Project. Add two photos and two short audio files in alternating order. Select Crossfade and export. Verify duration and order.
- Select a photo and its audio, move the group and undo. In Manual Merge, split a clip, undo it, then preview.
- Create a Note, paste a link offline and check that a network notice appears. Leave access off. Create a Save and attach a file with an unknown format.
- Back up the test library to a ZIP, restore it, and verify that separate copies appear. Check the files before relying on the backup.
- Test application lock only on a device where you know the enrolled unlock method.

## Source map

| File | Responsibility |
| --- | --- |
| Main.java | Library, chat views, settings, selection, sharing and authentication |
| Job.java | Foreground import, backup and export jobs |
| Engine.java, Convert.java | Media analysis, encoding, audio conversion, muxing |
| Studio.java, Manual.java | Timeline editing, draft state and manual export |
| Effects.java, Demo.java | Transition rendering and preview |
| Output.java | Project settings and encoder capabilities |
| Archive.java | ZIP serialization and additive restore |
| Files.java | Read-only URI sharing |
| Updates.java | Optional GitHub release checks and offline reminders |
| Links.java | Optional HTTPS page titles |
| Numbers.java | Offline number template matching |
| Paper.java, Plumes.java | Original wallpapers |

This build produces a directly installable APK. A Play Store release would require a separate Android App Bundle workflow and compliance with the current Play target API and review requirements.
