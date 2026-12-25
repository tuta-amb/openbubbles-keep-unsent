#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
classes=$(mktemp -d)
trap 'rm -rf -- "$classes"' EXIT
javac --release 8 -d "$classes" "$root/injection/src/lol/stag/ob/runtime/Coordinates.java" \
  "$root/injection/test/lol/stag/ob/runtime/CoordinatesTest.java"
java -cp "$classes" lol.stag.ob.runtime.CoordinatesTest
