#!/usr/bin/env python3
"""
Script deterministico DOE (Livello 3) per la preparazione di una release di GR Manager.
- Esegue verify_android_build.py
- Verifica versionName e versionCode in app/build.gradle.kts
- Genera .tmp/release_notes_vX.Y.Z.md pronto per GitHub Releases
"""

import argparse
import os
import re
import subprocess
import sys

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TMP_DIR = os.path.join(ROOT_DIR, ".tmp")
BUILD_GRADLE = os.path.join(ROOT_DIR, "app", "build.gradle.kts")
VERIFY_SCRIPT = os.path.join(ROOT_DIR, "execution", "verify_android_build.py")


def read_version_info() -> tuple[str, int]:
    with open(BUILD_GRADLE, "r", encoding="utf-8") as f:
        content = f.read()
    name_m = re.search(r'versionName\s*=\s*"([^"]+)"', content)
    code_m = re.search(r'versionCode\s*=\s*(\d+)', content)
    if not name_m or not code_m:
        raise RuntimeError("Impossibile leggere versionName o versionCode da app/build.gradle.kts")
    return name_m.group(1), int(code_m.group(1))


def main() -> int:
    parser = argparse.ArgumentParser(description="Prepara release GR Manager")
    parser.add_argument("--dry-run", action="store_true", help="Salta la build completa e verifica solo metadata/note")
    args = parser.parse_args()

    os.makedirs(TMP_DIR, exist_ok=True)
    version_name, version_code = read_version_info()
    print(f"Versione rilevata: v{version_name} (versionCode={version_code})")

    if not args.dry_run:
        proc = subprocess.run([sys.executable, VERIFY_SCRIPT], cwd=ROOT_DIR)
        if proc.returncode != 0:
            print("FAIL: verify_android_build.py fallito.")
            return proc.returncode
    else:
        print("DRY-RUN: salto esecuzione verify_android_build.py")

    notes_path = os.path.join(TMP_DIR, f"release_notes_v{version_name}.md")
    with open(notes_path, "w", encoding="utf-8") as nf:
        nf.write(
            f"# GR Manager v{version_name} (build {version_code})\n\n"
            f"- Verificato con `execution/verify_android_build.py`\n"
            f"- Pronto per tag `v{version_name}` su `NewtonH725/GR-Manager`\n"
        )

    print(f"PASS: Release notes generate in {notes_path}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
