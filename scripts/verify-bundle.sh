#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

# Tests and other JAR-producing tasks must precede the final Android build. Otherwise the
# deliverable can be a JVM-only JAR with no classes.dex for Morphe Manager to import.
./gradlew :patches:test :patches:check :patches:buildAndroid

if [[ $# -gt 0 ]]; then
  MPP="$1"
else
  MPP="$(find patches/build/libs -maxdepth 1 -type f -name 'patches-*.mpp' \
    ! -name '*-sources.mpp' ! -name '*-javadoc.mpp' | sort -V | tail -1)"
fi

MPP="$(realpath "$MPP")"
VERSION="$(basename "$MPP" | sed -E 's/^patches-//; s/\.mpp$//')"
PATCH_LIST="${2:-$ROOT/patches-list.json}"
SHA256="$(sha256sum "$MPP" | awk '{print $1}')"

./gradlew :patches:verifyBundle \
  -Pbundle="$MPP" \
  -PpatchList="$PATCH_LIST" \
  -PexpectedVersion="$VERSION" \
  -PexpectedSha256="$SHA256"
