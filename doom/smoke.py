"""Exercise the vendored game without an Android device. Uses cc, or Zig on Windows."""
from pathlib import Path
import os
import re
import subprocess
import tempfile

root = Path(__file__).resolve().parent
src = root / "src/main/cpp"
sources = re.findall(r"\b(?:dg|opl)/\w+\.c\b", (src / "CMakeLists.txt").read_text())
windows = os.name == "nt"
compiler = [os.environ.get("ZIG", "zig"), "cc", "-target", "x86_64-windows-gnu",
            "-D_WIN32_WCE", "-I../../test/cpp/win32", "-luser32",
            "-fno-sanitize=undefined"] if windows else ["cc", "-pthread"]
build = root / "build"
build.mkdir(exist_ok=True)
exe = build / ("smoke.exe" if windows else "smoke")
subprocess.run([
    *compiler, "-Idg", "-Iopl", "-DNORMALUNIX", "-DLINUX", "-DFEATURE_SOUND",
    "-DDOOMGENERIC_RESX=320", "-DDOOMGENERIC_RESY=200", "-fwrapv", "-fno-strict-aliasing",
    *sources, "audio.c", root / "src/test/cpp/smoke.c", "-lm", "-o", exe,
], cwd=src, check=True)
with tempfile.TemporaryDirectory(dir=build) as state:
    for launch in range(2):  # Fresh installation, then verify a restart with saved config.
        if windows:  # Windows rename cannot replace an existing save like Android's can.
            for old in Path(state).rglob("*.dsg"):
                old.unlink()
        subprocess.run([exe, "-iwad", root / "src/main/assets/wads/freedoom1.wad", "-mb", "48"],
                       cwd=state, timeout=30, check=True)
