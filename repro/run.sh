#!/usr/bin/env bash
# Scala Future linking: two flatMaps that return each other's result, completed on two threads at once, can link
# into a cycle; every later onComplete, isCompleted, value, Await or toString on either future then spins for ever.
#
# Runs LinkCycleStress on the published scala-library, then (for 2.13.x) with fix.diff applied to that version's
# own Promise.scala. Needs a JDK (11 or later), curl, unzip and patch.
#
#   ./run.sh [scala-version]     default 2.13.18; also 2.13.19-M1, 2.12.x and 3.x (stock only)
#   ROUNDS=1000000 ./run.sh      rounds per run (default 300000, a few seconds)
#   MAVEN_REPO=<mirror> ./run.sh a Maven Central mirror, if repo1 rate-limits you
set -euo pipefail
cd "$(dirname "$0")"
VER=${1:-2.13.18}
ROUNDS=${ROUNDS:-300000}
W=$PWD/work/$VER
MAVEN=${MAVEN_REPO:-https://repo1.maven.org/maven2}/org/scala-lang
P=scala/concurrent/impl/Promise.scala

rm -rf "$W"; mkdir -p "$W/fixed" "$W/out"
curl -sSfo "$W/scala-library.jar" "$MAVEN/scala-library/$VER/scala-library-$VER.jar"
LIB=$W/scala-library.jar
javac -nowarn -d "$W/out" -cp "$LIB" LinkCycleStress.java

fixed=no
case $VER in
  2.13.*)
    for a in compiler reflect; do curl -sSfo "$W/scala-$a.jar" "$MAVEN/scala-$a/$VER/scala-$a-$VER.jar"; done
    curl -sSfo "$W/scala-library-sources.jar" "$MAVEN/scala-library/$VER/scala-library-$VER-sources.jar"
    (cd "$W" && unzip -q scala-library-sources.jar "$P")
    patch -s "$W/$P" < fix.diff
    java -cp "$W/scala-compiler.jar:$W/scala-reflect.jar:$LIB" scala.tools.nsc.Main -nowarn -usejavacp \
      -classpath "$LIB" -d "$W/fixed" "$W/$P"
    fixed=yes ;;
esac

echo "---- stock $VER"
java -cp "$LIB:$W/out" LinkCycleStress "$ROUNDS" | tail -2
if [ $fixed = yes ]; then
  echo "---- fixed $VER"
  java -cp "$W/fixed:$LIB:$W/out" LinkCycleStress "$ROUNDS" | tail -2
fi
