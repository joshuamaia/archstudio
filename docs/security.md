# Security

ArchStudio is made for **one person on one computer**. There is no login. Whoever can open the address can read, change and delete everything.

## What protects the local installation

| Risk | Protection |
|---|---|
| Access from the network | The only published port is bound to 127.0.0.1. PostgreSQL is on an internal network and Ollama is not published |
| Another site in the same browser calling the API | `Host` and `Origin` are checked on every request. This also stops DNS rebinding |
| Script injection | Angular escaping, a content security policy without inline scripts, sanitised Markdown and SVG shown only as an image |
| SQL injection | Bound parameters everywhere |
| Server-side request forgery | The only outgoing address is Ollama's, and it comes from the server configuration |
| Oversized input | 2 MB per request, 300 components, 1000 connections, limits on text, history and concurrent tasks |
| Formulas in exported CSV | Cells that a spreadsheet would execute are neutralised |
| Malicious import | JSON Schema, then the same validation as the designer. YAML and XML are not accepted |
| Secrets in diagrams | Properties are a closed list. Names such as `password` or `token` are refused |
| Escape from a container | Non-root users for nginx and Java, read-only file systems, no Linux capabilities, no privilege escalation, limits for memory and CPU |
| Leaks in errors and logs | Errors have a code and a correlation ID, never a stack trace. Diagrams and conversations are not logged |

Descriptions are free text, so nothing stops a person from typing a password there. Do not.

The default database password is public. It only matters inside the internal network, but change `DB_PASSWORD` in `.env` before the first start. Afterwards the volume keeps the first password.

## Before publishing it or sharing it

Changing the port binding is not enough. You would need at least:

- authentication, sessions and an owner for each project;
- HTTPS, and allowed hosts and origins for the new address;
- limits per person, not only per process;
- `/actuator` and `/swagger-ui` closed;
- your own database password, backups and an update routine;
- a review of what the advisor stores.

## Checks

- `npm audit` on what reaches the browser: no known vulnerability on 2026-12-29. Development tools have open advisories: `@angular/build` brings `css-what` and `domutils`, used to inline critical CSS from our own pages, a step that is turned off here. The fix requires Angular 22.
- Trivy on both images: no high or critical vulnerability with a fix available on 2026-12-29.

```bash
sh scripts/scan-images.sh
```

New vulnerabilities appear every week. Rebuild with `docker compose build --pull` to get fixed base images.
