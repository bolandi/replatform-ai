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
| [IBM Mono2Micro](https://arxiv.org/abs/2107.09698) (research) | Splits Java monoliths using business use cases and runtime call traces. | Enterprise; published paper | Research tool, needs runtime traces. Its benchmark apps (DayTrader, AcmeAir, JPetStore, Plants by WebSphere) are the ones we compare on. |

## The gap

No tool on this list gives a small team one free, local loop for a single module: what does it touch, is it safe to move first, what does it do today, and does the moved version still do the same. The upgrade tools change versions; the decomposition tools are enterprise platforms.

## What research says about the AI part

A 2026 study at ICSA ([paper](https://conf.researchr.org/details/icsa-2026/icsa-2026-papers/27/LLMs-for-Architectural-Refactoring-An-Exploratory-study-on-Monoliths-to-Microservice)) found LLM-made decompositions scored better than older techniques on several quality measures but still did not match the splits experts aimed for. So the tool should draft and explain, and a person decides.
