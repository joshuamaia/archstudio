# Measurements

Measured on 2026-12-28 with the containers of `docker-compose.yml`. They describe one computer, not a promise.

**Computer:** laptop with Intel Core i9 (32 threads), 32 GB of memory, NVIDIA RTX 4070 Laptop with 8 GB, Windows 11, Docker 29.10 with a virtual machine of 16.6 GB.

## Memory and processor

| Container | Idle | After the requests below | Limit |
|---|---|---|---|
| backend | 294 MB | 998 MB | 1280 MB |
| postgres | 135 MB | 143 MB | 512 MB |
| frontend | 6 MB | 8 MB | 128 MB |
| **Total** | **435 MB** | **1.15 GB** | **1.9 GB** |

Idle processor use was below 0.2% in each container.

The backend grows because Java keeps the memory it has obtained: the heap is limited to 768 MB (`-Xmx768m`), plus classes, threads and buffers. To run on a smaller computer, lower `-Xmx` in `backend/Dockerfile` and `mem_limit` in `docker-compose.yml` together. 512 MB of heap was not tested.

## Startup

| | Time |
|---|---|
| Backend process, with an existing database | 4.9 to 5.0 s |
| `docker compose up -d --wait` until everything is healthy, 3 times | 10.3 s |

## Response times

Measured from the host, through nginx, one request at a time, after one warm-up call. Milliseconds.

| Operation | Samples | Median | p95 | Max |
|---|---|---|---|---|
| Load diagram, 20 components | 100 | 11.5 | 17.2 | 23.0 |
| Analysis and score, 20 components | 60 | 25.0 | 30.3 | 33.2 |
| Capacity, 20 components | 100 | 16.4 | 20.4 | 21.9 |
| Simulation of 60 s, 20 components | 30 | 37.5 | 47.3 | 51.8 |
| Simulation of 1800 s, 20 components | 5 | 196.8 | 202.0 | 202.0 |
| Load diagram, 300 components and 580 connections | 100 | 15.2 | 18.7 | 24.0 |
| Analysis and score, 300 components and 580 connections | 60 | 147.0 | 164.9 | 186.2 |
| Capacity, 300 components and 580 connections | 100 | 13.5 | 19.6 | 24.3 |
| Simulation of 60 s, 300 components and 580 connections | 30 | 207.5 | 239.7 | 344.6 |
| Simulation of 1800 s, 300 components and 580 connections | 5 | 644.5 | 654.3 | 654.3 |

300 components is the limit of a diagram. With 5 samples, p95 is the maximum. This is not a load test: ArchStudio has one user.

## Local AI

`qwen3:8b` (Q4_K_M), context of 8192 tokens, Ollama 0.40.26 in Docker with the GPU. Ollama reported 100% of the model on the GPU.

| | Result |
|---|---|
| Generation, 4 runs of 300 tokens | 42.2 to 42.6 tokens/s |
| Reading the prompt, 1066 tokens | 2384 to 2579 tokens/s |
| Answers with the example projects | 383 tokens in 13.4 s, 792 tokens in 19.4 s |
| Decision draft in JSON | 510 tokens in 19.4 s |
| Video memory in use, all programs included | 6.4 GB |
| Memory of the Ollama container | 2.8 to 3.5 GB |

The very first answer, with the model read from disk and the GPU still cold, had not finished after 80 seconds, when the test gave up. Later ones started in about 4 seconds or less.

**Not measured:** answers without a GPU, `qwen3:4b`, `qwen3:14b` and a native Ollama.

## Images

| Image | Size on disk |
|---|---|
| archstudio-backend | 464 MB |
| archstudio-frontend | 135 MB |
| postgres:18-alpine | 433 MB |

## Repeat it

```bash
docker compose up -d --wait
node scripts/measure.mjs
```
