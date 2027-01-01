# Evaluation plan

How we check that each step works, and how it compares with tools that already exist.

## Main question

When a module is moved out of an old Java app, which tests catch the most breakage: tests drafted by an LLM (large language model), or tests from existing generators?

Good tools for mapping code already exist, so Map and Pick are kept small. Most of the effort goes into Lock and Prove.

## Where the LLM is used

| Step | LLM | Why |
|---|---|---|
| Map | no | A parser gives the same exact answer every time, for free |
| Pick | suggests which classes belong together, and why | Naming and grouping take judgment |
| Lock | drafts the tests | Main comparison; only tests that pass on the unchanged code are kept |
| Prove | no | Comparing responses needs no judgment |

Both uses are optional. A local model can be used, so that code stays private. Each LLM step runs several times, because its answers vary, and we report the spread, the model and the cost.

## Benchmark apps

Fetched at pinned commits by `testbed/fetch.sh`.

| App | Role |
|---|---|
| JPetStore | Main target: every step is measured on it, with answers checked by hand |
| Spring PetClinic | Second app, to see whether results hold on modern code, with links checked by hand |
| DayTrader | Larger and harder: Java EE, with wiring a parser cannot see (JNDI, XML) |
| Plants by WebSphere | Extra, if time allows |
| Apache OFBiz | Scale check: a large ERP started in 2001, 1,094 types. Map only, not scored |

JPetStore, DayTrader and Plants by WebSphere are also used in the [Mono2Micro paper](https://arxiv.org/abs/2107.09698).

## What we measure

| Step | Compared tools | Known answer | Measure |
|---|---|---|---|
| Map | our scanner, jdeps | links checked by hand | precision, recall |
| Pick | graph clustering, LLM-assisted split | reference split | match with the reference, plus SM, ICP, IFN, NED |
| Lock | EvoSuite, Randoop, LLM-drafted tests | the module's behavior today | line and branch coverage (JaCoCo), mutation score (PIT) |
| Prove | old module against moved module | the old module's responses | unexplained differences |

### Map

A link is one class using another: from and to. Our scanner also records the kind (calls, extends, implements, uses-type, injects) and a count, but jdeps reports neither, and the answer keys leave them out, so every tool is scored on from and to only.

- **Precision:** of the links a tool reports, how many are real.
- **Recall:** of the real links, how many the tool reports.

Test code is left out. Nested classes count as their top-level class. Links that cannot be resolved are counted and listed. If jdeps does as well as our scanner, we use jdeps.

### Pick

- **SM** (structural modularity): links stay inside modules rather than crossing them. Higher is better.
- **ICP** (inter-partition call percentage): share of calls that cross modules. Lower is better.
- **IFN** (interface number): average number of interfaces a module exposes. Lower is better.
- **NED** (non-extreme distribution): share of classes in modules that are too small or too large; 5 to 20 classes is normal. Lower is better.

Formulas follow the Mono2Micro paper. These scores describe the shape of a split, not whether it is right, so each split is also compared with a reference.

### Lock

Each tool gets the same module and the same time limit. Only tests that pass on the unchanged code several times in a row are kept. Coverage shows what the tests run; the mutation score shows whether they notice a change.

### Prove

The same recorded requests go to the old and the moved version, starting from the same data. Expected differences, such as timestamps and generated ids, are listed in advance with a reason. Anything else is unexplained. Target: zero. The check itself is tested by adding a bug on purpose and confirming it is reported.

## Where the known answers come from

- **Links:** written by hand from the source for JPetStore and Spring PetClinic. Where a tool disagrees, the source is checked again and any correction is recorded in the answer key's notes.
- **Reference split:** taken from a published paper if one covers our version of the app. Otherwise written by hand, with reasons, before running any split.

Answers are stored in `eval/truth/`.

## How it runs

`eval/run.sh <tool> <app>` writes to `eval/results/<tool>/<app>/`, and `eval/score.py` compares that with `eval/truth/` and writes `eval/results/scores.md`. Tool versions and settings are recorded with each result. See [eval/README.md](../eval/README.md).

## Limits

- Published scores are not directly comparable with ours. Mono2Micro counts calls while the app runs; we count them in the source. App versions differ too. We run the baselines ourselves on the same input.
- Mono2Micro does not publish a reference split in the parts of the paper we have checked, so ours may have to be written by hand.
- Hand-made answers can contain mistakes or favor our own tool. They are public, so others can check them.
- Four sample apps are not proof for large business systems.
- Some older tools may need an older Java version than the apps do.
