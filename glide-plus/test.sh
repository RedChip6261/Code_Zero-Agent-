#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p build/test
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -cp tests/json.jar -d build/test src/app/codezero/glide/{Action,Wire}.java tests/Test.java
java -cp build/test:tests/json.jar app.codezero.glideplus.Test
