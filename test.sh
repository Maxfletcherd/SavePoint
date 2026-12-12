#!/usr/bin/env bash
set -euo pipefail
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
javac -encoding UTF-8 --release 8 -d "$classes" Wire.java WireTest.java SyncTest.java core/*.java
for suite in WireTest SyncTest; do
  java -Djava.io.tmpdir="$classes" -cp "$classes" uk.savepoint.local."$suite"
done
