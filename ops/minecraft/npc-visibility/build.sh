#!/usr/bin/env bash
set -euo pipefail
module=$(cd "$(dirname "$0")" && pwd)
spigot=${1:?WindSpigot JAR}
citizens=${2:?Citizens JAR}
jdk=${JAVA_HOME:-/home/nikita/dev/tools/jdk/17}
mkdir -p "$module/target"
classes=$(mktemp -d "$module/target/classes.XXXXXX")
trap 'rm -rf -- "$classes"' EXIT
"$jdk/bin/javac" --release 17 -encoding UTF-8 -cp "$spigot:$citizens" -d "$classes" "$module/src/main/java/ApexNpcVisibility.java"
cp "$module/src/main/resources/plugin.yml" "$classes/"
"$jdk/bin/jar" cf "$module/target/ApexNpcVisibility.jar" -C "$classes" .
