#!/usr/bin/env bash
set -euo pipefail
src=$(cd -- "$(dirname -- "$0")" && pwd)
core=$(realpath -- "${1:?Core JAR}")
work=$(mktemp -d)
server=
cleanup() {
    if [[ -n "$server" ]] && kill -0 "$server" 2>/dev/null; then
        kill "$server"
        wait "$server" || true
    fi
    rm -rf -- "$work"
}
trap cleanup EXIT
cd "$work"
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
mkdir -p classes plugins
cp "$core" server.jar
"${jdk}javac" -cp server.jar -d classes "$src/FakeProtocolSupport.java" "$src/ProtocolCacheProbe.java"
printf 'name: ProtocolSupport\nversion: test\nmain: FakeProtocolSupport\n' > plugin.yml
"${jdk}jar" cf plugins/ProtocolSupport.jar plugin.yml -C classes FakeProtocolSupport.class
printf 'name: ProtocolCacheProbe\nversion: test\nmain: ProtocolCacheProbe\ndepend: [ProtocolSupport]\n' > plugin.yml
"${jdk}jar" cf plugins/ProtocolCacheProbe.jar plugin.yml -C classes ProtocolCacheProbe.class
printf 'eula=true\n' > eula.txt
printf 'server-ip=127.0.0.1\nserver-port=25589\nonline-mode=false\nlevel-type=FLAT\ngenerate-structures=false\nspawn-monsters=false\nspawn-animals=false\nview-distance=2\n' > server.properties
"${jdk}java" -Xms128m -Xmx512m -jar server.jar nogui > test.log 2>&1 &
server=$!
for ((n=0;n<50;n++)); do
    if ! kill -0 "$server" 2>/dev/null; then break; fi
    sleep 1
done
if kill -0 "$server" 2>/dev/null; then kill "$server"; fi
wait "$server" || true
if ! grep 'PROTOCOL_CACHE_PASS' test.log; then tail -85 test.log >&2; exit 1; fi
if grep -E 'PROTOCOL_CACHE_FAIL|Cache missing inside onEnable' test.log; then exit 1; fi
