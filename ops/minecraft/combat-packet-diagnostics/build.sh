#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
base=$(realpath -- "${1:?Original Grim JAR}")
out=$(realpath -m -- "${2:?Diagnostic Grim JAR for test server}")
test "$base" != "$out"
test "$(sha256sum "$base" | cut -d' ' -f1)" = 3ac71c0b6ef8ab586c1dd3ab4c0b3254394ef39d048e4985efb2898b9fef628c
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
asm=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$asm" -d "$work" "$src/PatchCancellation.java"
"${jdk}javac" --release 17 -cp "$base" -d "$work" "$src/AttackCancellation.java"
"${jdk}java" --add-exports "$asm" -cp "$work" PatchCancellation "$base" "$work"
cp -- "$base" "$out"
"${jdk}jar" uf "$out" -C "$work" AttackCancellation.class -C "$work" ac
