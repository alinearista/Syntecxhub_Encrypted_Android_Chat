#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT HUP INT TERM
if command -v javac >/dev/null 2>&1; then
  javac -encoding UTF-8 -d "$out" app/src/main/java/com/syntecxhub/securechat/Crypto.java tests/CryptoTest.java
else
  java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d "$out" app/src/main/java/com/syntecxhub/securechat/Crypto.java tests/CryptoTest.java
fi
java -cp "$out" com.syntecxhub.securechat.CryptoTest
