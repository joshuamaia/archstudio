package br.com.archstudio.simulation.domain.model;

/** Conditions that can be injected into the virtual model. {@code magnitude} has the meaning described on each one. */
public enum FaultType {
    /** Traffic grows linearly up to magnitude x base during the window and stays there. */
    TRAFFIC_INCREASE(Target.NONE),
    /** Traffic is multiplied by magnitude only during the window. */
    TRAFFIC_SPIKE(Target.NONE),
    /** The component stops answering. Covers services, databases, gateways, brokers and identity providers. */
    COMPONENT_DOWN(Target.COMPONENT),
    /** Latency is multiplied by magnitude. */
    LATENCY_INCREASE(Target.COMPONENT),
    /** Fraction (0-1) of the CPU, and therefore of the capacity, taken by something else. */
    CPU_SATURATION(Target.COMPONENT),
    /** Fraction (0-1) of memory consumed. Capacity falls progressively; from 0.9 the component crashes at the end. */
    MEMORY_SATURATION(Target.COMPONENT),
    /** Magnitude = messages added at once to the backlog of a broker. */
    MESSAGE_ACCUMULATION(Target.COMPONENT),
    /** All consumers of the broker, or the selected consumer, stop. */
    CONSUMER_LOSS(Target.COMPONENT),
    /** Magnitude = replicas lost. */
    REPLICA_LOSS(Target.COMPONENT),
    /** Magnitude = replicas added. Permanent. */
    SCALE_OUT(Target.COMPONENT),
    /** The cache stops: every read goes to the data store. */
    CACHE_DOWN(Target.COMPONENT),
    /** Circuit breakers of the calls that reach the component are forced open. */
    CIRCUIT_OPEN(Target.COMPONENT),
    /** Ends every active fault of the component. */
    RECOVER(Target.COMPONENT),
    /** Calls through one connection never get an answer. */
    CONNECTION_TIMEOUT(Target.CONNECTION),
    /** A component, a connection or everything inside a zone or region is cut off from the rest. */
    NETWORK_PARTITION(Target.ANY),
    /** Every instance placed in the zone stops. */
    ZONE_DOWN(Target.LOCATION),
    /** Every instance placed in the region stops. */
    REGION_DOWN(Target.LOCATION),
    /** Fraction (0-1) of the messages that a consumer cannot process, however many times it tries. */
    PROCESSING_FAILURE(Target.COMPONENT);

    /** What a fault must point at. */
    public enum Target { NONE, COMPONENT, CONNECTION, LOCATION, ANY }

    private final Target target;

    FaultType(Target target) {
        this.target = target;
    }

    public Target target() {
        return target;
    }

    public boolean needsComponent() {
        return target == Target.COMPONENT;
    }
}
