# Development

## Tools

Java 25, Node.js 24 and Docker. Maven comes with the wrapper.

```bash
docker compose -f docker-compose.dev.yml up -d      # PostgreSQL on 127.0.0.1:5433
cd backend  && ./mvnw spring-boot:run               # http://localhost:8080
cd frontend && npm ci && npm start                  # http://localhost:4200
```

On Windows without Git Bash use `mvnw.cmd`.

## Tests

| What | Command | Needs |
|---|---|---|
| Backend: unit and architecture | `./mvnw test` | |
| Backend: everything, with the coverage gate | `./mvnw verify` | Docker |
| Real model | `./mvnw verify -Pollama -Dit.test=OllamaLiveIT` | Ollama with `qwen3:8b` |
| Frontend: unit | `npm test`, `npm run test:coverage` | |
| Frontend: lint and format | `npm run lint`, `npm run format:check` | |
| Browser and accessibility | `sh scripts/e2e.sh` | `docker compose up -d` |
| Java format | `node scripts/check-java-format.mjs` | |
| Images | `sh scripts/scan-images.sh` | images built |

`scripts/e2e.sh` runs the browser in a container, as in CI. Names after it choose the suites, so that independent ones can run at the same time: `sh scripts/e2e.sh evolution`. `npm run e2e` runs it on the host after `npx playwright install chromium`. Each test creates its own project and deletes it.

If the build fails with "error reading" inside `target`, an editor is compiling the same folder. Close it, or build a copy of `backend`.

The build fails below 80% of lines in domain rules and use cases.

## Continuous integration

[ci.yml](../.github/workflows/ci.yml) runs all of the above except the real model, plus the npm audit and CodeQL. It uses no secret and no paid service. CodeQL is free only for public repositories, so the job is skipped in private ones.

## Docker on Windows, for free

| Option | Conditions |
|---|---|
| Docker Desktop | Free for personal use, education, non-commercial open source, and companies with fewer than 250 employees **and** less than US$ 10 million in annual revenue. Others need a paid subscription |
| Docker Engine inside WSL2 | Open source (Apache-2.0), no such conditions |

For the second: `wsl --install -d Ubuntu`, then follow [the Ubuntu instructions of Docker Engine](https://docs.docker.com/engine/install/ubuntu/) inside it and run `docker compose` from there. `localhost:8090` opens in the Windows browser. This project was tested with Docker Desktop only.

## Antivirus or company proxy that inspects TLS

Downloads inside `docker build` fail with certificate errors. Export the root certificate and build again:

```powershell
powershell -File scripts/export-tls-inspection-ca.ps1 -Name "Norton"
```

The certificate stays in `infrastructure/docker/certs`, ignored by git, and is trusted only during the build. For Maven on the host:

```bash
export MAVEN_OPTS="-Djavax.net.ssl.trustStoreType=Windows-ROOT -Djavax.net.ssl.trustStore=NUL"
```

## Add a rule

1. Write it in the class of its category in `analysis/domain/rule`, with the next `AR` number.
2. Add its texts to `rules_en.yaml` and `rules_pt.yaml`. A test fails if one is missing.
3. Test one model that breaks it and one that does not.
4. Update the reference: `node scripts/generate-reference.mjs`.

Component types, templates and demonstrations are only data: `components.yaml`, `templates.yaml`, `antipatterns.yaml` and `scenarios.yaml`. A demonstration also has decisions, triggers, versions and simulations, and is created through the same use cases as any project.

## Add a mechanism or a trigger

- **Mechanism:** a value of `ResiliencePattern` with its properties, the rule in `SimulationEngine`, its criterion in `BlastRadiusCalculator.acted`, and the texts in both dictionaries.
- **Trigger:** a value of `ReviewTrigger.Type`, its evaluation in `TriggerEvaluator`, and the texts. Then describe both in [resilience](resilience/README.md) or [governance](governance/README.md).

## Generated files

| Files | Command |
|---|---|
| `docs/analysis-rules/rules.md`, `docs/catalog.md`, `docs/api.md` | `node scripts/generate-reference.mjs` |
| `docs/screenshots` | `node scripts/screenshots.mjs` |
