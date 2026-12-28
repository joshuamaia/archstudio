# 0010. Optional AI

**Status:** accepted · 2026-12-28

## Context

Many computers cannot run a language model comfortably, and some people do not want one.

## Alternatives

- **Required AI.** Simpler pages. It would exclude weaker computers and make the start depend on a 5 GB download.
- **No AI.** Less code. It would lose explanations and drafts, which are useful.

## Decision

Off by default. The status is always visible, nothing is downloaded automatically, and no other feature depends on it.

## Consequences

Good:

- The three main containers use about 435 MB when idle
- CI runs without a model, against an HTTP server that follows the contract of Ollama

Bad:

- Two situations to test in several pages
- A person may not notice that the advisor exists
