# Architecture

RePlatform AI is one command-line program, `replatform.jar`, with one command per step. Each step reads files and writes files, so any step can be run, checked or replaced on its own.

```
source code ──scan──► map.json ──map──► map.html
                         │
                         └──pick──► candidates.md
                                        │
                     chosen module ──lock──► tests that pass on today's code
                                                  │
           old and new versions + recorded requests ──prove──► differences report
```

## Steps

| Command | Reads | Writes | LLM |
|---|---|---|---|
| `scan` | Java source, optional library jars | `map.json` | no |
| `map` | `map.json` | `map.html`, one offline page | no |
| `pick` | `map.json` | `candidates.md`: modules ranked safest first, with the facts behind each rank | optional |
| `lock` | `map.json`, a module, the app | JUnit tests that pass on the unchanged code, and their scores | optional |
| `prove` | two running versions, recorded requests | every difference, marked expected or unexpected | no |

## map.json

The contract between `scan` and every later step.

| Field | Content |
|---|---|
| `app`, `scannedAt` | Name and time of the scan |
| `nodes` | One per top-level type: id, kind, package, lines, file, role (service, controller, mapper, entity...) |
| `edges` | Links between app types: from, to, kind (calls, extends, implements, uses-type, injects), count |
| `tables` | Database tables, with the types that read, write or map them (not written yet) |
| `unresolved` | What the scanner saw but could not follow, with a reason |

Lists are sorted, so two scans of the same code give the same file and diff cleanly. Nothing is dropped silently: what cannot be resolved goes to `unresolved`.

## Packages

Under `ai.replatform`:

| Package | Job |
|---|---|
| `cli` | Reads the command line, runs a step, sets the exit code |
| `model` | The `map.json` records and reading and writing them |
| `scan` | Parses source and resolves names into nodes and edges |
| `data` | Finds tables in JPA, MyBatis and JDBC code |
| `map` | Renders `map.html` |
| `pick`, `lock`, `prove` | One package per later step |
| `llm` | The one place that talks to a language model |

Dependencies point one way: `cli` uses the steps, the steps use `model`, and `model` uses nothing of ours.

## Decisions

Choices someone could question are recorded in [decisions/](decisions/README.md).
