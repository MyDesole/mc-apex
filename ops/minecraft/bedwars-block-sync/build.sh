#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
wind=$(realpath -- "${1:?WindSpigot JAR}")
bedwars=$(realpath -- "${2:?BedWars1058 JAR}")
out=$(realpath -m -- "${3:?Output plugin JAR}")
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
"${jdk}javac" --release 8 -cp "$wind:$bedwars" -d "$work" "$src/BedWarsBlockSync.java"
"${jdk}jar" cf "$out" -C "$work" ru -C "$src" plugin.yml
