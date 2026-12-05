#!/bin/bash
cd "$(dirname "$0")/.." && rm -rf out && mkdir out
javac --release 17 -d out $(find src -name '*.java') && echo "Compilado em ./out"
