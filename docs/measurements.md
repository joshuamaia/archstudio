# Measurements

Measured on 2026-12-29 with the containers of `docker-compose.yml`. They describe one computer, not a promise.

**Computer:** laptop with Intel Core i9 (32 threads), 32 GB of memory, NVIDIA RTX 4070 Laptop with 8 GB, Windows 11, Docker 29.10 with a virtual machine of 16.6 GB.

## Memory and processor

| Container | Idle | After the requests below | Limit |
|---|---|---|---|
| backend | 330 MB | 1050 MB | 1280 MB |
| postgres | 129 MB | 150 MB | 512 MB |
| frontend | 9 MB | 11 MB | 128 MB |
| **Total** | **468 MB** | **1.2 GB** | **1.9 GB** |

Idle processor use was below 0.2% in each container.

The backend grows because Java keeps the memory it has obtained: the heap is limited to 768 MB (`-Xmx768m`), plus classes, threads and buffers. To run on a smaller computer, lower `-Xmx` in `backend/Dockerfile` and `mem_limit` in `docker-compose.yml` together. 512 MB of heap was not tested.

## Startup

| | Time |
|---|---|
| Backend process, with an existing database | 8.0 s, one start (5 s on 2026-12-28) |
| `docker compose up -d --wait` until everything is healthy, 3 times on 2026-12-28 | 10.3 s |

## Response times

Measured from the host, through nginx, one request at a time, after one warm-up call. Milliseconds.

| Operation | Samples | Median | p95 | Max |
|---|---|---|---|---|
| Load diagram, 20 components | 100 | 14.8 | 22.4 | 47.1 |
| Analysis and score, 20 components | 60 | 28.0 | 41.2 | 43.6 |
| Capacity, 20 components | 100 | 13.8 | 25.6 | 56.4 |
| Simulation of 60 s, 20 components | 30 | 53.9 | 81.8 | 87.1 |
| Dependencies and indicators, 20 components | 60 | 11.9 | 21.6 | 31.3 |
| Comparison of two designs, 20 components | 20 | 34.6 | 44.9 | 45.3 |
| Evaluation of 20 decisions, 20 components | 30 | 22.1 | 26.8 | 28.2 |
| Traceability matrix, 20 decisions, 20 components | 60 | 16.7 | 22.0 | 34.0 |
| Simulation of 1800 s, 20 components | 5 | 343.8 | 356.9 | 356.9 |
| Load diagram, 300 components and 580 connections | 100 | 24.0 | 31.0 | 57.7 |
| Analysis and score, 300 components and 580 connections | 60 | 223.0 | 251.9 | 262.6 |
| Capacity, 300 components and 580 connections | 100 | 18.8 | 28.7 | 49.4 |
| Simulation of 60 s, 300 components and 580 connections | 30 | 331.6 | 388.3 | 485.8 |
| Dependencies and indicators, 300 components and 580 connections | 60 | 97.3 | 119.0 | 132.4 |
| Comparison of two designs, 300 components and 580 connections | 20 | 307.2 | 339.2 | 374.2 |
| Evaluation of 20 decisions, 300 components and 580 connections | 30 | 48.5 | 54.0 | 64.6 |
| Traceability matrix, 20 decisions, 300 components and 580 connections | 60 | 45.4 | 52.1 | 53.6 |
| Simulation of 1800 s, 300 components and 580 connections | 5 | 1162.7 | 1166.8 | 1166.8 |

300 components is the limit of a diagram. With 5 samples, p95 is the maximum. This is not a load test: ArchStudio has one user.

### Did the new modules make it slower?

The day before, analysis and simulation with 300 components took 147 and 208 ms. To find out why, the previous commit and the current code ran at the same time on the same computer, with alternating requests and 40 samples each:

| 300 components, median | Previous commit | Current code |
|---|---|---|
| Load diagram | 26.7 ms | 21.9 ms |
| Analysis and score | 263.9 ms | 210.9 ms |
| Simulation of 60 s | 300.7 ms | 312.8 ms |

Both are slower than the day before, so the difference comes from the state of the computer and not from the code. Compare numbers only within the same run.

## Local AI

Measured on 2026-12-28.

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
| archstudio-backend | 465 MB |
| archstudio-frontend | 135 MB |
| postgres:18-alpine | 433 MB |

## Repeat it

```bash
docker compose up -d --wait
node scripts/measure.mjs
```
