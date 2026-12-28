#!/usr/bin/env python3
"""Score each tool's links against the answer keys in eval/truth/.

    eval/score.py

For every tool run in eval/results/ on an app that has an answer key, compares
eval/results/<tool>/<app>/links.txt with eval/truth/<app>/links.txt and writes
eval/results/<tool>/<app>/score.txt: precision, recall and every missed or extra
link. Then writes eval/results/scores.md, one table with every score.

A link is a pair of classes (from, to). Kinds and counts are not compared. A
simple name ("Account") matches the one full name that ends with it.
"""

from __future__ import annotations

import argparse
import os
import sys
from collections import Counter
from dataclasses import dataclass
from pathlib import Path

if __package__:
    from . import links
else:
    import links

ROOT = Path(__file__).resolve().parents[1]

Pair = tuple[str, str]


@dataclass(frozen=True)
class Score:
    """One tool's links on one app, compared with the answer key. All names are full names."""

    truth: frozenset[Pair]
    found: frozenset[Pair]
    truth_classes: frozenset[str]
    found_classes: frozenset[str]

    @property
    def correct(self) -> frozenset[Pair]:
        return self.truth & self.found

    @property
    def missed(self) -> frozenset[Pair]:
        return self.truth - self.found

    @property
    def extra(self) -> frozenset[Pair]:
        return self.found - self.truth

    @property
    def missing_classes(self) -> frozenset[str]:
        """In the answer key, not in the tool's output."""
        return self.truth_classes - self.found_classes

    @property
    def unknown_classes(self) -> frozenset[str]:
        """In the tool's output, not in the answer key."""
        return self.found_classes - self.truth_classes

    @property
    def names(self) -> frozenset[str]:
        """Every class either side mentions."""
        return self.truth_classes | self.found_classes | {c for pair in self.truth | self.found for c in pair}

    @property
    def precision(self) -> float | None:
        return len(self.correct) / len(self.found) if self.found else None

    @property
    def recall(self) -> float | None:
        return len(self.correct) / len(self.truth) if self.truth else None

    @property
    def f1(self) -> float | None:
        p, r = self.precision, self.recall
        if p is None or r is None:
            return None
        return 2 * p * r / (p + r) if p + r else 0.0


def full_names(names: set[str]) -> dict[str, str]:
    """Maps each name to a full name: a simple name to the one full name among `names` that ends with it.

    A simple name with no full name to match stays as it is. One that matches several is an error.
    """
    by_simple: dict[str, set[str]] = {}
    for name in names:
        if "." in name:
            by_simple.setdefault(links.simple_name(name), set()).add(name)
    mapping = {}
    for name in names:
        candidates = {name} if "." in name else by_simple.get(name, {name})
        if len(candidates) > 1:
            raise links.LinkFileError(
                f"{name} could be any of {', '.join(sorted(candidates))}; write the full name")
        mapping[name] = next(iter(candidates))
    return mapping


def score(truth: dict[str, set[str]], found: dict[str, set[str]]) -> Score:
    full = full_names(links.names(truth) | links.names(found))

    def pairs(ls: dict[str, set[str]]) -> frozenset[Pair]:
        return frozenset((full[a], full[b]) for a, b in links.pairs(ls))

    return Score(
        truth=pairs(truth),
        found=pairs(found),
        truth_classes=frozenset(full[c] for c in truth),
        found_classes=frozenset(full[c] for c in found),
    )


def short_names(names: set[str]) -> dict[str, str]:
    """The simple name where only one class has it, the full name otherwise."""
    counts = Counter(links.simple_name(n) for n in names)
    return {n: links.simple_name(n) if counts[links.simple_name(n)] == 1 else n for n in names}


def ratio(value: float | None) -> str:
    return "-" if value is None else f"{value:.3f}"


def differences(s: Score, skip_empty: bool = False) -> list[str]:
    """Missed and extra links, then classes only one side lists, each under a heading with its count.

    The class headings appear only when they have entries; the link headings too with skip_empty.
    """
    names = short_names(set(s.names))
    sections = [
        ("missed", "in the answer key, not found", [f"{names[a]} -> {names[b]}" for a, b in s.missed], skip_empty),
        ("extra", "found, not in the answer key", [f"{names[a]} -> {names[b]}" for a, b in s.extra], skip_empty),
        ("classes not found", "in the answer key, not in the tool's output",
         [names[c] for c in s.missing_classes], True),
        ("classes not in the answer key", "in the tool's output only",
         [names[c] for c in s.unknown_classes], True),
    ]
    lines = []
    for title, meaning, items, optional in sections:
        if items or not optional:
            lines.append(f"{title} ({len(items)}): {meaning}")
            lines.extend(f"  {item}" for item in sorted(items))
    return lines


def format_score(s: Score, tool: str, app: str, truth_path: str) -> str:
    lines = [
        f"# Links found by {tool} in {app}, compared with {truth_path}",
        f"precision: {ratio(s.precision)} ({len(s.correct)} of {len(s.found)} links found are in the answer key)",
        f"recall: {ratio(s.recall)} ({len(s.correct)} of {len(s.truth)} links in the answer key were found)",
        f"f1: {ratio(s.f1)}",
        "",
        *differences(s),
    ]
    return "\n".join(lines) + "\n"


@dataclass(frozen=True)
class Row:
    tool: str
    app: str
    score: Score


def format_table(rows: list[Row]) -> str:
    lines = [
        "# Link scores",
        "",
        "The links each tool found, compared with the answer keys in [eval/truth/](../truth/).",
        "Written by `eval/score.py`; every missed and extra link is in `<tool>/<app>/score.txt`.",
        "",
        "| App | Tool | Precision | Recall | F1 | Correct | Missed | Extra |",
        "|---|---|---|---|---|---|---|---|",
    ]
    for row in sorted(rows, key=lambda r: (r.app, r.tool)):
        s = row.score
        lines.append(f"| {row.app} | {row.tool} | {ratio(s.precision)} | {ratio(s.recall)} | {ratio(s.f1)} "
                     f"| {len(s.correct)} | {len(s.missed)} | {len(s.extra)} |")
    lines += [
        "",
        "- **Precision:** of the links a tool found, the share that are in the answer key.",
        "- **Recall:** of the links in the answer key, the share the tool found.",
        "- **F1:** the harmonic mean of precision and recall.",
    ]
    return "\n".join(lines) + "\n"


def read_key(path: Path) -> dict[str, set[str]]:
    key = links.read(path)
    unlisted = links.unlisted_targets(key)
    if unlisted:
        raise links.LinkFileError(f"{path}: links to classes it does not list: {', '.join(sorted(unlisted))}")
    return key


def tool_version(out: Path, tool: str) -> str:
    """The tool line of run.txt written by eval/run.sh, or the tool's name."""
    run = out / "run.txt"
    if run.exists():
        for line in run.read_text(encoding="utf-8").splitlines():
            if line.startswith("tool: "):
                return line[len("tool: "):]
    return tool


def display(path: Path) -> str:
    try:
        return str(path.resolve().relative_to(ROOT))
    except ValueError:
        return str(path)


def run(results_dir: Path, truth_dir: Path) -> int:
    keys = {path.parent.name: path for path in sorted(truth_dir.glob("*/links.txt"))}
    outs = sorted(path.parent for path in results_dir.glob("*/*/links.txt"))
    tools = sorted({out.parent.name for out in outs})

    rows = []
    for out in outs:
        tool, app = out.parent.name, out.name
        if app not in keys:
            continue
        try:
            s = score(read_key(keys[app]), links.read(out / "links.txt"))
        except links.LinkFileError as e:
            raise links.LinkFileError(f"{tool} on {app}: {e}") from e
        version = tool_version(out, tool)
        (out / "score.txt").write_text(format_score(s, version, app, display(keys[app])), encoding="utf-8")
        rows.append(Row(version, app, s))
        print(f"{tool} {app}: precision {ratio(s.precision)}, recall {ratio(s.recall)} "
              f"({len(s.correct)} correct, {len(s.missed)} missed, {len(s.extra)} extra)")
        for line in differences(s, skip_empty=True):
            print(f"  {line}")

    if not rows:
        print("Nothing to score: no tool has results for an app with an answer key. Run eval/run.sh first.",
              file=sys.stderr)
        return 1
    unscored = sorted({out.name for out in outs} - keys.keys())
    if unscored:
        print(f"Not scored, no answer key: {', '.join(unscored)}")
    not_run = [f"{tool} on {app}" for tool in tools for app in keys
               if not (results_dir / tool / app / "links.txt").exists()]
    if not_run:
        print(f"Not run: {', '.join(not_run)}")
    table = results_dir / "scores.md"
    table.write_text(format_table(rows), encoding="utf-8")
    print(f"Wrote {display(table)}")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--results", type=Path,
                        default=Path(os.environ.get("EVAL_RESULTS_DIR", ROOT / "eval" / "results")),
                        help="where eval/run.sh wrote its results (default: eval/results)")
    parser.add_argument("--truth", type=Path,
                        default=Path(os.environ.get("EVAL_TRUTH_DIR", ROOT / "eval" / "truth")),
                        help="where the answer keys are (default: eval/truth)")
    args = parser.parse_args(argv)
    try:
        return run(args.results, args.truth)
    except (OSError, ValueError) as e:
        print(f"score.py: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
