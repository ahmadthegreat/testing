#!/bin/sh
cd "$(dirname "$0")/backend"
mkdir -p out
javac -d out *.java || exit 1
java -cp out Main
