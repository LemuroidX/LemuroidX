# LemuroidX

LemuroidX is a fork of [Lemuroid](https://github.com/Swordfish90/Lemuroid) for Android that adds support for per-game plugins. Long-press a game to see which plugins work with it. You decide what to install and which plugins can read the game or update its save.

**[Download LemuroidX for Android](https://github.com/JohnVonDrashek/LemuroidX/releases/download/lemuroidx-v3/LemuroidX-3.apk)** · [Emulator release](https://github.com/JohnVonDrashek/LemuroidX/releases/tag/lemuroidx-v3) · [Build a plugin](https://github.com/JohnVonDrashek/LemuroidX-Plugins)

LemuroidX is the new name for Lemuroid Plugins. Install the APK over the previous preview to keep your saves and installed plugins.

This is a preview. Export your in-game save before testing it. The package ID is `io.github.johnvondrashek.lemuroid.walker`. The original F-Droid installation keeps its own saves.

## Get started

1. Install the host APK. If Android asks about installing from this source, allow the browser or file manager you used for the download.
2. Select a directory containing your own games. Long-press a game and tap **Plugins**.
3. Choose **Install**. If prompted, allow installs from LemuroidX, go back and confirm the installation. Tap **Done**.
4. Tap **Enable**, review the requested access, then open the plugin. The companion apps launch from the selected game.
5. Use **Refresh** to check for catalog updates. **Disable** revokes access for this game. The trash icon opens Android's uninstaller for the whole plugin.

## Available plugins

| Plugin | Works with | Access |
| --- | --- | --- |
| [Game Details](https://github.com/JohnVonDrashek/LemuroidX-Plugins/tree/main/plugin-starter) | Any readable game | Game title, system, save filename and SHA-256 fingerprint |
| [Gen 1 Walker](https://github.com/JohnVonDrashek/Gen1-Walker) | Uncompressed English Pokémon Blue, US/Europe revision matching the catalog | Selected ROM, battery save and Android step counter |

## How plugin access works

LemuroidX checks the game's SHA-256 fingerprint against the signed catalog on your phone. The catalog request includes no ROM, save or game fingerprint. No game files, saves, cartridge graphics or BIOS files are provided. The host downloads emulator cores separately.

Only install plugins from publishers you trust. Each is an Android application with its own code and permissions. A signature identifies a publisher and protects file integrity. It cannot guarantee that an app is safe. This host verifies signed catalogs and APK hashes, package IDs, version codes and signing certificates. Additional catalogs require an explicit trust decision. Check their key fingerprints independently.

## Source and licensing

Modified by John VonDrashek on 9 December 2026. This fork adds per-game plugins, a signed catalog browser, scoped save access and an Android SDK. The emulator and these additions are available under [GNU GPL v3](COPYING), without warranty. Individual files retain their original copyright notices and license options. See the [third-party notices](lemuroid-app/src/main/assets/open-source/NOTICE.txt) and [release dependency list](lemuroid-app/src/main/assets/open-source/runtime-dependencies.tsv).

This project is independent of the upstream emulator and game publishers. Names of games identify compatibility. Trademarks and game artwork belong to their respective owners.

## Build from source

Use JDK 17, Android SDK Platform 35 and Android SDK Build Tools 34.0.0. Set ANDROID_HOME to the SDK directory. From the extracted source directory, run

```sh
./gradlew :lemuroid-app:assembleFreeDynamicRelease --no-configuration-cache
```

The free dynamic build does not require the emulator core submodule. Release APKs are unsigned. Use your own signing keys for your own builds. Release signing keys stay outside the source tree. See [the release guide](RELEASING.md) for source locations, signing and catalog verification.

## How the API works

Gradle downloads the version of GameLink pinned in [the app build file](lemuroid-app/build.gradle.kts). The [GameLink SDK](https://github.com/JohnVonDrashek/LemuroidX-Plugins/tree/main/plugin-api) exposes a scoped game link to a separate Android activity. A plugin can request metadata, read a game snapshot or propose a save replacement, depending on the access you grant it. See [Game Details](https://github.com/JohnVonDrashek/LemuroidX-Plugins/tree/main/plugin-starter) in LemuroidX-Plugins for a working example. The host checks the caller and current save, backs up the previous file and archives the automatic resume point before replacing the file. The [catalog repository](https://github.com/JohnVonDrashek/LemuroidX-Plugins) shows how to sign and add a separate source.
