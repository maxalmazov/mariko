#!/usr/bin/env bash
# Optional check: the app's real shaders in Chrome against the CPU code used for window previews (within 2 of 255).
# Needs Google Chrome and Python Playwright. Run ./build.sh and tests/run.sh first (they compile the classes and stubs).
set -euo pipefail
cd "$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
CP="build/stubs:build/classes:sdk/pl/android-35/android.jar:libs/sherpa/classes.jar:libs/kotlin/kotlin-stdlib-1.9.24.jar"
OUT=build/gl; rm -rf "$OUT"; mkdir -p "$OUT"
javac -encoding UTF-8 -cp "$CP" -d "$OUT" tests/gl/ShaderCases.java
java -cp "$OUT:$CP" com.example.autosubs.ShaderCases "$OUT/cases.json"
python3 tests/gl/compare.py "$OUT/cases.json"
