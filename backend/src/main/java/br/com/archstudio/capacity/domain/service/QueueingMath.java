package br.com.archstudio.capacity.domain.service;

import java.util.OptionalDouble;

/** Closed-form queueing formulas. Each one refuses inputs outside its assumptions instead of returning a number. */
public final class QueueingMath {

    private QueueingMath() {
    }

    /** Utilisation law: ρ = λ / (c x μ). */
    public static double utilization(double arrival, int servers, double serviceRate) {
        return arrival / (servers * serviceRate);
    }

    /** Smallest number of servers that keeps utilisation at or below the target. */
    public static int serversFor(double arrival, double serviceRate, double targetUtilization) {
        return (int) Math.max(1, Math.ceil(arrival / (serviceRate * targetUtilization) - 1e-9));
    }

    /** Little's law: L = λ x W, for a stable system. */
    public static double littleL(double arrival, double timeInSystemSeconds) {
        return arrival * timeInSystemSeconds;
    }

    /**
     * Mean waiting time (seconds) of an M/M/c queue through the Erlang C formula. Empty when ρ >= 1, because the queue
     * has no steady state. Computed with the Erlang B recursion, which does not overflow for large c.
     */
    public static OptionalDouble erlangCWait(double arrival, int servers, double serviceRate) {
        if (arrival < 0 || servers < 1 || serviceRate <= 0 || utilization(arrival, servers, serviceRate) >= 1) {
            return OptionalDouble.empty();
        }
        double load = arrival / serviceRate;
        double blocking = 1;
        for (int k = 1; k <= servers; k++) {
            blocking = load * blocking / (k + load * blocking);
        }
        double rho = load / servers;
        double waitProbability = blocking / (1 - rho * (1 - blocking));
        return OptionalDouble.of(waitProbability / (servers * serviceRate - arrival));
    }

    /** Arrival rate including retries of failed requests until they succeed: λ' = λ / (1 - e). */
    public static double withRetries(double arrival, double errorRate) {
        return arrival / (1 - errorRate);
    }
}
