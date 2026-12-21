# 0004 Plain, sorted files between steps

**What.** Steps pass work to each other only through files (`map.json`, `candidates.md`, test files, reports). Output is sorted and has no random values, so the same input gives the same file.

**Why.** Each step can be run, checked and compared on its own. Results can be stored next to the evaluation answers and compared with a plain diff. Another tool's output can be put in place of a step, which is how baselines such as jdeps are compared.

**Considered.** One in-memory pipeline (faster, but results cannot be inspected or swapped); a database (more setup than the data needs).
