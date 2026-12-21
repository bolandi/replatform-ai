# 0003 Few dependencies, no framework

**What.** The tool uses only JavaParser (parsing), Jackson (JSON) and JUnit 5 (tests). No application framework, no code generation such as Lombok, and a hand-written command-line parser. A new dependency needs a stated reason.

**Why.** A small tool that people run on their own code should be quick to start, easy to read and easy to trust. Five commands do not need a command-line library.

**Considered.** picocli (used in the prototype; more than a five-command tool needs); Spring Boot (slow start, much more than needed).
