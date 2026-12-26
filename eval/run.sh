#!/usr/bin/env bash
# Run one tool on one benchmark app and write its links to eval/results/<tool>/<app>/.
#
#   eval/run.sh replatform jpetstore-6    # one app
#   eval/run.sh replatform all            # every app in testbed/apps.txt
#
# Each tool is a script in eval/tools/<tool>.sh. It is called as
#   <tool>.sh <app-dir> <out-dir> <app-name>   and must write <out-dir>/links.txt,
#   <tool>.sh --version                        and must print one line.
# Raw tool output goes to <out-dir>/raw/, which is not committed.
#
# EVAL_APPS_DIR and EVAL_RESULTS_DIR override where apps are read and results written.
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
apps_file="$root/testbed/apps.txt"
apps_dir="${EVAL_APPS_DIR:-$root/testbed/apps}"
results_dir="${EVAL_RESULTS_DIR:-$root/eval/results}"

usage() {
  echo "Usage: eval/run.sh <tool> <app|all>" >&2
  echo "Tools: $(cd "$root/eval/tools" && ls ./*.sh | sed 's|^\./||; s|\.sh$||' | tr '\n' ' ')" >&2
  echo "Apps:  $(awk '!/^#/ && NF { printf "%s ", $1 }' "$apps_file")" >&2
  exit 2
}

[ $# -eq 2 ] || usage
tool="$1"
target="$2"
tool_script="$root/eval/tools/$tool.sh"
if [ ! -x "$tool_script" ]; then
  echo "Unknown tool: $tool" >&2
  usage
fi

pinned_commit() {
  awk -v name="$1" '!/^#/ && $1 == name { print $2 }' "$apps_file"
}

run_one() {
  local app="$1"
  local app_dir="$apps_dir/$app"
  local out="$results_dir/$tool/$app"
  local commit pinned
  pinned="$(pinned_commit "$app")"
  if [ ! -d "$app_dir" ]; then
    if [ -z "$pinned" ]; then
      echo "Unknown app: $app" >&2
      usage
    fi
    echo "App not fetched: $app. Fetch it with: testbed/fetch.sh $app" >&2
    return 2
  fi
  commit="$(git -C "$app_dir" rev-parse HEAD 2>/dev/null || echo unknown)"
  if [ -n "$pinned" ] && [ "$commit" != "$pinned" ]; then
    echo "Warning: $app is at $commit, not the pinned $pinned" >&2
  fi

  rm -rf "$out"
  mkdir -p "$out/raw"
  local start end
  start="$(date +%s)"
  if ! "$tool_script" "$app_dir" "$out" "$app" >"$out/raw/tool.log" 2>&1; then
    echo "$tool failed on $app; see $out/raw/tool.log" >&2
    tail -n 20 "$out/raw/tool.log" >&2
    return 1
  fi
  end="$(date +%s)"
  if [ ! -f "$out/links.txt" ]; then
    echo "$tool wrote no links.txt for $app" >&2
    return 1
  fi

  local summary
  summary="$(python3 "$root/eval/links.py" summary "$out/links.txt")"
  {
    echo "tool: $("$tool_script" --version)"
    echo "app: $app"
    echo "commit: $commit"
    echo "$summary"
    if [ -f "$out/unresolved.txt" ]; then
      echo "unresolved: $(grep -cv '^#' "$out/unresolved.txt" || true)"
    fi
  } >"$out/run.txt"
  echo "$tool $app: $(echo "$summary" | tr '\n' ' ')($((end - start))s) -> ${out#"$root"/}"
}

if [ "$target" = all ]; then
  # One process per app: bash ignores set -e inside a function called as "run_one || ...",
  # so a failed step would go unnoticed.
  status=0
  for app in $(awk '!/^#/ && NF { print $1 }' "$apps_file"); do
    "${BASH_SOURCE[0]}" "$tool" "$app" || status=1
  done
  exit "$status"
fi
run_one "$target"
