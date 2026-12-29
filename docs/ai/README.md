# Local AI

The advisor is optional and off by default. Everything else in ArchStudio works without it. It uses [Ollama](https://ollama.com), which runs open models on your computer. Nothing is sent to an external service.

## Turn it on

### 1. Get Ollama and a model

Native installation is the simplest way to use the GPU:

| System | Install |
|---|---|
| Windows | `winget install Ollama.Ollama`, or the installer from ollama.com |
| macOS | `brew install ollama`, or the application from ollama.com |
| Linux | `curl -fsSL https://ollama.com/install.sh \| sh` |

```bash
ollama pull qwen3:8b     # 5.2 GB
ollama run qwen3:8b "Hello"
```

ArchStudio never downloads a model. If the chosen one is missing, the page shows the command.

### 2. Tell ArchStudio

In `.env`:

```
ARCHSTUDIO_AI_ENABLED=true
```

```bash
docker compose up -d
```

**Settings** shows whether the model is ready, lets you change it among the installed ones and has a test button.

### Or run Ollama in Docker

```bash
docker compose -f docker-compose.yml -f docker-compose.ai.yml up -d
docker compose -f docker-compose.yml -f docker-compose.ai.yml exec ollama ollama pull qwen3:8b
```

Add `-f docker-compose.gpu.yml` for an NVIDIA GPU. The model stays in the volume `archstudio_ollama-models`; `docker volume rm` frees the space.

### When the container cannot reach a native Ollama

Ollama listens only on 127.0.0.1. Docker Desktop forwards `host.docker.internal` to it. Docker Engine on Linux or inside WSL2 does not, and Ollama has to listen on the address of the Docker bridge:

```bash
OLLAMA_HOST=172.17.0.1 ollama serve      # address shown by: ip addr show docker0
```

Do not use `0.0.0.0` without a firewall rule. Ollama has no login: anybody who reaches port 11434 can use it, delete models and read what it loads. Allow only the Docker network, and never forward this port in the router.

## Which model

`qwen3:8b` is served as 8.2 B parameters with Q4_K_M quantisation (checked with `ollama show`).

| Model | Download | Suggested for |
|---|---|---|
| `qwen3:4b` | about 2.5 GB | No GPU, or 16 GB of memory |
| `qwen3:8b` | 5.2 GB | GPU with 8 GB, or 32 GB of memory and patience |
| `qwen3:14b` | about 9 GB | GPU with 12 GB or more |

Only `qwen3:8b` on a GPU was run for this project. Results are in [measurements](../measurements.md#local-ai).

## Settings

| Variable | Default | Effect |
|---|---|---|
| `ARCHSTUDIO_AI_ENABLED` | `false` | Off means that no request is ever made to Ollama |
| `OLLAMA_URL` | `http://host.docker.internal:11434` | Only here. The page cannot change it |
| `OLLAMA_MODEL` | `qwen3:8b` | Initial model |
| `OLLAMA_NUM_CTX` | `8192` | Context, in tokens. The setting that most affects memory |
| `OLLAMA_TEMPERATURE` | `0.2` | Lower is more repeatable |
| `OLLAMA_NUM_PREDICT` | `2048` | Longest answer, in tokens |
| `OLLAMA_TIMEOUT_SECONDS` | `180` | Limit for one answer, loading included |
| `OLLAMA_KEEP_ALIVE` | `5m` | How long the model stays in memory without use |
| `OLLAMA_MAX_CONCURRENT_REQUESTS` | `1` | Above this, the answer is HTTP 429 |

To use less memory, in this order: smaller model, `OLLAMA_NUM_CTX=4096`, `OLLAMA_KEEP_ALIVE=0`. When the model changes, ArchStudio asks Ollama to unload the previous one.

The first answer after starting Ollama includes loading several gigabytes. On a slow disk it can exceed the timeout; ask again, or raise it.

## What the model receives

The context is assembled by code, not by the model: diagram, findings, scores, latest capacity plan, simulations, decisions, resilience indicators, open alerts and evidence. Each part is labelled: *deterministic* (rules and formulas), *simulation* (an estimate) or *recorded* (written by a person). A question asked from a simulation, comparison or decision focuses on it. Components become short codes such as `[C1]`. When the context is too long, the components least related to the question are left out and the page says so.

Code checks every reference in the answer. Known codes become names; invented ones are marked. This finds invented components, not wrong reasoning.

Answers of `/advisor/decision-draft` must follow a JSON schema and be valid; otherwise the draft is refused. A draft only fills in the form: nothing is saved until the person saves it.

`/advisor/trigger-draft/{decision}` suggests [review triggers](../governance/README.md#triggers) in the same way. Each suggestion goes through the validation of typed triggers, and the invalid ones are discarded and counted. In a run with `qwen3:8b` on 2026-12-29, six suggestions were valid and none was discarded. Being valid does not make a trigger useful: read them.

The AI never creates alerts, changes a status or calculates an indicator.

## Safety

- The model has no tools. It cannot run commands, read files, open addresses or change the diagram.
- Text typed by people goes inside a delimited block, on a single line, without angle brackets, and the instructions say to treat it as data. This reduces prompt injection but does not eliminate it, which is why the point above matters.
- Answers are Markdown reduced to a list of allowed tags: no links, images, scripts or styles.
- Questions and answers are stored in the local database and can be deleted. They are not written to the logs.

## Limitations

A small model makes mistakes with confidence. In the tests for this project it described a call between two services that was no longer in the diagram. Use the findings, scores and simulations as facts and the advisor as an opinion.
