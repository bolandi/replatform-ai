#!/usr/bin/env python3
"""Read and write link files: for each class of an app, the other app classes it uses.

A link file lists one block per class: the class name on its own line, then one
"  -> Target" line per class it uses. Lines starting with "#" are comments, and
blank lines are ignored:

    # Links found by replatform in jpetstore-6
    ## org.mybatis.jpetstore.service

    org.mybatis.jpetstore.service.AccountService
      -> org.mybatis.jpetstore.domain.Account
      -> org.mybatis.jpetstore.mapper.AccountMapper

Names are fully qualified, or simple ("Account") when the simple name is unique
in the app. Every class is listed, also the ones that use no other class.

Commands:

    links.py from-map <map.json> <out-dir> [--header TEXT]
        Writes links.txt and unresolved.txt from a map.json written by scan.
    links.py summary <links.txt>
        Prints the number of classes and links.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ARROW = "->"


class LinkFileError(ValueError):
    """A link file that does not follow the format."""


def parse(text: str, source: str = "<links>") -> dict[str, set[str]]:
    """Returns each class mapped to the set of classes it uses, as written."""
    links: dict[str, set[str]] = {}
    current: str | None = None
    for number, raw in enumerate(text.splitlines(), start=1):
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith(ARROW):
            target = line[len(ARROW):].strip()
            if current is None:
                raise LinkFileError(f"{source}:{number}: link before any class: {raw!r}")
            if not target or " " in target:
                raise LinkFileError(f"{source}:{number}: expected '-> ClassName': {raw!r}")
            links[current].add(target)
            continue
        if " " in line or ARROW in line:
            raise LinkFileError(f"{source}:{number}: expected a class name: {raw!r}")
        current = line
        links.setdefault(current, set())
    return links


def read(path: Path) -> dict[str, set[str]]:
    return parse(path.read_text(encoding="utf-8"), str(path))


def format_links(links: dict[str, set[str]], header: list[str] | None = None) -> str:
    """Writes links sorted, grouped under a "## package" comment per package."""
    lines = [f"# {h}" if h else "#" for h in header or []]
    package = None
    for name in sorted(links, key=lambda n: (package_of(n), n)):
        if package_of(name) != package:
            package = package_of(name)
            if lines:
                lines.append("")
            lines.append(f"## {package or '(default package)'}")
        lines.append("")
        lines.append(name)
        lines.extend(f"  {ARROW} {target}" for target in sorted(links[name]))
    return "\n".join(lines) + "\n"


def package_of(name: str) -> str:
    return name.rpartition(".")[0]


def simple_name(name: str) -> str:
    return name.rpartition(".")[2]


def count(links: dict[str, set[str]]) -> int:
    return sum(len(targets) for targets in links.values())


def pairs(links: dict[str, set[str]]) -> set[tuple[str, str]]:
    """Every link as a (from, to) pair."""
    return {(name, target) for name, targets in links.items() for target in targets}


def names(links: dict[str, set[str]]) -> set[str]:
    """Every class the file mentions: the listed classes and the targets of their links."""
    return set(links) | {target for _, target in pairs(links)}


def unlisted_targets(links: dict[str, set[str]]) -> set[str]:
    """Targets that are not listed as a class, which a complete link file does not have."""
    return names(links) - links.keys()


def from_map(app_map: dict) -> tuple[dict[str, set[str]], list[str]]:
    """Links and unresolved lines from a map.json: one link per (from, to), whatever its kinds."""
    try:
        links: dict[str, set[str]] = {node["id"]: set() for node in app_map["nodes"]}
        for edge in app_map["edges"]:
            links.setdefault(edge["from"], set()).add(edge["to"])
        unresolved = sorted(
            f"{u['in']}\t{u['reason']}\t{u['symbol']}" for u in app_map.get("unresolved", [])
        )
    except (KeyError, TypeError) as e:
        raise LinkFileError(f"not a map.json written by scan: missing {e}") from e
    return links, unresolved


def _from_map_command(args: argparse.Namespace) -> int:
    app_map = json.loads(Path(args.map).read_text(encoding="utf-8"))
    links, unresolved = from_map(app_map)
    out = Path(args.out_dir)
    out.mkdir(parents=True, exist_ok=True)
    header = [args.header] if args.header else []
    (out / "links.txt").write_text(format_links(links, header), encoding="utf-8")
    text = "# in\treason\tsymbol\n" + "".join(line + "\n" for line in unresolved)
    (out / "unresolved.txt").write_text(text, encoding="utf-8")
    return 0


def _summary_command(args: argparse.Namespace) -> int:
    links = read(Path(args.links))
    print(f"classes: {len(links)}")
    print(f"links: {count(links)}")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    commands = parser.add_subparsers(dest="command", required=True)

    convert = commands.add_parser("from-map", help="write links.txt and unresolved.txt from a map.json")
    convert.add_argument("map")
    convert.add_argument("out_dir")
    convert.add_argument("--header", help="comment line at the top of links.txt")
    convert.set_defaults(run=_from_map_command)

    summary = commands.add_parser("summary", help="print the number of classes and links")
    summary.add_argument("links")
    summary.set_defaults(run=_summary_command)

    args = parser.parse_args(argv)
    try:
        return args.run(args)
    except (OSError, ValueError) as e:
        print(f"links.py: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
