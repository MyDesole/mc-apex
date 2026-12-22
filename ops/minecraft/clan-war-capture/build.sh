#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
wind=$(realpath -- "${1:?WindSpigot JAR}")
grim=$(realpath -- "${2:?GrimAC JAR}")
out=$(realpath -m -- "${3:?Staging directory}")
test "$(sha256sum "$grim" | cut -d' ' -f1)" = 3ac71c0b6ef8ab586c1dd3ab4c0b3254394ef39d048e4985efb2898b9fef628c
mkdir -p "$out"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
asm=java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED
"${jdk}javac" --add-exports "$asm" -d "$work" "$src/PatchPacketEvent.java"
"${jdk}java" --add-exports "$asm" -cp "$work" PatchPacketEvent "$grim" "$out/ProtocolPacketEvent.class"
"${jdk}javac" --release 17 -cp "$grim:$wind" -d "$work/classes" "$src/ClanWarCapture.java" "$src/CancelledInteraction.java"
cp -- "$work/classes/ac/grim/grimac/shaded/com/github/retrooper/packetevents/event/CancelledInteraction.class" "$out/CancelledInteraction.class"
printf 'Agent-Class: ClanWarCapture\nCan-Redefine-Classes: true\n' > "$work/manifest"
"${jdk}jar" cfm "$out/capture.jar" "$work/manifest" -C "$work/classes" ClanWarCapture.class -C "$work/classes" 'ClanWarCapture$Velocity.class' -C "$work/classes" 'ClanWarCapture$SlowTick.class'
