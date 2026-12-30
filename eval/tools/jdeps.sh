#!/usr/bin/env bash
# jdeps, the JDK's class dependency tool: read the app's compiled classes, then turn its
# class-level output into links.txt. Needs the app built: testbed/build.sh <app>
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
if ! command -v jdeps >/dev/null; then
  echo "jdeps not found. It comes with the JDK: put Java 21's bin folder on the PATH." >&2
  exit 1
fi

if [ "${1:-}" = --version ]; then
  echo "jdeps $(jdeps --version)"
  exit 0
fi

app_dir="$1"
out="$2"
app="$3"
classes="$app_dir/target/classes"
if [ ! -d "$classes" ]; then
  echo "No compiled classes in $classes. Build the app first: testbed/build.sh $app" >&2
  exit 1
fi
# -filter:none keeps links between classes of the same package, which jdeps leaves out by default.
jdeps -verbose:class -filter:none "$classes" >"$out/raw/jdeps.txt"
python3 "$root/eval/links.py" from-jdeps "$out/raw/jdeps.txt" "$classes" "$out" --header "Links found by jdeps in $app"
