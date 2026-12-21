# 0002 JavaParser for parsing only; our own name resolution

**What.** JavaParser turns source files into syntax trees. Working out which class a name refers to is done by our own code, from the app's own types, imports and packages.

**Why.** Old apps often do not build on a developer's machine, and their libraries may be missing. Our resolver works without them, is easier to follow, and reports every name it cannot place instead of guessing. In the earlier prototype, scanning JPetStore without any library jars found the same 97 links as with them, so the app's own source carries what we need.

**Considered.** JavaParser's symbol solver; reading compiled classes instead of source, as jdeps does (needs a working build, and loses information such as how often a call is made). jdeps remains a baseline we compare against.
