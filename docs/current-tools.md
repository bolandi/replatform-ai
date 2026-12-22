# Current tools

What exists as of December 2026, from each vendor's own pages.

| Tool | What it does | Built for | What it leaves open |
|---|---|---|---|
| [AWS Transform](https://aws.amazon.com/transform/) | AI agents for large migrations: mainframe COBOL to Java with decomposition into business domains; a custom mode runs Java upgrades and other transformations, including microservice decomposition. | Large enterprises on AWS | Tied to AWS and to large programs; mainframe first. |
| [vFunction](https://vfunction.com) | Static and runtime analysis of Java and .NET apps to find domains, track architecture drift and extract services. | Enterprises, priced per app | Paid platform with setup; heavy for a small team. |
| [GitHub Copilot app modernization](https://learn.microsoft.com/en-us/azure/developer/github-copilot-app-modernization/overview) | Upgrades Java versions and frameworks (for example Java 8 to 21, Spring Boot 2 to 3) and helps move apps to Azure. | Teams on GitHub and Azure | Upgrades, not splitting a monolith. |
| [Konveyor](https://www.konveyor.io) and Kai (open source) | Rules find what blocks a platform move (for example Java EE to Quarkus); Kai drafts code fixes with an LLM. | Platform migrations at scale | Not about finding service boundaries. |
| [OpenRewrite](https://docs.openrewrite.org) / [Moderne](https://www.moderne.ai) | Repeatable automatic refactoring recipes across many repositories. | Large codebases, many repos | Rule-based edits; no plan for splitting. |
| [Diffblue Cover](https://www.diffblue.com) | Writes Java unit tests automatically. | Enterprise Java | Tests only; paid. |
| [IBM Mono2Micro](https://arxiv.org/abs/2107.09698) (research) | Splits Java monoliths using business use cases and runtime call traces. | Enterprise; published paper | Research tool, needs runtime traces. We compare on three of its benchmark apps: DayTrader, JPetStore and Plants by WebSphere. |

## The gap

No tool on this list gives a small team one free, local loop for a single module: what does it touch, is it safe to move first, what does it do today, and does the moved version still do the same. The upgrade tools change versions; the decomposition tools are enterprise platforms.

## Checking that behavior stays the same

Checked in December 2026, because proving that nothing changed is the part of our product with the most value.

| Tool | What it does | What it leaves open |
|---|---|---|
| [Keploy](https://github.com/keploy/keploy) (open source, paid tiers) | Records an app's real API traffic and database calls, and replays them later as regression tests. Supports Java. | Works on whole services. Does not say which module to move or what it touches. |
| [Diffy](https://github.com/twitter-archive/diffy) (open source; Twitter's version archived in 2020, continued as [Opendiffy](https://github.com/opendiffy/diffy)) | Sends the same request to the old and new version, plus a second old copy, to filter out differences that are just noise. | Ignores requests that change data, by default. No test generation. |
| [Speedscale](https://speedscale.com) | Captures and replays traffic for load and regression tests. | Commercial, aimed at cloud services. |
| [AWS Transform](https://docs.aws.amazon.com/transform/latest/userguide/dotnet-testing-and-validation.html) | For .NET web projects, can launch the old and new version and compare them. For custom Java transformations, relies on the project's own build and tests. | Tied to AWS; the comparison does not sign in or submit forms. |
| [Diffblue Cover](https://www.diffblue.com) | Writes unit tests that record what Java code does today. | Unit tests only; paid. |

Research is active on the same question. Most of it targets COBOL-to-Java translation ([example](https://arxiv.org/pdf/2607.28271)), and one 2026 study found that existing tests can overstate how well LLM-made refactorings keep behavior ([paper](https://arxiv.org/pdf/2602.15761)).

**What this means for us.** Each part already exists somewhere: record and replay (Keploy, Diffy), tests that record behavior (Diffblue, EvoSuite), and old-versus-new comparison (AWS Transform for .NET). What we did not find is one free tool that, for a single module of a Java monolith, finds what it touches, records its behavior, and proves the moved version matches. That combination is our case. Prove should reuse proven ideas, such as Diffy's noise filtering, rather than invent new ones.

## What research says about the AI part

A 2026 study at ICSA ([paper](https://conf.researchr.org/details/icsa-2026/icsa-2026-papers/27/LLMs-for-Architectural-Refactoring-An-Exploratory-study-on-Monoliths-to-Microservice)) found LLM-made decompositions scored better than older techniques on several quality measures but still did not match the splits experts aimed for. So the tool should draft and explain, and a person decides.
