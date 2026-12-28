package br.com.archstudio.simulation.domain.model;

/** Conditions that can be injected into the virtual model. {@code magnitude} has the meaning described on each one. */
public enum FaultType {
    /** Traffic grows linearly up to magnitude x base during the window and stays there. */
    TRAFFIC_INCREASE(false),
    /** Traffic is multiplied by magnitude only during the window. */
    TRAFFIC_SPIKE(false),
    /** The component stops answering. Covers services, databases, gateways and load balancers. */
    COMPONENT_DOWN(true),
    /** Latency is multiplied by magnitude. */
    LATENCY_INCREASE(true),
    /** Fraction (0-1) of the CPU, and therefore of the capacity, taken by something else. */
    CPU_SATURATION(true),
    /** Fraction (0-1) of memory consumed. Capacity falls progressively; from 0.9 the component crashes at the end. */
    MEMORY_SATURATION(true),
    /** Magnitude = messages added at once to the backlog of a broker. */
    MESSAGE_ACCUMULATION(true),
    /** All consumers of the broker, or the selected consumer, stop. */
    CONSUMER_LOSS(true),
    /** Magnitude = replicas lost. */
    REPLICA_LOSS(true),
    /** Magnitude = replicas added. Permanent. */
    SCALE_OUT(true),
    /** The cache stops: every read goes to the data store. */
    CACHE_DOWN(true),
    /** Circuit breakers of the calls that reach the component are forced open. */
    CIRCUIT_OPEN(true),
    /** Ends every active fault of the component. */
    RECOVER(true);

    private final boolean needsComponent;

    FaultType(boolean needsComponent) {
        this.needsComponent = needsComponent;
    }

    public boolean needsComponent() {
        return needsComponent;
    }
}
