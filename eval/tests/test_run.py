"""Runs eval/run.sh end to end on the scanner's test app. Needs target/replatform.jar."""

import os
import shutil
import subprocess
import textwrap
import tempfile
import unittest
from pathlib import Path

from eval import links

ROOT = Path(__file__).resolve().parents[2]
RUN = ROOT / "eval" / "run.sh"
JAR = ROOT / "target" / "replatform.jar"
FIXTURE = ROOT / "src" / "test" / "resources" / "fixture-app"


@unittest.skipUnless(JAR.exists(), "build the jar first: ./mvnw -q package")
class RunTest(unittest.TestCase):

    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.tmp)
        self.apps = self.tmp / "apps"
        self.results = self.tmp / "results"
        shutil.copytree(FIXTURE, self.apps / "shop")

    def run_eval(self, *args):
        env = dict(os.environ, EVAL_APPS_DIR=str(self.apps), EVAL_RESULTS_DIR=str(self.results))
        return subprocess.run([str(RUN), *args], env=env, capture_output=True, text=True, cwd=ROOT)

    def test_writes_links_unresolved_and_run_summary(self):
        result = self.run_eval("replatform", "shop")
        self.assertEqual(0, result.returncode, result.stderr)
        out = self.results / "replatform" / "shop"
        found = links.read(out / "links.txt")
        self.assertEqual(13, len(found))
        self.assertIn("com.example.shop.model.Product", found["com.example.shop.web.OrderPage"])
        run = (out / "run.txt").read_text(encoding="utf-8")
        self.assertIn("app: shop\n", run)
        self.assertIn("classes: 13\n", run)
        self.assertIn("unresolved: 6\n", run)
        self.assertTrue((out / "raw" / "map.json").exists())
        self.assertIn("replatform shop: classes: 13", result.stdout)

    def test_a_second_run_replaces_the_first(self):
        self.assertEqual(0, self.run_eval("replatform", "shop").returncode)
        stale = self.results / "replatform" / "shop" / "stale.txt"
        stale.write_text("old", encoding="utf-8")
        self.assertEqual(0, self.run_eval("replatform", "shop").returncode)
        self.assertFalse(stale.exists())

    def test_unknown_tool_is_a_usage_error(self):
        result = self.run_eval("nope", "shop")
        self.assertEqual(2, result.returncode)
        self.assertIn("Unknown tool: nope", result.stderr)

    def test_unknown_app_is_a_usage_error(self):
        result = self.run_eval("replatform", "nope")
        self.assertEqual(2, result.returncode)
        self.assertIn("Unknown app: nope", result.stderr)

    def test_app_listed_but_not_fetched_says_how_to_fetch_it(self):
        result = self.run_eval("replatform", "jpetstore-6")
        self.assertEqual(2, result.returncode)
        self.assertIn("testbed/fetch.sh jpetstore-6", result.stderr)

    def test_all_runs_every_listed_app_and_fails_if_one_fails(self):
        shutil.move(self.apps / "shop", self.apps / "jpetstore-6")
        result = self.run_eval("replatform", "all")
        self.assertEqual(1, result.returncode)
        self.assertIn("replatform jpetstore-6: classes: 13", result.stdout)
        self.assertIn("App not fetched: spring-petclinic", result.stderr)
        self.assertIn("App not fetched: sample.daytrader8", result.stderr)
        self.assertTrue((self.results / "replatform" / "jpetstore-6" / "run.txt").exists())

    def test_missing_arguments_print_usage(self):
        result = self.run_eval("replatform")
        self.assertEqual(2, result.returncode)
        self.assertIn("Usage: eval/run.sh <tool> <app|all>", result.stderr)


@unittest.skipUnless(shutil.which("javac") and shutil.which("jdeps"), "needs a JDK on the PATH")
class JdepsTest(unittest.TestCase):

    SOURCES = {
        "p/Cart.java": """
            package p;
            public class Cart {
                private final java.util.List<Item> items = new java.util.ArrayList<>();
                class Line { Price price; }
            }
        """,
        "p/Item.java": "package p; public class Item { }",
        "p/q/Price.java": "package p.q; public class Price { }",
    }

    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())
        self.addCleanup(shutil.rmtree, self.tmp)
        self.app = self.tmp / "apps" / "shop"
        self.results = self.tmp / "results"
        src = self.app / "src" / "main" / "java"
        for name, text in self.SOURCES.items():
            path = src / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(textwrap.dedent(text).replace("Price price", "p.q.Price price"), encoding="utf-8")

    def run_eval(self):
        env = dict(os.environ, EVAL_APPS_DIR=str(self.app.parent), EVAL_RESULTS_DIR=str(self.results))
        return subprocess.run([str(RUN), "jdeps", "shop"], env=env, capture_output=True, text=True, cwd=ROOT)

    def test_links_from_compiled_classes_include_same_package_and_nested_classes(self):
        sources = [str(p) for p in (self.app / "src").rglob("*.java")]
        subprocess.run(["javac", "-d", str(self.app / "target" / "classes"), *sources], check=True)
        result = self.run_eval()
        self.assertEqual(0, result.returncode, result.stderr)
        out = self.results / "jdeps" / "shop"
        self.assertEqual({"p.Cart": {"p.Item", "p.q.Price"}, "p.Item": set(), "p.q.Price": set()},
                         links.read(out / "links.txt"))
        run = (out / "run.txt").read_text(encoding="utf-8")
        self.assertRegex(run, r"tool: jdeps \d+")
        self.assertNotIn("unresolved:", run)

    def test_app_not_built_says_how_to_build_it(self):
        result = self.run_eval()
        self.assertEqual(1, result.returncode)
        self.assertIn("Build the app first: testbed/build.sh shop", result.stderr)


if __name__ == "__main__":
    unittest.main()
