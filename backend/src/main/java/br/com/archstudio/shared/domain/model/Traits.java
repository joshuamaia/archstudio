package br.com.archstudio.shared.domain.model;

import java.util.Set;

/** Behavioural classification of component types. It keeps rules and engines free of scattered type lists. */
public final class Traits {

    private static final Set<String> CLIENTS = Set.of("WEB_APPLICATION", "MOBILE_APPLICATION", "DESKTOP_APPLICATION");
    private static final Set<String> SERVICES = Set.of("MONOLITH", "MODULAR_MONOLITH", "MICROSERVICE", "BFF",
            "SERVERLESS_FUNCTION", "BATCH_PROCESSOR", "WORKER", "LEGACY_SYSTEM", "MESSAGE_CONSUMER", "AI_AGENT",
            "EMBEDDING_SERVICE", "MODEL_GATEWAY", "RAG_PIPELINE", "CONTAINER", "KUBERNETES_POD", "VIRTUAL_MACHINE");
    private static final Set<String> EDGES = Set.of("API_GATEWAY", "LOAD_BALANCER", "REVERSE_PROXY", "INGRESS_CONTROLLER",
            "WEB_APPLICATION_FIREWALL", "CDN");
    private static final Set<String> BROKERS = Set.of("APACHE_KAFKA", "RABBITMQ", "GOOGLE_PUBSUB", "AZURE_SERVICE_BUS",
            "AMAZON_SQS", "AMAZON_SNS", "ACTIVEMQ", "EVENT_BUS");
    private static final Set<String> QUEUES = Set.of("RABBITMQ", "AZURE_SERVICE_BUS", "AMAZON_SQS", "ACTIVEMQ",
            "APACHE_KAFKA", "GOOGLE_PUBSUB");
    private static final Set<String> CACHES = Set.of("REDIS");
    private static final Set<String> IDENTITY = Set.of("KEYCLOAK", "IDENTITY_PROVIDER", "OAUTH2_AUTHORIZATION_SERVER");
    private static final Set<String> INTERNET_GUARDS = Set.of("WEB_APPLICATION_FIREWALL", "FIREWALL", "API_GATEWAY", "VPN");
    private static final Set<String> MANAGED = Set.of("SERVERLESS_FUNCTION", "CDN", "DNS", "AMAZON_SQS", "AMAZON_SNS",
            "GOOGLE_PUBSUB", "AZURE_SERVICE_BUS", "DYNAMODB", "OBJECT_STORAGE", "EXTERNAL_API");

    private Traits() {
    }

    public static boolean isClient(ComponentNode c) {
        return CLIENTS.contains(c.type());
    }

    public static boolean isService(ComponentNode c) {
        return SERVICES.contains(c.type());
    }

    public static boolean isEdge(ComponentNode c) {
        return EDGES.contains(c.type());
    }

    public static boolean isBroker(ComponentNode c) {
        return BROKERS.contains(c.type());
    }

    public static boolean isQueue(ComponentNode c) {
        return QUEUES.contains(c.type());
    }

    public static boolean isDeadLetter(ComponentNode c) {
        return c.isType("DEAD_LETTER_QUEUE");
    }

    public static boolean isCache(ComponentNode c) {
        return CACHES.contains(c.type());
    }

    public static boolean isDataStore(ComponentNode c) {
        return c.category() == ComponentCategory.DATA && !isCache(c);
    }

    public static boolean isExternal(ComponentNode c) {
        return c.isType("EXTERNAL_API") || c.flag("external").orElse(false);
    }

    public static boolean isIdentity(ComponentNode c) {
        return IDENTITY.contains(c.type());
    }

    public static boolean isInternetGuard(ComponentNode c) {
        return INTERNET_GUARDS.contains(c.type());
    }

    /** Provider-operated types whose redundancy is not controlled through a replica count. */
    public static boolean isManaged(ComponentNode c) {
        return MANAGED.contains(c.type()) || c.flag("managed").orElse(false);
    }

    public static boolean isObservability(ComponentNode c) {
        return c.category() == ComponentCategory.OBSERVABILITY;
    }

    /** Components that take part in the request path (cross-cutting tooling is excluded). */
    public static boolean isRuntime(ComponentNode c) {
        return !isObservability(c) && !c.isType("CERTIFICATE_AUTHORITY", "SECRETS_MANAGER", "DNS", "KUBERNETES_CLUSTER",
                "SERVICE_MESH");
    }
}
