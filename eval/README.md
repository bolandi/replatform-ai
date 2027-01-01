# Evaluation

Each tool is run on the benchmark apps in [testbed/](../testbed/apps.txt), and what it finds is compared with answers checked by hand. The current scores are in [results/scores.md](results/scores.md). The method is in [docs/evaluation-plan.md](../docs/evaluation-plan.md).

## Run

Needs Java 21 and Python 3.10 or later.

```
./mvnw -q package          # builds target/replatform.jar
testbed/fetch.sh           # fetches the apps at their pinned commits
testbed/build.sh           # compiles them, for tools that read classes
eval/run.sh replatform jpetstore-6
eval/run.sh replatform all
eval/run.sh jdeps all
eval/score.py
```

`eval/run.sh <tool> <app>` prints one line per app:

```
replatform jpetstore-6: classes: 25 links: 50 (1s) -> eval/results/replatform/jpetstore-6
```

## Tools

| Tool | Reads | Needs |
|---|---|---|
| `replatform` | The app's Java source | `./mvnw -q package` |
| `jdeps` | The app's compiled classes, in `target/classes` (Maven) or `build/classes/java/main` (Gradle) | `testbed/build.sh`; jdeps comes with the JDK |

jdeps runs with `-verbose:class -filter:none`. Without `-filter:none` it leaves out links between classes of the same package: 11 of the 50 links in the JPetStore answer key, and 30 of the 40 in PetClinic's. It reports no unresolved symbols, so its results have no `unresolved.txt`.

## Score

`eval/score.py` compares every result with the answer key for its app, if there is one, and prints one line per result, followed by the links it missed or added:

```
replatform jpetstore-6: precision 1.000, recall 1.000 (50 correct, 0 missed, 0 extra)
```

- **Precision:** of the links a tool found, the share that are in the answer key.
- **Recall:** of the links in the answer key, the share the tool found.
- **F1:** the harmonic mean of the two.

Links are compared as pairs of classes, so kinds and counts don't matter. A simple name in one file matches the full name in the other. Run it again after every `eval/run.sh`: `run.sh` replaces the whole result folder, `score.txt` included. A test fails if the committed scores don't match the committed results.

## Layout

| Path | Content | Committed |
|---|---|---|
| `truth/<app>/links.txt` | Links checked by hand from the source | yes |
| `results/<tool>/<app>/links.txt` | Links the tool found | yes |
| `results/<tool>/<app>/unresolved.txt` | What the tool could not follow, when it reports that | yes |
| `results/<tool>/<app>/run.txt` | Tool version, app commit, counts | yes |
| `results/<tool>/<app>/score.txt` | Precision, recall, every missed and extra link | yes |
| `results/scores.md` | Every score in one table | yes |
| `results/<tool>/<app>/raw/` | The tool's own output and log | no |
| `tools/<tool>.sh` | How to run one tool | yes |
| `links.py` | Reads and writes link files | yes |
| `score.py` | Compares results with the answer keys | yes |
| `tests/` | Tests for the scripts above, run in CI | yes |

Results are committed so that changes in what a tool finds show up in review. Every file in them is sorted and has no timestamps, so a rerun on the same code changes nothing.

## Link files

One block per class: the class name on its own line, then one line per other app class it uses. Lines starting with `#` are comments.

```
org.mybatis.jpetstore.service.AccountService
  -> org.mybatis.jpetstore.domain.Account
  -> org.mybatis.jpetstore.mapper.AccountMapper
```

- A link means "uses", whatever the kind (call, field, parameter, inheritance, injection). Each pair is listed once.
- Only app classes count. JDK and library classes are left out.
- Nested classes count as their top-level class.
- Every class is listed, also the ones with no links. An answer key that links to a class it does not list is an error.
- Names are fully qualified, or simple (`Account`) when the simple name is unique in the app. The answer keys use simple names to keep them readable.

## Adding a tool

Add `tools/<name>.sh` and make it executable. `run.sh` calls it two ways:

```
tools/<name>.sh --version                      # print one line
tools/<name>.sh <app-dir> <out-dir> <app-name> # write <out-dir>/links.txt
```

Write anything else the tool produces to `<out-dir>/raw/`. Exit non-zero on failure; `run.sh` then shows the end of the log. See [tools/replatform.sh](tools/replatform.sh).
