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
    links.py from-jdeps <jdeps.txt> <classes-dir> <out-dir> [--header TEXT]
        Writes links.txt from the output of "jdeps -verbose:class" on classes-dir.
    links.py summary <links.txt>
        Prints the number of classes and links.
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

ARROW = "->"

# "   a.b.Cart    -> a.b.Item    classes": one dependency of one class, then where jdeps found the target.
JDEPS_LINE = re.compile(r"^\s+(\S+)\s+->\s+(\S+)(?:\s+.*)?$")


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


def top_level(name: str) -> str:
    """The top-level class of a binary class name: a.Outer for a.Outer$Inner and a.Outer$1."""
    return name.split("$", 1)[0]


def classes_in(classes_dir: Path) -> set[str]:
    """The top-level classes compiled into a folder, by their full names. package-info is not a class."""
    if not classes_dir.is_dir():
        raise LinkFileError(f"not a folder of compiled classes: {classes_dir}")
    found = set()
    for path in classes_dir.rglob("*.class"):
        parts = path.relative_to(classes_dir).with_suffix("").parts
        if parts[-1] not in ("package-info", "module-info"):
            found.add(top_level(".".join(parts)))
    return found


def from_jdeps(text: str, classes: set[str]) -> dict[str, set[str]]:
    """Links between the given app classes, from the output of "jdeps -verbose:class".

    Nested, anonymous and local classes count as their top-level class. Links to classes
    outside the app, and from a class to itself, are left out.
    """
    links: dict[str, set[str]] = {name: set() for name in classes}
    for number, line in enumerate(text.splitlines(), start=1):
        if not line.startswith(" "):
            continue  # a summary line, such as "classes -> java.base"
        match = JDEPS_LINE.match(line)
        if not match:
            raise LinkFileError(f"jdeps output line {number}: expected 'Class -> Class': {line!r}")
        source, target = top_level(match[1]), top_level(match[2])
        if source in links and target in links and source != target:
            links[source].add(target)
    return links


def _write_links(out_dir: str, links: dict[str, set[str]], header_text: str | None) -> Path:
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    (out / "links.txt").write_text(format_links(links, [header_text] if header_text else []), encoding="utf-8")
    return out


def _from_jdeps_command(args: argparse.Namespace) -> int:
    text = Path(args.jdeps).read_text(encoding="utf-8")
    _write_links(args.out_dir, from_jdeps(text, classes_in(Path(args.classes_dir))), args.header)
    return 0


def _from_map_command(args: argparse.Namespace) -> int:
    app_map = json.loads(Path(args.map).read_text(encoding="utf-8"))
    links, unresolved = from_map(app_map)
    out = _write_links(args.out_dir, links, args.header)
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

    jdeps = commands.add_parser("from-jdeps", help='write links.txt from the output of "jdeps -verbose:class"')
    jdeps.add_argument("jdeps")
    jdeps.add_argument("classes_dir")
    jdeps.add_argument("out_dir")
    jdeps.add_argument("--header", help="comment line at the top of links.txt")
    jdeps.set_defaults(run=_from_jdeps_command)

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
