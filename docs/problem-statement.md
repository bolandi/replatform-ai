# Problem statement

## As given by the Innovation Lab (Nov 30, 2026)

> Mid-market companies run their core business on large software systems written 10 to 20 years ago. The systems work, but every change is slow and risky, and hiring engineers to maintain them is getting harder. Cloud migration quotes run hundreds of thousands of dollars over 12 to 18 months.
>
> Your team would build a simple tool for mid-market engineering teams. The tool reads a company's existing codebase and produces a map of how its parts connect, drafts a step-by-step plan to move parts of it to modern services, and generates tests that prove each moved part still behaves the same way.

## In one sentence

A team that owns an old Java app cannot safely change or split it, because nobody knows everything a part touches and nothing proves the behavior stayed the same after a change.

## Who has it

- **User:** an engineer or tech lead on a team of 5 to 30 people who owns a Java app that is 10 or more years old.
- **Buyer:** the head of engineering or CTO at a mid-market company (roughly 100 to 2,000 employees) who has to make that app cheaper to run and easier to change.

## What it costs them today

- Weeks of reading code before any change, done by the few people who still understand the app.
- Fear of breaking things, so changes are batched, slow and expensive to test.
- Consultancy quotes for full migrations that are out of reach, or that go over budget.

## Scope for the first version

- Java apps built with Maven or Gradle (Spring, Java EE), databases through JPA, JDBC or MyBatis.
- One module at a time: map, pick, lock, prove.
- Runs on the engineer's machine; AI steps are optional so code can stay private.

Not in scope yet: other languages, moving code automatically, cloud deployment, data migration.

## Assumptions to test

1. Teams would rather pull out one module at a time than rewrite or migrate the whole app.
2. The slowest, riskiest part is finding what a module touches and proving nothing changed, not writing the new service.
3. A free or low-cost local tool is enough to get a team to try it; the big tools are too heavy for them.
4. Teams will run a tool on their code if nothing leaves their machine.
