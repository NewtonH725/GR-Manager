#!/usr/bin/env python3
"""
Script deterministico DOE (Livello 3) per la verifica della build Android di GR Manager.
Esegue assembleDebug, lintDebug e testDebugUnitTest, salva il log in .tmp/build_verification.log
e verifica che il manifest mergiato non contenga permessi di localizzazione.
"""

import glob
import os
import subprocess
import sys

ROOT_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TMP_DIR = os.path.join(ROOT_DIR, ".tmp")
LOG_FILE = os.path.join(TMP_DIR, "build_verification.log")

FORBIDDEN_PERMISSIONS = [
    "ACCESS_FINE_LOCATION",
    "ACCESS_COARSE_LOCATION",
]


def main() -> int:
    os.makedirs(TMP_DIR, exist_ok=True)
    gradlew = os.path.join(ROOT_DIR, "gradlew")
    if not os.path.exists(gradlew):
        print("FAIL: ./gradlew non trovato nella root del progetto.")
        return 1

    cmd = [gradlew, ":app:assembleDebug", ":app:lintDebug", ":app:testDebugUnitTest", "--no-daemon"]
    print(f"Running: {' '.join(cmd)}")

    proc = subprocess.run(
        cmd,
        cwd=ROOT_DIR,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )

    with open(LOG_FILE, "w", encoding="utf-8") as f:
        f.write(proc.stdout)

    if proc.returncode != 0:
        print(f"FAIL: Gradle build/lint/test fallito (exit={proc.returncode}). Vedi {LOG_FILE}")
        # Stampa le ultime 30 righe per diagnosi rapida
        lines = proc.stdout.strip().splitlines()
        for line in lines[-30:]:
            print(line)
        return proc.returncode

    manifest_pattern = os.path.join(
        ROOT_DIR, "app", "build", "intermediates", "merged_manifests", "**", "AndroidManifest.xml"
    )
    manifests = glob.glob(manifest_pattern, recursive=True)
    if not manifests:
        print("FAIL: Nessun AndroidManifest.xml mergiato trovato.")
        return 1

    for manifest_path in manifests:
        with open(manifest_path, "r", encoding="utf-8") as mf:
            content = mf.read()
        for perm in FORBIDDEN_PERMISSIONS:
            if perm in content:
                print(f"FAIL: Permesso vietato '{perm}' rilevato in {manifest_path}")
                return 1

    print("PASS: assembleDebug, lintDebug, testDebugUnitTest e verifica manifest completati con successo.")
    print(f"Log dettagliato: {LOG_FILE}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
