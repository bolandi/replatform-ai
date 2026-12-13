# RePlatform AI

Maps a legacy Java monolith, finds the safest module to pull out first, and proves it still behaves the same after the move.

**Status:** early development. Nothing to install yet.

## Why

Mid-market companies run their core business on Java systems written 10 to 20 years ago. They work, but every change is slow and risky, the people who know them are hard to hire, and modernization projects are expensive and often go over budget. The big modernization tools are built for large enterprises.

## What it does

1. **Map:** read the codebase and show how its parts and database tables connect.
2. **Pick:** rank which module is safest to move into its own service first, with the facts behind the ranking.
3. **Lock:** generate tests that record what that module does today.
4. **Prove:** after the move, check the new service gives the same answers as the old code.

Each step is measured on open-source benchmark apps (JPetStore, Spring PetClinic, DayTrader, AcmeAir, Plants by WebSphere) and compared with existing tools.

## Docs

- [Problem statement](docs/problem-statement.md)
- [Current tools](docs/current-tools.md)

## Progress

Work is tracked in this repo's issues and milestones. Time spent is logged as comments on each issue.

## License

MIT
