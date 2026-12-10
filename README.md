<div align="center">

<img src="docs/readme/icon.png" width="96" alt="">

# SMM2 Level Injector

**Download any Super Mario Maker 2 level by its code and put it straight into your Coursebot.**<br>
For the Eden and Ryujinx emulators, on Android and Windows.

[![Latest release](https://img.shields.io/github/v/release/Daniel-Geron/smm2-level-downloader-app?style=flat-square&color=f7c600&label=release)](https://github.com/Daniel-Geron/smm2-level-downloader-app/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Daniel-Geron/smm2-level-downloader-app/total?style=flat-square&color=e4572e)](https://github.com/Daniel-Geron/smm2-level-downloader-app/releases)
![Platforms](https://img.shields.io/badge/platform-Android%20%7C%20Windows-5b2333?style=flat-square)

[**Download**](https://github.com/Daniel-Geron/smm2-level-downloader-app/releases/latest) · [Setup](#setup) · [Level archive](#level-archive) · [Coursebot pictures](#coursebot-pictures) · [Controller support](#controller-support) · [Skip the intro](#skipping-the-games-intro) · [PC app](#pc-app-windows)

<img src="docs/readme/hero.jpg" alt="The PC app and the Android app">

</div>

> [!NOTE]
> Downloading levels by code depends on the [MariOver](https://github.com/TheGreatRambler/MariOver) server. If the server is down or having issues, you can only use levels saved on your device/PC and levels from the [level archive](#level-archive) (uploaded up to February 2022).

An app, styled after Super Mario Maker 2's menus, that downloads any Super Mario Maker 2 level by its course code and puts it into your Coursebot. Levels placed in "My Courses" can be opened in the editor.
* **Android:** for the [Eden](https://eden-emu.dev) Switch emulator. Everything happens on your phone; no PC is needed. Works with a controller on handhelds like the AYN Thor
* **PC (Windows):** for Eden or Ryujinx, with the same menus and features. See [PC app](#pc-app-windows)

You can also browse an archive of 26.6 million levels (everything uploaded up to February 2022) with search and filters, and inject them without a code or the level server.

**[Download the latest release](https://github.com/Daniel-Geron/smm2-level-downloader-app/releases/latest)** (the Android APK and the PC app are both in it)

![Features](docs/readme/features.jpg)

# Setup
1) Download `smm2_level_downloader_injector_1.7.2.apk` from the [latest release](https://github.com/Daniel-Geron/smm2-level-downloader-app/releases/latest) on your phone and install it (you may need to allow installing apps from unknown sources), or [build it yourself](#building-the-apk)
2) In Eden, start Super Mario Maker 2 once so the game creates its save, then close Eden completely (swipe it away from recent apps)
3) Open **SMM2 Level Injector** and tap **Select Eden folder**. The file picker opens on Eden's files; tap **Use this folder**, then **Allow**. If it doesn't open there, tap the ☰ menu in the picker and choose **Eden**
4) The app finds your Super Mario Maker 2 save automatically
5) **Recommended:** install the [pre-loaded save](#empty-slots--pre-loaded-save) so every slot has a course in it and can be replaced. Otherwise you can only inject into slots that already have a course

# Injecting a level
1) **Close Eden completely**
2) Enter the level code (dashes and lowercase are fine) and optionally tap **Preview level** to see the level's name, maker and thumbnail
3) Enter the slot to overwrite, or tap **Pick…** to choose from a grid. Slots 0-119 are "My Courses" (editable), slots 120-179 are "Downloaded Courses" (play only)
4) Tap **Download & inject level**, then **Open Eden**. The level is in Coursebot

The file being replaced is backed up first, and you can restore it from the **Backups** tab.

The status at the top right shows whether the level server is online, busy or down, so you know before entering a code. Tap it to check again.

**Saving levels on your device (optional):** in the **Saved** tab, turn on **Save downloaded levels on this device** and every level you preview or inject is kept on your phone. If the server is down later, you can still preview and inject those levels. Saved levels are listed with **Use** and **Delete** buttons. It's off by default.

If the server is down and the level isn't saved on your device, the app tries the level archive (below) instead, as long as the level was uploaded before February 2022.

# Level archive
![Level archive](<GUI Images/Level Archive.png>)

Open the **Archive** tab to scroll through levels without needing a code. It uses TheGreatRambler's [mm2_level dataset](https://huggingface.co/datasets/TheGreatRambler/mm2_level), a snapshot of all 26.6 million levels uploaded to Course World up to February 2022. Levels uploaded after that aren't in it.

1) **Build the level index** (needed to browse). This downloads about 2 GB of level details (names, styles, tags, likes, clear rates…) and needs about 4 GB of space. It runs in the background with a notification, and you can stop it and continue later. You can browse the levels indexed so far while it runs
2) Search by name, and tap **Filters** to sort (most liked, most played, newest…) and filter by style, theme, difficulty, tag and clear rate
3) Tap a level to see its details and description, then **Inject…** it into a slot. The level itself is fetched from the archive when you inject it, a few KB per level
4) **Optional:** **Download full archive** (85 GB) so levels can be injected with no internet at all. You can choose internal storage or an SD card

The archive has no thumbnails or maker names, so archive levels get a drawn Coursebot picture instead (see [Coursebot pictures](#coursebot-pictures)). The level server isn't involved at any point, so the archive keeps working while the server is down.

# Coursebot pictures
Every course in Coursebot has a picture. When you inject a level, the app also replaces the slot's picture (`course_thumb_XXX.btl`), so the slot doesn't keep showing the old course. Choose what it shows under **Coursebot picture** in the **Download** tab (tap **How it works** there for the same guide inside the app):

* **Real thumbnail** (default): the level's own picture from the level server. Levels from the archive have none (and the server is sometimes down), so those get a level sketch instead
* **Level sketch**: the app draws the first screen of the level from the level itself: ground, blocks, pipes, items and enemies. It uses simple shapes, or the game's own graphics if you import them (below)
* **Name card**: the level's name and code on a background matching its theme
* **Keep old picture**: no picture is written; the slot keeps the old course's picture

**Getting the game's own picture:** the game makes a new picture whenever a course is saved in the editor. For any injected level:
1) In Coursebot, select the level and choose **Make**
2) Without changing anything, save it into the same slot

## Sketches with the game's graphics (optional)
The app doesn't include any of Nintendo's graphics, but it can draw sketches with the ones from your own copy of the game: the real tilesets, backgrounds and sprites. They're read once from a RomFS dump and kept in the app's private storage (about 20 MB). Nothing is uploaded anywhere.

**On PC:**
1) **Dump the game's RomFS:**
   * **Eden:** right-click Super Mario Maker 2 in the game list → **Dump RomFS** (choose **Full** if asked). The dump goes into Eden's data folder, under `dump/01009B90006DC000/romfs`
   * **Ryujinx:** right-click the game → **Extract Data** → **RomFS**, and choose where to save it
2) In the PC app, under **Coursebot picture**, click **Use game graphics…** and choose the `romfs` folder (the folder around it also works)
3) Wait while the app copies what it needs (under a minute)
4) That's it. Level sketches, including the ones used for archive levels under **Real thumbnail**, now use the game's graphics. You can delete the dump afterwards

**On Android:** Eden on Android can't dump the RomFS, so the graphics come from the PC app:
1) Do the PC steps above, then click **Save for phone…** under **Coursebot picture**. This saves `smm2-game-graphics.zip` (about 20 MB)
2) Copy that file to your phone (USB, cloud storage…), for example into Downloads
3) In the Android app, under **Coursebot picture**, tap **Import graphics file…** and choose it

**What's the graphics file?** `smm2-game-graphics.zip` is a zip file the PC app makes from your RomFS dump. It holds what the apps need from the game, already converted: the tiles, backgrounds and sprites for level sketches, and the game's boot screen for [skipping the intro](#skipping-the-games-intro). Import it as it is: don't unzip it, add files to it, or zip up a RomFS folder yourself. You only need to import it once, for both features. The file contains graphics from your copy of the game, so keep it to yourself. If you already have a whole `romfs` folder on your phone, **Use RomFS folder…** reads it directly instead.

This works for Super Mario Bros., Super Mario Bros. 3, Super Mario World and New Super Mario Bros. U levels. Super Mario 3D World uses 3D models instead of sprites, so those levels are still drawn with shapes. **Remove game graphics** deletes the copy.

# Controller support
The Android app can be used entirely with a controller, which is handy on Android handhelds like the AYN Thor, Odin or Retroid Pocket. On PC, the same cursor shows which button is selected when you move with Tab and press Enter or Space.

| Button | Action |
| --- | --- |
| D-pad / left stick | Move between buttons (the selected one gets the game's yellow cursor) |
| A | Press the selected button |
| B | Go back, close a dialog |
| L / R | Switch tabs |

Text fields don't open the keyboard when you move onto them; press **A** to start typing, and up/down to move on. Touch still works at any time.

# Skipping the game's intro
The apps can skip the animation that plays every time Super Mario Maker 2 starts (the yellow screen where the logo is drawn), so the game goes straight to the title screen. In the emulator this saves about 15 seconds per launch.

It works by adding a small mod to the emulator, made from the game's own boot screen with its intro animations cut to one frame. The file comes from your own RomFS dump (the same one used for [the game's graphics](#sketches-with-the-games-graphics-optional)), so nothing from the game is included in the app.

* **PC:** at the bottom of the **Download** tab, under **Game intro**, click **Skip intro…** and choose your `romfs` folder (it's not asked again if you already imported the game graphics)
* **Android:** in the PC app, import your RomFS dump and click **Save for phone…** under **Coursebot picture**. In the Android app, tap **Import graphics file…** under **Game intro** and choose that file: the intro skip is installed right away (if the graphics are already imported, just tap **Skip intro**). The app needs Eden's main folder for this (the one with `nand` in it)

**Bring back intro** removes the mod. It appears as **Skip intro** in the emulator's mod list (Eden: right-click the game → **Configure Game** → **Add-Ons**; Ryujinx: **Manage Mods**), so you can also turn it off there. Graphics files saved by PC app versions before 1.4 don't include the boot screen, so importing them again on the phone won't help. Update the PC app and open it: it adds the boot screen by itself if your RomFS dump is still where you imported it from (or in Eden's dump folder). Then click **Save for phone…** again and import the new file.

Both apps show whether it worked: **Game graphics imported ✓** under **Coursebot picture**, and **Intro skip installed ✓** under **Game intro**, with where the mod was saved. If it says installed but the intro still plays, check that **Skip intro** is turned on in the emulator's mod list (on Android: long-press the game → **Add-ons**), and fully close and reopen the emulator.

# Empty slots / pre-loaded save
Super Mario Maker 2 ignores injected levels in slots that are empty in your save, so you can only replace slots that already have a course in them. The app warns you if you pick an empty slot. To fill one, open **Make** in the game and save the empty course into that slot, then inject into it. This is also how to reuse a slot whose course the game removed as damaged.

**Using the pre-loaded save is recommended.** To make every slot usable, tap **Install pre-loaded save** (in the **Download** tab, or the **Backups** tab). It downloads a save from this repository (~135 MB) that has all 120 "My Courses" and 60 "Downloaded Courses" slots filled, and installs it into Eden. This replaces your SMM2 save (courses and settings) but keeps your Story Mode progress (`quest.dat`); your existing save is backed up first and can be restored from the **Backups** tab.

# Known limitations
The level and its Coursebot thumbnail are replaced, but not the rest of the **level metadata**. As a result:
* Level statistics and the maker are not carried over from the downloaded level
* Levels from the archive have no thumbnail, so they get a picture drawn by the app (see [Coursebot pictures](#coursebot-pictures)). To get the game's own picture, open the level with **Make** in Coursebot and save it

Downloading by code depends on the MariOver server, which sometimes goes down. Levels saved on your device and levels in the archive still work when it's down.

# How it works
Levels are downloaded through TheGreatRambler's [MariOver API](https://github.com/TheGreatRambler/MariOver).

The archive stores levels decrypted, so the app re-encrypts each one into a course file the game accepts, using the same format and keys as the game. Coursebot thumbnails (`course_thumb_XXX.btl`) are encrypted the same way with a different key, and also carry an HMAC-SHA256 of the picture that the game checks, so the app also writes the level's thumbnail from MariOver, or the picture it drew. Level sketches with the game's graphics are drawn from the course data (ground tiles and objects) using textures the app reads from your RomFS dump: it decompresses the game's zstd and SARC packs and decodes the BNTX textures (Switch tiling, BC1/BC3/BC7) itself. The archive files are Parquet files on Hugging Face. The app reads them with HTTP range requests, so it only downloads the parts it needs.

Android doesn't let apps read other apps' private folders directly, but Eden exposes its files through Android's file picker (the "Eden" entry). The app asks for access to that folder once, then looks for the Super Mario Maker 2 save, which Eden keeps in one of these places:
* `nand/user/save/0000000000000000/<user id>/01009B90006DC000/`
* `nand/user/save/account/<user id>/01009B90006DC000/0/` (newer layout)

It then writes the downloaded level as `course_data_XXX.bcd` into that folder. If you moved Eden's save data to a custom folder, select that folder in the picker instead.

# PC app (Windows)
![PC App](<GUI Images/PC App.png>)

The PC app works like the Android app (same tabs: Download, Archive, Saved and Backups), but you choose which emulator to use: **Eden** or **Ryujinx**.

1) Download one of these from the [latest release](https://github.com/Daniel-Geron/smm2-level-downloader-app/releases/latest):
    * `SMM2-Level-Downloader-1.4.2.msi`: installer, adds a Start menu shortcut (no admin rights needed)
    * `SMM2-Level-Downloader-1.4.2-portable.zip`: extract it anywhere and run `SMM2 Level Downloader.exe`

    Windows may show a SmartScreen warning because the app isn't signed; click **More info** → **Run anyway**
2) Start Super Mario Maker 2 in your emulator once so the game creates its save, then close the emulator
3) Open **SMM2 Level Downloader** and choose **Eden** or **Ryujinx**. The save is found automatically in the emulator's usual folder (`%APPDATA%\eden` or `%APPDATA%\Ryujinx`). For a portable install or a custom data folder, click **Choose folder…** and select the emulator's data folder (the one with `nand` in it for Eden, or `bis` for Ryujinx), or the save folder itself
4) **Recommended:** install the [pre-loaded save](#empty-slots--pre-loaded-save)
5) Inject levels as described [above](#injecting-a-level). **Close the emulator first**; the app warns you if it's still running

The app keeps its settings, backups and saved levels in `%APPDATA%\SMM2 Level Downloader`. The level archive goes there too by default; in the **Archive** tab, open **Manage** and click **Change folder…** to put it on another drive.

For Ryujinx, the app writes to the save's `0` folder and also updates Ryujinx's working copy in the `1` folder, so both stay the same.

# Building the APK
Requires JDK 17+ and the Android SDK (or just open `android/` in Android Studio).
```
cd android
./gradlew assembleRelease
```
The APK is written to `android/app/build/outputs/apk/release/app-release.apk`.

# Building the PC app
Requires JDK 17+. The PC app ([Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/)) is in `desktop/` and shares the archive and course-file code with the Android app.
```
cd desktop
./gradlew run                    (run it)
./gradlew packageReleaseMsi      (Windows installer)
./gradlew createReleaseDistributable   (portable folder)
```
Release builds bundle a Java runtime, taken from the JDK Gradle runs on, or from `-PpackagingJdk=<path>`. The app also runs from source on Linux and macOS (Eden's and Ryujinx's default folders there are detected too), but only Windows builds are tested and released.

# PC scripts (original tool)
The original Python scripts from [royaltongue's repository](https://github.com/royaltongue/smm2-level-downloader-injector) are still included. On PC the [PC app](#pc-app-windows) is easier to use; the scripts are still useful for a homebrewed Switch. `smm2-level-downloader-gui.py` is a GUI version with level info and thumbnails; `smm2-level-downloader-injector.py` is the command-line version.

0) **MAKE SURE YOUR EMULATOR IS CLOSED BEFORE INJECTING FILES**
1) Download and extract or clone this repository
2) Open `smm2-save-directory.txt` and set the folder the levels should be saved to, using forward slashes `/`:
    * **Ryujinx:** right click Mario Maker 2 and select "Open User Save Directory"
    * **Eden (PC):** right click Mario Maker 2 and select "Open Save Data Location" (usually `%APPDATA%/eden/nand/user/save/0000000000000000/<user id>/01009B90006DC000`)
    * **Homebrewed Switch:** use the folder structure in `Pre-loaded Save/Homebrew`, then inject the save using Checkpoint
3) In a terminal in the repository folder:
    ```
    python -m venv venv
    venv/Scripts/activate        (Windows)
    pip install -r requirements.txt
    python smm2-level-downloader-gui.py
    ```
4) Enter the level code (`ABCDEFGHI`, not case-sensitive) and the slot to replace (0-179)
5) Open your emulator, or inject the save using Checkpoint, and the level is in Coursebot

To use the pre-loaded save on PC, copy the files from `Pre-loaded Save/Emulator` into your save folder. Skip `quest.dat` to keep your Story Mode progress (the game creates it if it's missing).

**Ryujinx bonus:** to remove the background music while keeping sound effects, right click Mario Maker 2 → "Open Mods Directory", copy the `cheats` folder there, then right click → "Manage Cheats" and enable the cheat.

# Legal
This is an unofficial fan project, made for fun and not for profit. It is not affiliated with, endorsed by, or connected to Nintendo, or to any of the projects it relies on: the MariOver API, the mm2_level dataset, Hugging Face, Eden or Ryujinx. Super Mario Maker 2 and Nintendo Switch are trademarks of Nintendo.

The app is basically a frontend for other people's tools and data. Levels come from the MariOver API and the mm2_level dataset, and are written into a save that you already have. It does not include or download the game, firmware, keys or any other copyrighted Nintendo files; you need your own copy of Super Mario Maker 2. The optional game graphics for level sketches are read from your own RomFS dump and stay on your device. The levels themselves belong to the players who made them.

If you are a rights holder and want something here taken down, open an issue or contact me on GitHub and I will remove it, or the whole project if needed.

# Credits
* [royaltongue](https://github.com/royaltongue) - The original downloader/injector and the pre-loaded save. This repository is a fork of [royaltongue/smm2-level-downloader-injector](https://github.com/royaltongue/smm2-level-downloader-injector)
* [TheGreatRambler](https://github.com/TheGreatRambler) - The [MariOver API](https://github.com/TheGreatRambler/MariOver), which makes all of this possible, and the [mm2_level dataset](https://huggingface.co/datasets/TheGreatRambler/mm2_level) (CC BY-NC-SA 4.0) behind the level archive. The course-file encryption is based on MariOver's (MIT License, see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md))
* [Kinnay](https://github.com/kinnay) - [NintendoClients wiki](https://github.com/kinnay/NintendoClients/wiki/Data-Store-Codes#super-mario-maker-2), for converting between course codes and the archive's data IDs
* [Nunito](https://github.com/googlefonts/nunito) - The app's rounded font (SIL Open Font License)
* The PC app is built with [Compose Multiplatform](https://www.jetbrains.com/compose-multiplatform/) and uses [SQLite JDBC](https://github.com/xerial/sqlite-jdbc) and [JSON-java](https://github.com/stleary/JSON-java); releases bundle an [Eclipse Temurin](https://adoptium.net) Java runtime. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
* [DarkFlare](https://www.youtube.com/@DarkFlare) - The Ryujinx cheat that removes background music, from the description of [this video](https://www.youtube.com/watch?v=vQd758VzOug)
