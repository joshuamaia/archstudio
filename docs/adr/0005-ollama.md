# 0005. Ollama

**Status:** accepted · 2026-12-28

## Context

The advisor must be free, local and work without an account.

## Alternatives

- **llama.cpp directly.** Fewer layers. The person would manage files, flags and builds for each GPU.
- **External API.** Better answers. It costs money and sends the architecture to a third party.

## Decision

Ollama, preferably native, or in an optional Compose file. The address comes only from the server configuration.

## Consequences

Good:

- Models are installed and removed with one command
- It uses the GPU when there is one and the processor when there is not

Bad:

- It has no login, so its port must stay closed
- The person installs one more program
