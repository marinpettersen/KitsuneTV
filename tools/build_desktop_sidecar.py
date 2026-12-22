#!/usr/bin/env python3
"""Bangun backend Python (FastAPI) jadi folder mandiri untuk aplikasi desktop Tauri.

Hasil: desktop/src-tauri/backend/ berisi kitsune-backend(.exe), _internal/ (runtime + pustaka)
dan frontend/. Folder ini dibundel Tauri sebagai resource dan dijalankan sebagai sidecar.

Pilihan yang disengaja (kurangi false positive Windows Defender):
  - --onedir, bukan --onefile (onefile mengekstrak dirinya ke %TEMP%, pola yang mirip malware)
  - --noupx: tanpa kompresi UPX
  - --console: stdout/stderr tetap ada (uvicorn butuh); jendela konsol disembunyikan oleh Tauri

Pemakaian (di Windows x64 untuk installer asli; di Linux hanya untuk uji asap):
    pip install -r requirements.txt pyinstaller
    python tools/build_desktop_sidecar.py
"""
import os
import shutil
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BACKEND = os.path.join(ROOT, "backend")
FRONTEND = os.path.join(ROOT, "frontend")
WORK = os.path.join(ROOT, ".build_cache", "desktop-sidecar")
OUT = os.path.join(ROOT, "desktop", "src-tauri", "backend")
NAME = "kitsune-backend"

# Modul yang diimpor lewat string / plugin sehingga tidak terdeteksi analisis statis PyInstaller.
COLLECT_ALL = ["curl_cffi"]
COLLECT_SUBMODULES = ["uvicorn", "websockets", "httptools", "api", "database", "aiosqlite"]
# Tidak dipakai backend; mencegah pustaka berat ikut terbawa bila ada di lingkungan build.
EXCLUDES = ["numpy", "scipy", "PIL", "pandas", "matplotlib", "tkinter", "uvloop"]


def pyinstaller_cmd() -> list:
    cmd = [
        sys.executable, "-m", "PyInstaller",
        "--noconfirm", "--clean", "--onedir", "--console", "--noupx",
        "--name", NAME,
        "--distpath", os.path.join(WORK, "dist"),
        "--workpath", os.path.join(WORK, "build"),
        "--specpath", WORK,
        "--paths", BACKEND,
    ]
    for m in COLLECT_ALL:
        cmd += ["--collect-all", m]
    for m in COLLECT_SUBMODULES:
        cmd += ["--collect-submodules", m]
    for m in EXCLUDES:
        cmd += ["--exclude-module", m]
    cmd.append(os.path.join(BACKEND, "main.py"))
    return cmd


def main() -> int:
    if os.path.isdir(WORK):
        shutil.rmtree(WORK)
    os.makedirs(WORK)
    print("[sidecar] PyInstaller:", " ".join(pyinstaller_cmd()))
    subprocess.run(pyinstaller_cmd(), check=True, cwd=ROOT)

    built = os.path.join(WORK, "dist", NAME)
    if not os.path.isdir(built):
        print(f"[sidecar] hasil tidak ditemukan: {built}", file=sys.stderr)
        return 1
    if os.path.isdir(OUT):
        shutil.rmtree(OUT)
    shutil.copytree(built, OUT)
    # main.py membaca frontend lewat KITSUNETV_FRONTEND_DIR (diisi oleh aplikasi Tauri).
    shutil.copytree(FRONTEND, os.path.join(OUT, "frontend"), ignore=shutil.ignore_patterns("__pycache__"))
    size = sum(os.path.getsize(os.path.join(d, f)) for d, _, fs in os.walk(OUT) for f in fs)
    print(f"[sidecar] siap: {OUT} ({size / 1048576:.1f} MB)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
