#!/bin/sh
# Tests of the printing engine, which needs no Android.
set -e
cd "$(dirname "$0")/.."
T=$(mktemp -d)
javac -encoding utf-8 -d "$T" app/src/com/saif/print/core/*.java test/EngineTest.java
java -cp "$T" EngineTest "$T"
python3 -I test/qr.py "$T"
