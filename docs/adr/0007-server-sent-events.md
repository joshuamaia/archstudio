# 0007. Server-sent events

**Status:** accepted · 2026-12-28

## Context

Simulations and answers appear while they are produced, and the person must be able to cancel.

## Alternatives

- **WebSocket.** Two directions, which are not needed. Another protocol for proxy, security and tests.
- **Polling.** Simple. Delay, repeated requests and temporary state on the server.

## Decision

Server-sent events in the response of a POST, read with `fetch`. Closing the connection cancels the work. A comment every 2 seconds lets the server notice that the browser left.

## Consequences

Good:

- Ordinary HTTP, with the same errors and limits
- The scenario travels in the body, not in the address

Bad:

- `EventSource` of the browser cannot be used, so there is a small parser
- A lost connection does not resume: the run is started again
