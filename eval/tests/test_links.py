import contextlib
import io
import json
import tempfile
import unittest
from pathlib import Path

from eval import links

TRUTH = Path(__file__).resolve().parents[1] / "truth"


class ParseTest(unittest.TestCase):

    def test_reads_blocks_and_skips_comments_and_blank_lines(self):
        text = """# header
## domain

Order
  -> Account
  -> LineItem

Account
"""
        self.assertEqual({"Order": {"Account", "LineItem"}, "Account": set()}, links.parse(text))

    def test_repeated_links_and_blocks_are_merged(self):
        text = "A\n  -> B\n  -> B\nA\n  -> C\n"
        self.assertEqual({"A": {"B", "C"}}, links.parse(text))

    def test_link_before_any_class_is_an_error(self):
        with self.assertRaisesRegex(links.LinkFileError, "x.txt:1: link before any class"):
            links.parse("  -> B\n", "x.txt")

    def test_empty_link_is_an_error(self):
        with self.assertRaisesRegex(links.LinkFileError, ":2: expected '-> ClassName'"):
            links.parse("A\n  ->\n")

    def test_link_with_extra_words_is_an_error(self):
        with self.assertRaisesRegex(links.LinkFileError, ":2: expected '-> ClassName'"):
            links.parse("A\n  -> B calls\n")

    def test_class_line_with_spaces_is_an_error(self):
        with self.assertRaisesRegex(links.LinkFileError, ":1: expected a class name"):
            links.parse("Order Service\n")

    def test_every_answer_key_parses_and_lists_every_class_it_links_to(self):
        files = sorted(TRUTH.glob("*/links.txt"))
        self.assertTrue(files, "no answer keys found")
        for path in files:
            with self.subTest(path=path.parent.name):
                key = links.read(path)
                self.assertGreater(links.count(key), 0)
                self.assertEqual(set(), links.unlisted_targets(key))

    def test_pairs_and_names(self):
        data = links.parse("A\n  -> B\n  -> C\nB\n")
        self.assertEqual({("A", "B"), ("A", "C")}, links.pairs(data))
        self.assertEqual({"A", "B", "C"}, links.names(data))

    def test_unlisted_targets(self):
        self.assertEqual({"C"}, links.unlisted_targets(links.parse("A\n  -> B\n  -> C\nB\n")))


class FormatTest(unittest.TestCase):

    def test_sorted_and_grouped_by_package(self):
        data = {"b.Z": {"a.Y", "a.X"}, "a.X": set(), "Top": {"a.X"}}
        expected = """# Links found by test

## (default package)

Top
  -> a.X

## a

a.X

## b

b.Z
  -> a.X
  -> a.Y
"""
        self.assertEqual(expected, links.format_links(data, ["Links found by test"]))

    def test_format_then_parse_gives_the_same_links(self):
        data = {"p.A": {"p.B", "q.C"}, "p.B": set(), "q.C": {"p.A"}}
        self.assertEqual(data, links.parse(links.format_links(data)))


class FromMapTest(unittest.TestCase):

    MAP = {
        "app": "shop",
        "nodes": [{"id": "p.A"}, {"id": "p.B"}, {"id": "p.C"}],
        "edges": [
            {"from": "p.A", "to": "p.B", "kind": "calls", "count": 3},
            {"from": "p.A", "to": "p.B", "kind": "uses-type", "count": 1},
            {"from": "p.C", "to": "p.A", "kind": "extends", "count": 1},
        ],
        "unresolved": [
            {"in": "p.C", "symbol": "x.run(...)", "reason": "unknown-receiver"},
            {"in": "p.A", "symbol": "Missing", "reason": "unknown-type"},
        ],
    }

    def test_one_link_per_pair_whatever_the_kinds(self):
        found, _ = links.from_map(self.MAP)
        self.assertEqual({"p.A": {"p.B"}, "p.B": set(), "p.C": {"p.A"}}, found)

    def test_unresolved_lines_are_sorted(self):
        _, unresolved = links.from_map(self.MAP)
        self.assertEqual(["p.A\tunknown-type\tMissing", "p.C\tunknown-receiver\tx.run(...)"], unresolved)

    def test_a_file_that_is_not_a_map_is_an_error(self):
        with self.assertRaisesRegex(links.LinkFileError, "not a map.json"):
            links.from_map({"nodes": [{"name": "A"}]})

    def test_command_writes_links_and_unresolved(self):
        with tempfile.TemporaryDirectory() as tmp:
            map_file = Path(tmp) / "map.json"
            map_file.write_text(json.dumps(self.MAP), encoding="utf-8")
            out = Path(tmp) / "out"
            self.assertEqual(0, links.main(["from-map", str(map_file), str(out), "--header", "Links found by t"]))
            text = (out / "links.txt").read_text(encoding="utf-8")
            self.assertTrue(text.startswith("# Links found by t\n"))
            self.assertEqual({"p.A": {"p.B"}, "p.B": set(), "p.C": {"p.A"}}, links.parse(text))
            rows = (out / "unresolved.txt").read_text(encoding="utf-8").splitlines()
            self.assertEqual("# in\treason\tsymbol", rows[0])
            self.assertEqual(3, len(rows))

    def test_command_reports_a_bad_map_without_a_traceback(self):
        with tempfile.TemporaryDirectory() as tmp:
            map_file = Path(tmp) / "map.json"
            map_file.write_text("{not json", encoding="utf-8")
            err = io.StringIO()
            with contextlib.redirect_stderr(err):
                self.assertEqual(1, links.main(["from-map", str(map_file), tmp]))
            self.assertTrue(err.getvalue().startswith("links.py: "))


class FromJdepsTest(unittest.TestCase):

    OUTPUT = """classes -> java.base
classes -> not found
   p.Cart                                             -> java.lang.Object                                   java.base
   p.Cart                                             -> p.Item                                             classes
   p.Cart                                             -> p.Cart$Line                                        classes
   p.Cart$Line                                        -> p.Price                                            classes
   p.Cart$1                                           -> p.Item                                             classes
   p.Item                                             -> org.lib.Thing                                      not found
"""

    def test_nested_classes_count_as_their_top_level_class(self):
        found = links.from_jdeps(self.OUTPUT, {"p.Cart", "p.Item", "p.Price"})
        self.assertEqual({"p.Cart": {"p.Item", "p.Price"}, "p.Item": set(), "p.Price": set()}, found)

    def test_unexpected_line_is_an_error(self):
        with self.assertRaisesRegex(links.LinkFileError, "jdeps output line 2"):
            links.from_jdeps("classes -> java.base\n   p.Cart uses p.Item\n", {"p.Cart"})

    def test_classes_in_a_folder_skip_package_info(self):
        with tempfile.TemporaryDirectory() as tmp:
            for name in ["p/Cart.class", "p/Cart$Line.class", "p/Cart$1.class", "p/q/Item.class",
                         "p/package-info.class", "Top.class", "p/notes.txt"]:
                path = Path(tmp) / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(b"")
            self.assertEqual({"p.Cart", "p.q.Item", "Top"}, links.classes_in(Path(tmp)))

    def test_missing_classes_folder_is_an_error(self):
        with self.assertRaisesRegex(links.LinkFileError, "not a folder of compiled classes"):
            links.classes_in(Path("/nonexistent/classes"))


if __name__ == "__main__":
    unittest.main()
