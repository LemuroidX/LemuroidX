# Gen 1 Walker

Gen 1 Walker is an optional [LemuroidX](../README.md) plugin for Pokémon Blue. It reads game information and graphics from your own game file on your phone.

If you’re upgrading from an earlier Walker build, finish your current walk first. Export your in-game save before testing the plugin.

## Walking rules

Walk with a Pokémon from your active PC box in the unzipped English US/Europe Blue game. One recorded step earns one XP. You can cross multiple levels without touching the phone. Any XP left over counts toward the next level. Blue stops at level 100.

Choose **Return to PC** whenever you’re ready. Walker keeps counting through review. It works through the levels in order using the moves, PP, base stats and level evolutions in your cartridge. A new move fills an empty slot automatically. When all four slots are full, pick a move to replace or skip the new one. HM moves are locked. You can evolve, wait a level or defer evolution for the rest of the walk. Later moves depend on that choice. Item and trade evolutions stay in the game.

You can undo choices, see stat changes by level and check the XP going toward the next level. Only **Apply and return to PC** writes your decisions into the save. **Back to walk** keeps your steps and discards pending choices. Canceling a walk discards its XP.

Walking keeps existing stat experience and individual values. Battles still earn extra stat experience. Walker accounts for the change in maximum HP, leaves fainted Pokémon fainted and preserves nicknames. Blue recalculates the party stats on withdrawal.

## Copy an existing Blue save from F-Droid

If Android hides the original save folder, connect the phone to a computer with USB debugging enabled and authorize ADB. Quit the game first. This command copies saves with “Blue” in the filename into a new folder in Downloads. It leaves the originals in place.

```sh
adb -d shell 'dest="/sdcard/Download/Walker-$(date +%Y%m%d-%H%M%S)"; for f in /sdcard/Android/data/com.swordfish.lemuroid/files/saves/*[Bb][Ll][Uu][Ee]*.srm; do [ -f "$f" ] || { echo "No matching save found or access denied"; exit 1; }; mkdir -p "$dest" && cp -n "$f" "$dest/" && echo "$dest/${f##*/}"; done'
```

If your file has a different name, list the original saves with `adb -d shell ls -l /sdcard/Android/data/com.swordfish.lemuroid/files/saves/`. Access depends on your Android build. Never uninstall the original app to get at a save.

## What happens to the save

The game is reserved for one walk at a time. The Pokémon stays in its box on disk. Canceling leaves the save alone. If Android interrupts a walk, reopen the walker to resume counting or return with the recorded steps. Walker keeps the step count and last sensor reading together, so it can recover increments reported by the hardware after a service restart on the same boot. Steps the phone never reports cannot be recovered.

On return, Walker checks the original bytes before writing the reviewed changes, including evolved box entries, Pokédex flags and the main checksum. It archives the old automatic resume point so the emulator starts from the updated save. The walker menu can export the current save, the latest pre-walk backup and the latest pre-import backup. Backups are local to the app. Export them before uninstalling.
