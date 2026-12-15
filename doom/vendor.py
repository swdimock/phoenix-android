"""Rebuild the vendored native sources and game data (Python 3.10+, gh)."""
import hashlib
from pathlib import Path
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parent
CPP = ROOT / "src/main/cpp"
ASSETS = ROOT / "src/main/assets"
DG = "ozkl/doomgeneric/zipball/e257a09527062bfb986b6e5e0780839b6cbd5b71"
OPL = "chocolate-doom/chocolate-doom/zipball/35fb1372d10756ca27eca05665bd8a7cebc71c05"


def source(rev):
    cache = ROOT / "build/downloads" / (rev.split("/")[-1] + ".zip")
    if not cache.exists():
        cache.write_bytes(subprocess.check_output(["gh", "api", "repos/" + rev]))
    return zipfile.ZipFile(cache)


def modify(path, *edits):
    file = CPP / path
    text = file.read_text(encoding="utf8")
    for old, new in edits:
        if old not in text:
            raise ValueError(f"Expected {old} in {path}")
        text = text.replace(old, new)
    file.write_text("// Modified for Phoenix Android, 2026-12-14 (see doom/vendor.py).\n" + text,
                    encoding="utf8", newline="\n")


def engine():
    sources = (CPP / "CMakeLists.txt").read_text()
    for target, rev in [("dg", DG), ("opl", OPL)]:
        folder = CPP / target
        folder.mkdir(parents=True, exist_ok=True)
        with source(rev) as archive:
            for entry in archive.namelist():
                path = entry.split("/", 1)[1]
                name = Path(path).name
                if path in ("LICENSE", "COPYING.md", "AUTHORS"):
                    (folder / name).write_bytes(archive.read(entry))
                elif (target == "dg" and path.startswith("doomgeneric/") and name.endswith(".h")
                      or target == "opl" and path in ("opl/opl3.h", "opl/opl.h", "opl/opl_queue.h", "src/midifile.h")
                      or path in ("src/i_oplmusic.c", "src/midifile.c", "opl/opl3.c", "opl/opl_queue.c")
                      or target == "dg" and path.startswith("doomgeneric/") and f"dg/{name}" in sources and name.endswith(".c")):
                    (folder / name).write_bytes(archive.read(entry))
    (ASSETS / "GPL-2.0.txt").write_bytes((CPP / "dg/LICENSE").read_bytes())

    # Per-IWAD directory, vanilla config I/O (disabled in doomgeneric), fixed Android bindings.
    modify("dg/m_config.c", ("#if ORIGCODE", "#if 1"),
           ("int parm;\n\n    if (strparm", "int parm = 0;\n\n    if (strparm"))
    modify("dg/d_main.c", ("M_SetConfigDir(NULL);", 'M_SetConfigDir("./");'),
           ("M_LoadDefaults();", """M_LoadDefaults();
    extern void Phoenix_BindControls(void);
    Phoenix_BindControls();"""))
    modify("dg/g_game.c", ("int             vanilla_savegame_limit = 1;", "int             vanilla_savegame_limit = 0;"),
           ("    remove(savegame_file);\n    rename(temp_savegame_file, savegame_file);",
            """    if (savegame_error || rename(temp_savegame_file, savegame_file) != 0)
        I_Error("Could not save game");"""))
    modify("dg/m_menu.c", ("savegamestrings[choice][0] = 0;",
                           'M_snprintf(savegamestrings[choice], SAVESTRINGSIZE, "SLOT %d", choice + 1);'),
           ("    // Save Game string input", """    // Touch/gamepad can navigate every menu without a keyboard.
    if (menuactive || messageToPrint || saveStringEnter)
    {
        if (key == KEY_USE || key == KEY_FIRE || key == KEY_ENTER)
            key = messageToPrint ? key_menu_confirm : KEY_ENTER;
    }

    // Save Game string input"""))
    modify("dg/i_sound.c", ("#include <SDL_mixer.h>", "// Phoenix uses AudioTrack."))
    modify("dg/i_system.c", ("#if ORIGCODE\n    SDL_Quit();\n\n    exit(0);\n#endif", "    exit(0);"),
           ('exit_gui_popup = !M_ParmExists("-nogui");', 'exit_gui_popup = false;'))

    # Adapt the Chocolate Doom 3.1 interfaces to the older doomgeneric fork.
    modify("opl/midifile.c", ("SDL_SwapBE32", "__builtin_bswap32"),
           ("SDL_SwapBE16", "__builtin_bswap16"), ("M_fopen", "fopen"), ("I_Realloc", "realloc"),
           ("track->events = new_events;", "if (!new_events) return false;\n        track->events = new_events;"))
    modify("opl/i_oplmusic.c", ('filename = M_TempFile("doom.mid");', 'filename = strdup("music.tmp");'),
           ("M_remove(filename)", "remove(filename)"),
           ("const static snddevice_t music_opl_devices", "static snddevice_t music_opl_devices"),
           ("const music_module_t music_opl_module", "music_module_t music_opl_module"),
           ('char *snd_dmxoption = "";', 'char *snd_dmxoption = "-opl3 -reverse";'))
    modify("dg/doomtype.h", ("#define PACKEDATTR __attribute__((packed))",
           """#define PACKEDATTR __attribute__((packed))
#define PACKED_STRUCT(body) struct PACKEDATTR body
typedef enum { opl_doom1_1_666, opl_doom2_1_666, opl_doom_1_9 } opl_driver_ver_t;"""))


def assets():
    folder = ROOT / "build/downloads"
    file = folder / "freedoom-0.13.0.zip"
    if not file.exists():
        subprocess.run(["gh", "release", "download", "v0.13.0", "--repo", "freedoom/freedoom",
                        "-D", folder, "--pattern", file.name], check=True)
    if hashlib.sha256(file.read_bytes()).hexdigest() != "3f9b264f3e3ce503b4fb7f6bdcb1f419d93c7b546f4df3e874dd878db9688f59":
        raise ValueError("Unexpected Freedoom release checksum")
    out = ASSETS / "wads"
    out.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(file) as archive:
        for name in ("freedoom1.wad", "COPYING.txt", "CREDITS.txt", "CREDITS-MUSIC.txt"):
            (out / name).write_bytes(archive.read("freedoom-0.13.0/" + name))


if __name__ == "__main__":
    assets()
    engine()
