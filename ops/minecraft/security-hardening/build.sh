#!/usr/bin/env bash
set -euo pipefail
dir=$(cd -- "$(dirname -- "$0")" && pwd)
if [[ $# != 3 ]]; then
  echo "Usage: $0 installed-core.jar installed-commandnpc.jar spigot.jar" >&2
  exit 2
fi
core=$(realpath "$1"); npc=$(realpath "$2"); spigot=$(realpath "$3")
[[ $(sha256sum "$core" | cut -d' ' -f1) == 703bc076a774ab0288be79b44bc7ccdb11d9aa86469350ab93b96e8f37bf31f4 ]]
[[ $(sha256sum "$npc" | cut -d' ' -f1) == e37c3e053a94d91865b5125c58515b2a8fb11d084de1f2293cbfbedbf76ca9a8 ]]
jdk=/home/nikita/dev/tools/jdk/17/bin
mkdir -p "$dir/target/tools" "$dir/target/classes"
"$jdk/javac" --add-exports java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED --add-exports java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED -d "$dir/target/tools" "$dir/PatchSecurity.java"
find "$dir/src" -name '*.java' -type f > "$dir/target/sources.txt"
"$jdk/javac" --release 8 -encoding UTF-8 -cp "$core:$spigot" -d "$dir/target/classes" @"$dir/target/sources.txt"
"$jdk/java" --add-exports java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED --add-exports java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED -cp "$dir/target/tools" PatchSecurity "$core" "$dir/target/core-patched.jar"
"$jdk/java" --add-exports java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED --add-exports java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED -cp "$dir/target/tools" PatchSecurity "$npc" "$dir/target/CommandNPC-Fix.jar"
python3 "$dir/package.py" "$dir/target"
for name in ApexBuildModes.jar ApexParty-3.4.0.jar; do
  baseline="$(dirname "$core")/$name"
  case "$name" in
    ApexBuildModes.jar) expected=578dec07c763f9460d61bb0f33b2c9061ced87f544f564ccff8bd5914d469e7a ;;
    ApexParty-3.4.0.jar) expected=982ce1be06fc6d3d9e6cf20dad81ad23cc09bedf1ba0a6fb9de5ad067e626e50 ;;
  esac
  [[ $(sha256sum "$baseline" | cut -d' ' -f1) == "$expected" ]]
  "$jdk/java" --add-exports java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED --add-exports java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED -cp "$dir/target/tools" PatchSecurity "$baseline" "$dir/target/$name" integration
done
