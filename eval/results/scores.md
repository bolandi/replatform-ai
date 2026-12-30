# Link scores

The links each tool found, compared with the answer keys in [eval/truth/](../truth/).
Written by `eval/score.py`; every missed and extra link is in `<tool>/<app>/score.txt`.

| App | Tool | Precision | Recall | F1 | Correct | Missed | Extra |
|---|---|---|---|---|---|---|---|
| jpetstore-6 | jdeps 21.0.6 | 1.000 | 1.000 | 1.000 | 50 | 0 | 0 |
| jpetstore-6 | replatform 0.1.0-SNAPSHOT | 1.000 | 1.000 | 1.000 | 50 | 0 | 0 |
| spring-petclinic | jdeps 21.0.6 | 0.975 | 0.975 | 0.975 | 39 | 1 | 1 |
| spring-petclinic | replatform 0.1.0-SNAPSHOT | 1.000 | 1.000 | 1.000 | 40 | 0 | 0 |

- **Precision:** of the links a tool found, the share that are in the answer key.
- **Recall:** of the links in the answer key, the share the tool found.
- **F1:** the harmonic mean of precision and recall.
