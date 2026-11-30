#!/usr/bin/env bash
# scala.collection.concurrent.TrieMap: clear() can run twice and remove a put made after it took effect.
#
# Runs TrieMapClearStress on the published scala-library, then (for 2.13.x) with fix.diff applied to that
# version's own TrieMap.scala. Needs a JDK (11 or later), curl, unzip and patch, and at least 4 CPUs to show it
# reliably (a clearer, two helpers and the checking thread).
#
#   ./run.sh [scala-version]     default 2.13.18; 3.x versions (own scala-library since 3.8) run stock only
#   SECONDS_PER_RUN=30 ./run.sh  seconds per run (default 10)
#   MAVEN_REPO=<mirror> ./run.sh a Maven Central mirror, if repo1 rate-limits you
set -euo pipefail
cd "$(dirname "$0")"
VER=${1:-2.13.18}
SECS=${SECONDS_PER_RUN:-10}
W=$PWD/work/$VER
MAVEN=${MAVEN_REPO:-https://repo1.maven.org/maven2}/org/scala-lang
T=scala/collection/concurrent/TrieMap.scala

rm -rf "$W"; mkdir -p "$W/fixed" "$W/out"
curl -sSfo "$W/scala-library.jar" "$MAVEN/scala-library/$VER/scala-library-$VER.jar"
LIB=$W/scala-library.jar
javac -nowarn -d "$W/out" -cp "$LIB" TrieMapClearStress.java

fixed=no
case $VER in
  2.13.*)
    for a in compiler reflect; do curl -sSfo "$W/scala-$a.jar" "$MAVEN/scala-$a/$VER/scala-$a-$VER.jar"; done
    curl -sSfo "$W/scala-library-sources.jar" "$MAVEN/scala-library/$VER/scala-library-$VER-sources.jar"
    (cd "$W" && unzip -q scala-library-sources.jar "$T")
    patch -s "$W/$T" < fix.diff
    java -cp "$W/scala-compiler.jar:$W/scala-reflect.jar:$LIB" scala.tools.nsc.Main -nowarn -usejavacp \
      -classpath "$LIB" -d "$W/fixed" "$W/$T"
    fixed=yes ;;
esac

echo "stock $VER: $(java -cp "$LIB:$W/out" TrieMapClearStress "$SECS" | tail -1)"
[ $fixed = no ] || echo "fixed $VER: $(java -cp "$W/fixed:$LIB:$W/out" TrieMapClearStress "$SECS" | tail -1)"
