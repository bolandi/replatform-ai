#!/usr/bin/env bash
# Our scanner: scan the source, then turn map.json into links.txt and unresolved.txt.
# Needs a built jar: ./mvnw -q package
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
jar="$root/target/replatform.jar"
if [ ! -f "$jar" ]; then
  echo "Missing $jar. Build it first: ./mvnw -q package" >&2
  exit 1
fi

if [ "${1:-}" = --version ]; then
  java -jar "$jar" --version
  exit 0
fi

app_dir="$1"
out="$2"
app="$3"
java -jar "$jar" scan "$app_dir" --out "$out/raw/map.json" --app "$app"
python3 "$root/eval/links.py" from-map "$out/raw/map.json" "$out" --header "Links found by replatform in $app"
