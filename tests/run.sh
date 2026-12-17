#!/usr/bin/env bash
# Runs the plain-JVM tests against the classes produced by ./build.sh.
# They cover pure-Java logic (no Android runtime): run ./build.sh first.
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
[ -d build/classes ] || { echo "run ./build.sh first"; exit 2; }
CP="build/classes:sdk/pl/android-35/android.jar:libs/sherpa/classes.jar:libs/kotlin/kotlin-stdlib-1.9.24.jar"
OUT=build/tests; rm -rf "$OUT"; mkdir -p "$OUT"
javac -encoding UTF-8 -cp "$CP" -d "$OUT" tests/jvm/*.java || exit 1
pass=0; fail=0
for f in tests/jvm/*.java; do
  c=$(basename "$f" .java)
  if out=$(java -cp "$OUT:$CP" com.example.autosubs.$c 2>&1); then
    pass=$((pass+1)); echo "PASS $c: $(echo "$out" | grep -v Picked | tail -1)"
  else
    fail=$((fail+1)); echo "FAIL $c"; echo "$out" | grep -v Picked | tail -15
  fi
done
echo "passed $pass, failed $fail"
[ $fail -eq 0 ]
