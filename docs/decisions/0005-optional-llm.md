# 0005 LLM steps are optional

**What.** Only `pick` and `lock` may use a language model, and both also work without one (`--no-ai`). The model is reached through one package, `llm`. The API key comes from `ANTHROPIC_API_KEY`; a local model can be used instead. Tests never call a real model.

**Why.** Some companies will not send source code outside. Results must also be repeatable, so the parts that need exact answers (scanning, comparing) do not depend on a model whose answers vary.

**Considered.** LLM for every step (answers vary between runs, cost, privacy); no LLM at all (loses the main comparison in the evaluation plan).
