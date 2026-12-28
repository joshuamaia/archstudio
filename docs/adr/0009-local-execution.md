# 0009. Local execution

**Status:** accepted · 2026-12-28

## Context

Architectures are sensitive. The project must be free for whoever uses it.

## Alternatives

- **Hosted service.** Collaboration and nothing to install. Costs, accounts and responsibility for data of others.
- **Desktop application.** No Docker. Three installers to sign and maintain.

## Decision

Docker Compose on the computer of the person, on 127.0.0.1, without login. Import and export are the way to share.

## Consequences

Good:

- Works without internet after the first build
- No account, telemetry or cost

Bad:

- No collaboration in real time
- Not safe to publish as it is: see [security](../security.md)
- The person makes the backups
