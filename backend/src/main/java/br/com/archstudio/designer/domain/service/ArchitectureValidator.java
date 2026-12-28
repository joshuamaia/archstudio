package br.com.archstudio.designer.domain.service;

import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentCategory;
import br.com.archstudio.shared.domain.model.ComponentGroup;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.ConnectionEdge;
import br.com.archstudio.shared.domain.model.Protocol;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Structural rules a model must satisfy before it can be stored or imported. */
public final class ArchitectureValidator {

    private static final int MAX_PROPERTIES = 60;
    private static final int MAX_TEXT = 4000;
    private static final double MAX_COORDINATE = 1_000_000;
    private static final Pattern KEY = Pattern.compile("[a-zA-Z][a-zA-Z0-9_]{0,59}");
    private static final Pattern SECRET_KEY =
            Pattern.compile("(?i).*(password|passwd|senha|secret|token|private_?key|credential|connection_?string).*");
    private static final Set<String> JDBC_TARGETS = Set.of("POSTGRESQL", "MYSQL", "ORACLE", "SQL_SERVER", "DATA_WAREHOUSE");
    private static final Set<Protocol> REQUEST_PROTOCOLS =
            Set.of(Protocol.HTTP, Protocol.REST, Protocol.SOAP, Protocol.GRPC, Protocol.WEBSOCKET, Protocol.SSE);

    private final int maxComponents;
    private final int maxConnections;

    public ArchitectureValidator(int maxComponents, int maxConnections) {
        this.maxComponents = maxComponents;
        this.maxConnections = maxConnections;
    }

    /** @param knownTypes identifiers of the component types that exist in the catalogue */
    public void validate(ArchitectureModel model, Set<String> knownTypes) {
        if (model.components().size() > maxComponents || model.connections().size() > maxConnections) {
            throw DomainException.invalid("model-too-large", "The architecture is limited to %d components and %d connections"
                    .formatted(maxComponents, maxConnections));
        }
        Set<UUID> groups = new HashSet<>();
        for (ComponentGroup g : model.groups()) {
            require(g.id() != null && groups.add(g.id()), "duplicate-id", "Group identifiers must be unique");
            require(isCoordinate(g.x()) && isCoordinate(g.y()) && isCoordinate(g.width()) && isCoordinate(g.height())
                    && g.width() > 0 && g.height() > 0, "invalid-position", "Group bounds are invalid");
            require(g.name() != null && g.name().length() <= 120, "invalid-name", "Group name is invalid");
            require(g.color() == null || g.color().matches("[a-z0-9-]{1,30}"), "invalid-color", "Group color is invalid");
        }
        Map<UUID, ComponentNode> nodes = new HashMap<>();
        for (ComponentNode c : model.components()) {
            require(c.id() != null && nodes.put(c.id(), c) == null, "duplicate-id", "Component identifiers must be unique");
            require(c.name() != null && !c.name().isBlank() && c.name().length() <= 120, "invalid-name",
                    "Component names must have between 1 and 120 characters");
            require(knownTypes.contains(c.type()), "unknown-component-type", "Unknown component type: " + c.type());
            require(isCoordinate(c.x()) && isCoordinate(c.y()), "invalid-position", "Component position is invalid");
            require(c.groupId() == null || groups.contains(c.groupId()), "unknown-group",
                    "Component %s references a group that does not exist".formatted(c.name()));
            require(c.description().length() <= MAX_TEXT, "text-too-long", "Component description is too long");
            validateProperties(c.properties());
        }
        Set<UUID> edgeIds = new HashSet<>();
        Set<String> pairs = new HashSet<>();
        for (ConnectionEdge e : model.connections()) {
            require(e.id() != null && edgeIds.add(e.id()), "duplicate-id", "Connection identifiers must be unique");
            ComponentNode source = nodes.get(e.sourceId());
            ComponentNode target = nodes.get(e.targetId());
            require(source != null && target != null, "broken-connection",
                    "A connection references a component that does not exist");
            require(e.protocol() != null, "protocol-required", "The connection protocol is required");
            require(e.label().length() <= 120, "text-too-long", "Connection label is too long");
            incompatibility(source, target, e.protocol()).ifPresent(code -> {
                throw DomainException.invalid(code, "Invalid connection %s from %s to %s"
                        .formatted(e.protocol(), source.name(), target.name()));
            });
            require(pairs.add(e.sourceId() + ">" + e.targetId() + e.protocol()), "duplicate-connection",
                    "There is already a %s connection from %s to %s".formatted(e.protocol(), source.name(), target.name()));
            validateProperties(e.properties());
        }
    }

    /** Reason why the protocol cannot link the two components, or empty when it is acceptable. */
    public static Optional<String> incompatibility(ComponentNode source, ComponentNode target, Protocol protocol) {
        if (source.id().equals(target.id())) {
            return Optional.of("self-connection");
        }
        if (source.category() == ComponentCategory.CUSTOM || target.category() == ComponentCategory.CUSTOM) {
            return Optional.empty();
        }
        if (protocol == Protocol.JDBC && !JDBC_TARGETS.contains(target.type())) {
            return Optional.of("jdbc-needs-relational-target");
        }
        if ((protocol == Protocol.EVENT || protocol == Protocol.MESSAGING)
                && source.category() != ComponentCategory.MESSAGING && target.category() != ComponentCategory.MESSAGING) {
            return Optional.of("messaging-needs-broker");
        }
        if (protocol == Protocol.REPLICATION
                && (source.category() != ComponentCategory.DATA || target.category() != ComponentCategory.DATA)) {
            return Optional.of("replication-needs-data-stores");
        }
        if (REQUEST_PROTOCOLS.contains(protocol) && source.category() == ComponentCategory.DATA) {
            return Optional.of("data-store-cannot-call");
        }
        return Optional.empty();
    }

    private static void validateProperties(Map<String, Object> properties) {
        require(properties.size() <= MAX_PROPERTIES, "too-many-properties", "Too many properties");
        properties.forEach((key, value) -> {
            require(KEY.matcher(key).matches(), "invalid-property", "Invalid property name");
            require(!SECRET_KEY.matcher(key).matches(), "secret-not-allowed",
                    "Credentials of modelled systems must not be stored: " + key);
            require(value == null || value instanceof Number || value instanceof Boolean
                    || value instanceof String s && s.length() <= MAX_TEXT, "invalid-property",
                    "Property %s must be a text, number or boolean".formatted(key));
            require(!(value instanceof Number n) || Double.isFinite(n.doubleValue()) && n.doubleValue() >= 0,
                    "invalid-property", "Property %s must not be negative".formatted(key));
        });
    }

    private static boolean isCoordinate(double value) {
        return Double.isFinite(value) && Math.abs(value) <= MAX_COORDINATE;
    }

    private static void require(boolean condition, String code, String message) {
        if (!condition) {
            throw DomainException.invalid(code, message);
        }
    }
}
