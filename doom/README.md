# Phoenix Freedoom runtime

`com.phoenix.doom` is an Android library. No network, storage permission, separate
activity or runtime download is required. Build with NDK 29.0.14206865, CMake
3.22.1 and SDK 34: `./gradlew :doom:assembleDebug :doom:testDebugUnitTest`.

## Launcher integration

- Skip process-wide launcher setup in `Application.onCreate()` when
  `Application.getProcessName() == "$packageName:doom"`. Android constructs the
  application's class in the game process as well.
- Call `DoomWadCatalog(context).list(): List<DoomWad>` and
  `importWad(uri: Uri): DoomWad` off the UI thread. `.directory` is the app's
  external `doom` directory, falling back to internal files. `DoomWad` has
  `file: File` and `title: String`. The first entry is Freedoom Phase 1.
  A document picked via `OpenDocument` is copied, not referenced by URI.
  Complete compatible IWADs up to 128 MiB are supported; not PWADs, PK3s or
  source-port-specific mods. Only use trusted data: structural checks cannot
  guarantee compatibility or safety. The game service shares the app's UID.
- Keep **one** `DoomEngine(context) { message -> ... }` on the main thread for
  the lifetime of the hosting activity. `attach(surfaceView)`, `start(wad)` and
  `resume()` activate it. `start()` with the same wad is idempotent; another
  wad, or `restart()`, starts a fresh game process. `pause()` on background or
  panel exit; `detach()` when the view is disposed. Keep the engine bound to
  preserve a paused game. `close()` when the host is destroyed. An unexpected
  process exit, including Quit from the game menu, calls the error callback;
  the host may offer restart or return to its selector.
- `setMuted(Boolean)` controls all audio. The host owns audio routing and focus.
  The game stops audio and its simulation clock while paused or without a surface.
  Settings are flushed on pause, restart and quit. Use the game's Save/Load
  menus for progress; each IWAD has its own `sessions/<filename>/` folder.
- `key(DoomKey, down: Boolean)` for holds, `tap(DoomKey)` for clicks,
  `key(code: Int, down: Boolean)` for printable ASCII and `releaseAll()` on
  input cancellation. Combine multiple physical sources of the same logical
  button before dispatching. Arrows `UP/DOWN/LEFT/RIGHT` move/turn and navigate;
  `STRAFE_LEFT/STRAFE_RIGHT`, `USE`, `FIRE`, `RUN`, `PREV_WEAPON/NEXT_WEAPON`
  are the other gameplay controls. `MENU` = Esc, `MAP` = Tab, `SAVE/LOAD` =
  F2/F3. `USE`, `FIRE` and `ENTER` select/confirm in menus, including accepting
  a default save slot name. `BACKSPACE`, `YES`, `NO` are explicit menu keys.

## Sources, licensing and verification

The checked-in sources and assets are the build inputs. `python doom/vendor.py`
regenerates them from pinned upstream archives using GitHub CLI and Python 3.10+.
The script records all compatibility edits; don't hand-edit `dg/` or `opl/`.

- [doomgeneric](https://github.com/ozkl/doomgeneric/tree/e257a09527062bfb986b6e5e0780839b6cbd5b71),
  GPL-2.0, including code by id Software and the Chocolate Doom contributors.
- [Chocolate Doom 3.1.0](https://github.com/chocolate-doom/chocolate-doom/tree/35fb1372d10756ca27eca05665bd8a7cebc71c05),
  MIDI sequencer and Nuked OPL3 by Alexey Khokholov, GPL-2.0-or-later.
- [Freedoom 0.13.0](https://github.com/freedoom/freedoom/releases/tag/v0.13.0),
  Phase 1 only, BSD-3-Clause. The archive checksum is pinned in `vendor.py`;
  the IWAD SHA-256 is checked by `DoomWadCatalogTest`. No commercial game data.

GPL text, Freedoom license and credits ship in the library assets. Distributing
an APK containing the GPL engine requires complying with the GPL, including
providing corresponding source and build scripts for the covered work. A separate
process is for crash containment, not a licensing exemption.

`python doom/smoke.py` runs a headless game test with a host C compiler (on
Windows set `ZIG` to the absolute path of Zig 0.13's `zig.exe`). This tests the
actual native core and mixer, not Android Binder, display or speaker output.
