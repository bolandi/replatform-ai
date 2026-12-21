# 0001 Java 21 and Maven, one module

**What.** The tool is built with Java 21 and Maven, as a single Maven module that produces `replatform.jar`.

**Why.** Java 21 is a long-term-support release and needs nothing newer for what we plan. Maven is what most of the apps we target use, so their teams already know it. One module keeps the build simple until there is a reason to split.

**Note.** This is the Java that runs the tool. The apps it reads can be older: their source is parsed, not compiled.

**Considered.** Gradle (fine, but less common in the target apps); several modules (no benefit yet).
