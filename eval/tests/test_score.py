import contextlib
import io
import shutil
import tempfile
import unittest
from pathlib import Path

from eval import links, score

EVAL = Path(__file__).resolve().parents[1]


def key(text):
    return links.parse(text)


class FullNamesTest(unittest.TestCase):

    def test_simple_name_matches_the_one_full_name_ending_with_it(self):
        mapping = score.full_names({"Account", "a.domain.Account", "a.web.Cart"})
        self.assertEqual("a.domain.Account", mapping["Account"])
        self.assertEqual("a.web.Cart", mapping["a.web.Cart"])

    def test_simple_name_without_a_full_name_stays(self):
        self.assertEqual({"Account": "Account"}, score.full_names({"Account"}))

    def test_simple_name_matching_two_full_names_is_an_error(self):
        with self.assertRaisesRegex(links.LinkFileError, "Account could be any of a.Account, b.Account"):
            score.full_names({"Account", "a.Account", "b.Account"})


class ScoreTest(unittest.TestCase):

    def test_simple_names_in_the_key_match_full_names_found(self):
        s = score.score(key("Cart\n  -> Item\nItem\n"), key("p.Cart\n  -> p.Item\np.Item\n"))
        self.assertEqual(1.0, s.precision)
        self.assertEqual(1.0, s.recall)
        self.assertEqual(frozenset({("p.Cart", "p.Item")}), s.correct)

    def test_missed_and_extra_links(self):
        s = score.score(key("A\n  -> B\n  -> C\nB\nC\nD\n"), key("A\n  -> B\n  -> D\nB\nC\nD\n"))
        self.assertEqual(frozenset({("A", "C")}), s.missed)
        self.assertEqual(frozenset({("A", "D")}), s.extra)
        self.assertEqual(0.5, s.precision)
        self.assertEqual(0.5, s.recall)
        self.assertEqual(0.5, s.f1)

    def test_classes_listed_on_one_side_only(self):
        s = score.score(key("A\n  -> B\nB\n"), key("A\nC\n"))
        self.assertEqual(frozenset({"B"}), s.missing_classes)
        self.assertEqual(frozenset({"C"}), s.unknown_classes)

    def test_nothing_found_leaves_precision_undefined(self):
        s = score.score(key("A\n  -> B\nB\n"), key("A\nB\n"))
        self.assertIsNone(s.precision)
        self.assertEqual(0.0, s.recall)
        self.assertIsNone(s.f1)
        self.assertEqual("-", score.ratio(s.precision))

    def test_no_overlap_gives_f1_zero(self):
        s = score.score(key("A\n  -> B\nB\nC\n"), key("A\n  -> C\nB\nC\n"))
        self.assertEqual(0.0, s.f1)


class FormatTest(unittest.TestCase):

    def test_score_file_lists_every_difference(self):
        s = score.score(key("Cart\n  -> Item\n  -> Order\nItem\nOrder\n"),
                        key("p.Cart\n  -> p.Item\n  -> p.Price\np.Item\np.Price\n"))
        expected = """# Links found by t 1.0 in shop, compared with truth/shop/links.txt
precision: 0.500 (1 of 2 links found are in the answer key)
recall: 0.500 (1 of 2 links in the answer key were found)
f1: 0.500

missed (1): in the answer key, not found
  Cart -> Order
extra (1): found, not in the answer key
  Cart -> Price
classes not found (1): in the answer key, not in the tool's output
  Order
classes not in the answer key (1): in the tool's output only
  Price
"""
        self.assertEqual(expected, score.format_score(s, "t 1.0", "shop", "truth/shop/links.txt"))

    def test_names_shared_by_two_classes_are_written_in_full(self):
        s = score.score(key("a.X\n  -> b.X\nb.X\n"), key("a.X\nb.X\n"))
        self.assertIn("  a.X -> b.X", score.differences(s))

    def test_table_is_sorted_by_app_then_tool(self):
        s = score.score(key("A\n"), key("A\n"))
        table = score.format_table([score.Row("t2", "shop", s), score.Row("t1", "shop", s), score.Row("t1", "bank", s)])
        rows = [line.split(" | ")[:2] for line in table.splitlines() if line.startswith("| ") and "---" not in line]
        self.assertEqual([["| App", "Tool"], ["| bank", "t1"], ["| shop", "t1"], ["| shop", "t2"]], rows)


class RunTest(unittest.TestCase):

    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.tmp)
        self.results = self.tmp / "results"
        self.truth = self.tmp / "truth"

    def write(self, path, text):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")

    def score(self):
        out, err = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            code = score.main(["--results", str(self.results), "--truth", str(self.truth)])
        return code, out.getvalue(), err.getvalue()

    def test_writes_a_score_per_run_and_one_table(self):
        self.write(self.truth / "shop" / "links.txt", "Cart\n  -> Item\n  -> Order\nItem\nOrder\n")
        self.write(self.results / "t" / "shop" / "links.txt", "p.Cart\n  -> p.Item\np.Item\np.Order\n")
        self.write(self.results / "t" / "shop" / "run.txt", "tool: t 1.0\napp: shop\n")
        self.write(self.results / "t" / "bank" / "links.txt", "q.Account\n")
        code, out, err = self.score()
        self.assertEqual(0, code, err)
        self.assertIn("t shop: precision 1.000, recall 0.500 (1 correct, 1 missed, 0 extra)", out)
        self.assertIn("    Cart -> Order", out)
        self.assertNotIn("extra (0)", out)
        self.assertIn("Not scored, no answer key: bank", out)
        self.assertIn("recall: 0.500", (self.results / "t" / "shop" / "score.txt").read_text(encoding="utf-8"))
        self.assertFalse((self.results / "t" / "bank" / "score.txt").exists())
        table = (self.results / "scores.md").read_text(encoding="utf-8")
        self.assertIn("| shop | t 1.0 | 1.000 | 0.500 | 0.667 | 1 | 1 | 0 |", table)

    def test_apps_a_tool_has_not_run_are_listed(self):
        self.write(self.truth / "shop" / "links.txt", "A\n")
        self.write(self.truth / "bank" / "links.txt", "B\n")
        self.write(self.results / "t" / "shop" / "links.txt", "A\n")
        code, out, _ = self.score()
        self.assertEqual(0, code)
        self.assertIn("Not run: t on bank", out)

    def test_nothing_to_score_is_an_error(self):
        self.write(self.truth / "shop" / "links.txt", "A\n")
        code, _, err = self.score()
        self.assertEqual(1, code)
        self.assertIn("Nothing to score", err)

    def test_answer_key_linking_to_a_class_it_does_not_list_is_an_error(self):
        self.write(self.truth / "shop" / "links.txt", "A\n  -> Typo\n")
        self.write(self.results / "t" / "shop" / "links.txt", "A\n")
        code, _, err = self.score()
        self.assertEqual(1, code)
        self.assertIn("t on shop:", err)
        self.assertIn("links to classes it does not list: Typo", err)

    def test_committed_scores_match_the_committed_results(self):
        results = self.tmp / "committed"
        shutil.copytree(EVAL / "results", results, ignore=shutil.ignore_patterns("raw"))
        with contextlib.redirect_stdout(io.StringIO()):
            self.assertEqual(0, score.main(["--results", str(results), "--truth", str(EVAL / "truth")]))
        for written in sorted(results.glob("**/score.txt")) + [results / "scores.md"]:
            committed = EVAL / "results" / written.relative_to(results)
            with self.subTest(path=str(written.relative_to(results))):
                self.assertTrue(committed.exists(), "not committed: run eval/score.py")
                self.assertEqual(committed.read_text(encoding="utf-8"), written.read_text(encoding="utf-8"),
                                 "out of date: run eval/score.py")


if __name__ == "__main__":
    unittest.main()
