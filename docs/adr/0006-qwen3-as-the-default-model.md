# 0006. Qwen3 as the default model

**Status:** accepted · 2026-12-28

## Context

The model must follow instructions in Portuguese and English, produce JSON and fit in 8 GB of video memory.

## Alternatives

- **Smaller model as default (qwen3:4b).** Runs on more computers. Weaker reasoning over a whole diagram.
- **Larger model as default (qwen3:14b).** Better answers. It does not fit in 8 GB with this context.

## Decision

`qwen3:8b` with Q4_K_M quantisation, a context of 8192 tokens and thinking turned off. The other sizes can be chosen in Settings.

## Consequences

Good:

- Apache-2.0 licence
- 42 tokens per second on the test computer, entirely on the GPU

Bad:

- Mistakes happen, so the page says so and code checks the references
- No comparison with other families of models was made for this project
