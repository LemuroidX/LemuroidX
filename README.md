# Lemuroid Walker

Walk with a Pokémon from your active PC box in Red, Blue or Yellow. Every step earns one XP until the next level. If you’re 44 XP away, a 90-step walk earns 44 XP. A short walk still counts.

This is an experimental Android fork. It installs as **Lemuroid Walker** (`io.github.johnvondrashek.lemuroid.walker`) alongside the original app. The two installations have separate saves. Your ROM stays unchanged.

## Take a walk

1. In the original game, deposit the Pokémon in the current PC box, use **Save** in the game and quit the emulator. Keep a separate copy of that save.
2. Open Lemuroid Walker and select the folder containing your ROM. Long-press the game in the library, then tap **Gen 1 Walker**. If you renamed the file and the action is missing, give the game a custom name such as Pokémon Blue.
3. Tap **Import save** and select a copy of the 32 KB `.srm` or `.sav`. Check the box and confirm. Skip this step if you already play in Walker.
4. Pick a Pokémon and tap **Start walk**. Allow physical activity access. Android’s step counter works without GPS. The notification shows progress during the walk.
5. Long-press the game again, open **Gen 1 Walker** and tap **Return to PC**. Launch the game and choose **Continue**. Check your PC box. Loading a manual emulator state from before the walk can undo your progress.

**Use a copy for testing.** The walker targets the international Gen 1 save layout and English names. It does not support Japanese saves, save states, modified save layouts or party members. Walking skips level-up moves and evolutions. If the next level teaches a move you want, level up in the game instead.

### Copy an existing Blue save from F-Droid

If Android hides the original save folder, connect the phone to a computer with USB debugging enabled and authorize ADB. Quit the game first. This command copies saves with “Blue” in the filename into a new folder in Downloads. It leaves the originals in place.

```sh
adb -d shell 'dest="/sdcard/Download/Walker-$(date +%Y%m%d-%H%M%S)"; for f in /sdcard/Android/data/com.swordfish.lemuroid/files/saves/*[Bb][Ll][Uu][Ee]*.srm; do [ -f "$f" ] || { echo "No matching save found or access denied"; exit 1; }; mkdir -p "$dest" && cp -n "$f" "$dest/" && echo "$dest/${f##*/}"; done'
```

If your file has a different name, list the original saves with `adb -d shell ls -l /sdcard/Android/data/com.swordfish.lemuroid/files/saves/`. Access depends on your Android build. Never uninstall the original app to get at a save.

## What happens to the save

The game is reserved for one walk at a time. The Pokémon stays in its box on disk. Canceling leaves the save alone. If Android interrupts a walk, reopen the walker to resume counting or return with the recorded steps. Steps taken while the sensor is disconnected may be lost.

On return, Walker checks the original bytes before it changes the selected record’s XP, level and main checksum. It archives the old automatic resume point so the emulator starts from the updated save. The walker menu can export the current save, the latest pre-walk backup and the latest pre-import backup. Backups are local to the app. Export them before uninstalling.

## Build and test

With JDK 17 and the Android SDK (platform 35, build tools 34.0.0) installed, run

```sh
git clone --branch gen1-walker --single-branch --depth 1 --recurse-submodules --shallow-submodules https://github.com/JohnVonDrashek/Lemuroid.git LemuroidWalker
cd LemuroidWalker
./gradlew :lemuroid-app:testFreeDynamicDebugUnitTest :lemuroid-app:assembleFreeDynamicDebug --no-configuration-cache
adb -d install -r lemuroid-app/build/outputs/apk/freeDynamic/debug/lemuroid-app-free-dynamic-debug.apk
```

This free build downloads emulator cores on demand. Walks use the phone’s hardware step counter. No game files or player saves are included. Tests use synthetic saves and simulated counts. A physical phone is needed to verify counting with the screen off.

The [Gen 1 save offsets](https://github.com/kwsch/PKHeX/blob/master/PKHeX.Core/Saves/Substructures/Gen12/SAV1Offsets.cs), [record layout](https://github.com/kwsch/PKHeX/blob/master/PKHeX.Core/PKM/PK1.cs) and species growth groups were checked against PKHeX. The walking rate follows [the documented Pokéwalker behavior](https://www.serebii.net/heartgoldsoulsilver/pokewalker.shtml).

---

## Original Lemuroid project

The store links below install upstream Lemuroid.

[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png"
     alt="Get it on F-Droid"
     height="80">](https://f-droid.org/packages/com.swordfish.lemuroid/)
[<img src="https://play.google.com/intl/en_us/badges/images/generic/en-play-badge.png"
     alt="Get it on Google Play"
     height="80">](https://play.google.com/store/apps/details?id=com.swordfish.lemuroid)

## Description

Lemuroid is an open-source emulation project for Android based on Libretro. Its main goal is ease of use, good Android integration and a great user experience.

It originated from a rib of [Retrograde](https://github.com/retrograde/retrograde-android), but graduated to a standalone project integrating [LibretroDroid](https://github.com/Swordfish90/LibretroDroid).

|Screen 1|Screen 2|Screen 3|
|---|---|---|
|![Screen1](https://github.com/Swordfish90/Lemuroid/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg)|![Screen2](https://github.com/Swordfish90/Lemuroid/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg)|![Screen3](https://github.com/Swordfish90/Lemuroid/blob/master/fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg)|

### Supported Systems:
- Atari 2600 (A26) ([stella](https://docs.libretro.com/library/stella/))
- Atari 7800 (A78) ([prosystem](https://docs.libretro.com/library/prosystem/))
- Atari Lynx (Lynx) ([handy](https://docs.libretro.com/library/handy/))
- Nintendo (NES) ([fceumm](https://docs.libretro.com/library/fceumm/))
- Super Nintendo (SNES) ([snes9x](https://docs.libretro.com/library/snes9x/))
- Game Boy (GB) ([gambatte](https://docs.libretro.com/library/gambatte/))
- Game Boy Color (GBC) ([gambatte](https://docs.libretro.com/library/gambatte/))
- Game Boy Advance (GBA) ([mgba](https://docs.libretro.com/library/mgba/))
- Sega Genesis (aka Megadrive) ([genesis_plus_gx](https://docs.libretro.com/library/genesis_plus_gx/))
- Sega CD (aka Mega CD) ([genesis_plus_gx](https://docs.libretro.com/library/genesis_plus_gx/))
- Sega Master System (SMS) ([genesis_plus_gx](https://docs.libretro.com/library/genesis_plus_gx/))
- Sega Game Gear (GG) ([genesis_plus_gx](https://docs.libretro.com/library/genesis_plus_gx/))
- Nintendo 64 (N64) ([mupen64plus](https://docs.libretro.com/library/mupen64plus/))
- PlayStation (PSX) ([PCSX-ReARMed](https://docs.libretro.com/library/pcsx_rearmed/))
- PlayStation Portable (PSP) ([ppsspp](https://docs.libretro.com/library/ppsspp/))
- FinalBurn Neo (Arcade) ([fbneo](https://github.com/libretro/FBNeo/))
- Nintendo DS (NDS) ([desmume](https://docs.libretro.com/library/desmume/)/[MelonDS](https://docs.libretro.com/library/melonds/))
- NEC PC Engine (PCE) ([beetle_pce_fast](https://docs.libretro.com/library/beetle_pce_fast/))
- Neo Geo Pocket (NGP) ([mednafen_ngp](https://docs.libretro.com/library/beetle_neopop/))
- Neo Geo Pocket Color (NGC) ([mednafen_ngp](https://docs.libretro.com/library/beetle_neopop/))
- WonderSwan (WS) ([beetle_cygne](https://docs.libretro.com/library/beetle_cygne/))
- WonderSwan Color (WSC) ([beetle_cygne](https://docs.libretro.com/library/beetle_cygne/))
- Nintendo 3DS (3DS) ([citra](https://docs.libretro.com/library/citra/))

### Features:
- Android TV support
- Automatically save and restore game states.
- ROMs scanning and indexing
- Optimized touch controls
- Quick save/load
- Support for Zipped ROMs
- Display simulation (LCD/CRT)
- Gamepad support
- Local multiplayer
- Tilt input
- Customizable touch controls (size and position)
- Cloud save sync
- HD mode

### Languages:
You can help translate Lemuroid in your native language by going here: https://crowdin.com/project/lemuroid
