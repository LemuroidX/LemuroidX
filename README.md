# LemuroidX

LemuroidX is an independent Android emulator based on [Lemuroid](https://github.com/Swordfish90/Lemuroid). Long-press a game to find companion apps that work with your exact game file. Install them through Android and decide which ones may read the game or update its save.

**[Download LemuroidX for Android](https://github.com/JohnVonDrashek/LemuroidX/releases/download/lemuroidx-v3/LemuroidX-3.apk)** · [All APKs and source](https://github.com/JohnVonDrashek/LemuroidX/releases/tag/lemuroidx-v3) · [Build a plugin](https://github.com/JohnVonDrashek/LemuroidX-Plugins)

LemuroidX is the new name for Lemuroid Plugins. Install the APK over the previous preview to keep your saves and installed plugins.

This is a preview. Export your in-game save before testing it. If you are upgrading an earlier Walker build, finish your current walk first. The package ID is `io.github.johnvondrashek.lemuroid.walker`. The original F-Droid installation keeps its own saves.

## Get started

1. Install the host APK. If Android asks about installing from this source, allow the browser or file manager you used for the download.
2. Select a directory containing your own games. Long-press a game and tap **Plugins**.
3. Choose **Install**. If prompted, allow installs from LemuroidX, go back and confirm the installation. Tap **Done**.
4. Tap **Enable**, review the requested access, then open the plugin. The companion apps launch from the selected game.
5. Use **Refresh** to check for catalog updates. **Disable** revokes access for this game. The trash icon opens Android's uninstaller for the whole plugin.

| Plugin | Works with | Access |
| --- | --- | --- |
| Gen 1 Walker | Uncompressed English Pokémon Blue, US/Europe revision matching the catalog | Selected ROM, battery save and Android step counter |
| Game Details | Any readable game | Game title, system, save filename and SHA-256 fingerprint |

The host matches the game's SHA-256 fingerprint locally. The catalog request includes no ROM, save or game fingerprint. Walker reads game information and graphics from the selected cartridge file on the phone. No game files, saves, cartridge graphics or BIOS files are provided. The host downloads emulator cores separately.

Only install plugins from publishers you trust. Each is an Android application with its own code and permissions. A signature identifies a publisher and protects file integrity. It cannot guarantee that an app is safe. This host verifies signed catalogs and APK hashes, package IDs, version codes and signing certificates. Additional catalogs require an explicit trust decision. Check their key fingerprints independently.

## Source and licensing

Modified by John VonDrashek on 9 December 2026. This fork adds the plugin host, a signed catalog browser, scoped save access, a walking companion and an Android SDK with a sample app. The emulator and these additions are available under [GNU GPL v3](COPYING), without warranty. Individual files retain their original copyright notices and license options. See the [third-party notices](plugin-api/src/main/assets/open-source/NOTICE.txt) and [release dependency list](plugin-api/src/main/assets/open-source/runtime-dependencies.tsv).

This project is independent of the upstream emulator and game publishers. Names of games identify compatibility. Trademarks and game artwork belong to their respective owners.

## Build from source

Use JDK 17, Android SDK Platform 35 and Android SDK Build Tools 34.0.0. Set ANDROID_HOME to the SDK directory. From the extracted source directory, run

```sh
./gradlew :lemuroid-app:assembleFreeDynamicRelease :walker-plugin:assembleRelease :plugin-starter:assembleRelease :walker-plugin:testDebugUnitTest --no-configuration-cache
```

The free dynamic build does not require the emulator core submodule. Release APKs are unsigned. Use your own signing keys for your own builds. The optional cartridge tests run when WALKER_BLUE_ROM points to a supported local game file. Release signing keys stay outside the source tree. See [the release guide](RELEASING.md) for source locations, signing and catalog verification.

## How the API works

The [SDK](plugin-api/src/main/java/io/github/lemuroid/plugins/GameLink.kt) exposes a scoped game link to a separate Android activity. The [starter](plugin-starter) reads metadata. [Walker](walker-plugin) also reads a game snapshot and can propose a save replacement. The host checks the caller and current save, backs up the previous file and archives the automatic resume point before replacing the file. The [catalog repository](https://github.com/JohnVonDrashek/LemuroidX-Plugins) shows how to sign and add a separate source.

## Walking rules

Walk with a Pokémon from your active PC box in the unzipped English US/Europe Blue game. One recorded step earns one XP. You can cross multiple levels without touching the phone. Any XP left over counts toward the next level. Blue stops at level 100.

Choose **Return to PC** whenever you’re ready. Walker keeps counting through review. It works through the levels in order using the moves, PP, base stats and level evolutions in your cartridge. A new move fills an empty slot automatically. When all four slots are full, pick a move to replace or skip the new one. HM moves are locked. You can evolve, wait a level or defer evolution for the rest of the walk. Later moves depend on that choice. Item and trade evolutions stay in the game.

You can undo choices, see stat changes by level and check the XP going toward the next level. Only **Apply and return to PC** writes your decisions into the save. **Back to walk** keeps your steps and discards pending choices. Canceling a walk discards its XP.

Walking keeps existing stat experience and individual values. Battles still earn extra stat experience. Walker accounts for the change in maximum HP, leaves fainted Pokémon fainted and preserves nicknames. Blue recalculates the party stats on withdrawal.

### Copy an existing Blue save from F-Droid

If Android hides the original save folder, connect the phone to a computer with USB debugging enabled and authorize ADB. Quit the game first. This command copies saves with “Blue” in the filename into a new folder in Downloads. It leaves the originals in place.

```sh
adb -d shell 'dest="/sdcard/Download/Walker-$(date +%Y%m%d-%H%M%S)"; for f in /sdcard/Android/data/com.swordfish.lemuroid/files/saves/*[Bb][Ll][Uu][Ee]*.srm; do [ -f "$f" ] || { echo "No matching save found or access denied"; exit 1; }; mkdir -p "$dest" && cp -n "$f" "$dest/" && echo "$dest/${f##*/}"; done'
```

If your file has a different name, list the original saves with `adb -d shell ls -l /sdcard/Android/data/com.swordfish.lemuroid/files/saves/`. Access depends on your Android build. Never uninstall the original app to get at a save.

## What happens to the save

The game is reserved for one walk at a time. The Pokémon stays in its box on disk. Canceling leaves the save alone. If Android interrupts a walk, reopen the walker to resume counting or return with the recorded steps. Walker keeps the step count and last sensor reading together, so it can recover increments reported by the hardware after a service restart on the same boot. Steps the phone never reports cannot be recovered.

On return, Walker checks the original bytes before writing the reviewed changes, including evolved box entries, Pokédex flags and the main checksum. It archives the old automatic resume point so the emulator starts from the updated save. The walker menu can export the current save, the latest pre-walk backup and the latest pre-import backup. Backups are local to the app. Export them before uninstalling.
