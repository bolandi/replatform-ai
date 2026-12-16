#!/usr/bin/env bash
# Fetch the benchmark apps listed in apps.txt into testbed/apps/, at their pinned commits.
#
#   testbed/fetch.sh                  # all apps
#   testbed/fetch.sh jpetstore-6      # only the named apps
set -euo pipefail

cd "$(dirname "$0")"

known=$(awk '!/^#/ && NF { print $1 }' apps.txt)
if [ $# -eq 0 ]; then
  # shellcheck disable=SC2086
  set -- $known
fi

for name in "$@"; do
  if ! grep -qxF -- "$name" <<<"$known"; then
    echo "Unknown app: $name. Known apps:" $known >&2
    exit 2
  fi
done

for name in "$@"; do
  read -r commit url < <(awk -v name="$name" '$1 == name { print $2, $3 }' apps.txt)
  dir="apps/$name"
  if [ ! -d "$dir/.git" ]; then
    git init --quiet "$dir"
    git -C "$dir" remote add origin "$url"
  fi
  if [ "$(git -C "$dir" rev-parse --quiet --verify HEAD || true)" != "$commit" ]; then
    git -C "$dir" fetch --quiet --depth 1 "$url" "$commit"
    git -C "$dir" -c advice.detachedHead=false checkout --quiet "$commit"
  fi
  echo "$name ${commit:0:12}"
done
