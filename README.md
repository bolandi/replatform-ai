# RePlatform AI

Maps a legacy Java monolith, finds the safest module to pull out first, and proves it still behaves the same after the move.

**Status:** early development. The `scan` step works; the later steps are not built yet.

## Why

Mid-market companies run their core business on Java systems written 10 to 20 years ago. They work, but every change is slow and risky, the people who know them are hard to hire, and modernization projects are expensive and often go over budget. The big modernization tools are built for large enterprises.

## What it does

1. **Map:** read the codebase and show how its parts and database tables connect.
2. **Pick:** rank which module is safest to move into its own service first, with the facts behind the ranking.
3. **Lock:** generate tests that record what that module does today.
4. **Prove:** after the move, check the new service gives the same answers as the old code.

Each step is measured on open-source benchmark apps (JPetStore, Spring PetClinic, DayTrader, Plants by WebSphere, and Apache OFBiz for scale) and compared with existing tools.

## Build

Needs Java 21.

```
./mvnw verify
java -jar target/replatform.jar --help
```

Or download `replatform.jar` from the [latest release](https://github.com/bolandi/replatform-ai/releases/latest).

## Use

Scan an app's source into `map.json`:

```
java -jar target/replatform.jar scan path/to/app
```

See [docs/scan.md](docs/scan.md) for what it finds and what it reports as unresolved.

To fetch and build the benchmark apps into `testbed/apps/` (also needs Git and Maven):

```
testbed/fetch.sh
testbed/build.sh
```

To run a tool on the benchmark apps, write its results to `eval/results/`, and score them against the hand-checked answers (see [eval/README.md](eval/README.md)):

```
eval/run.sh replatform all
eval/run.sh jdeps all
eval/score.py
```

Current scores: [eval/results/scores.md](eval/results/scores.md).

## Docs

- [Problem statement](docs/problem-statement.md)
- [Current tools](docs/current-tools.md)
- [Market research](docs/market-research.md)
- [Evaluation plan](docs/evaluation-plan.md)
- [Architecture](docs/architecture.md)
- [scan](docs/scan.md)
- [Map results](docs/map-results.md)

## License

MIT
