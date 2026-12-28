# 0004. Spring AI

**Status:** accepted · 2026-12-28

## Context

The backend needs streaming, options of the model and JSON output from Ollama.

## Alternatives

- **Direct HTTP client.** Few dependencies. Streaming and response formats would be our code to maintain.
- **LangChain4j.** Equally capable. Another configuration style next to Spring.

## Decision

Spring AI, only the Ollama module and only inside one adapter. An ArchUnit test prevents its use anywhere else.

## Consequences

Good:

- Changing the library touches one package
- No agents, tools or vector stores in the build

Bad:

- Cancelling needs its own HTTP client per answer, because the library does not close the connection
