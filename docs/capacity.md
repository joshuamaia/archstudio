# Capacity planning

All results are estimates from closed formulas. Confirm them with a load test before buying anything.

## Traffic

The entry traffic is the value typed or, without it, the interactive response time law: `X = N ÷ (R + Z)`, with N simultaneous users, processing time R and pause between requests Z. With an error rate `e`, requests repeated until they succeed raise it to `λ ÷ (1 − e)`.

Traffic follows the connections, multiplied by the calls per request of each one. When a service uses a cache and a database, the database receives `1 − hit ratio` of the reads.

## Each component

| Quantity | Formula |
|---|---|
| Utilisation | `ρ = λ ÷ (c × μ)` |
| Recommended instances | `⌈λ ÷ (μ × target utilisation)⌉` |
| Probability of waiting | Erlang C, for an M/M/c queue |
| Mean wait | `Wq = C ÷ (c × μ − λ)` |
| Requests in progress | Little's law, `L = λ × W` |

λ is the arrival rate, μ the capacity of an instance and c the number of instances. The capacity comes from the first of these that exists: a value tried in the plan, the diagram, the parameter of the plan, or `1000 ÷ processing time in ms`, which assumes one request at a time. The page shows which one was used.

When ρ ≥ 1 the queue grows without limit. The page says so instead of showing a waiting time.

## The system

- **First bottleneck:** the component with the highest utilisation.
- **Sustainable limit:** `entry traffic × target ÷ highest utilisation`. It is exact in this model because load is proportional to the entry traffic.
- **Queues:** growth is `received − consumed`; the time until full uses the maximum depth.
- **Network:** `traffic × size`, in megabits per second, and the monthly volume for 30 days.
- **Storage:** sum of `daily data × 30 × (1 + g)^(month − 1)`.

## Assumptions

Random independent arrivals, exponential service times, identical instances and a stable system. Real traffic comes in bursts, so real waits are longer. Keep the target utilisation at 70% or less.
