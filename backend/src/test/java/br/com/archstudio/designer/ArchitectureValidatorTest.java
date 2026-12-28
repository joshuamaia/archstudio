package br.com.archstudio.designer;

import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.designer.domain.service.ArchitectureValidator;
import br.com.archstudio.designer.domain.service.ModelCopier;
import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.support.Models;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArchitectureValidatorTest {

    private static final Set<String> TYPES = Models.LIBRARY.components().stream().map(ComponentTemplate::type)
            .collect(Collectors.toSet());
    private final ArchitectureValidator validator = new ArchitectureValidator(10, 10);

    private void assertRejected(ArchitectureModel model, String code) {
        assertThatThrownBy(() -> validator.validate(model, TYPES))
                .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    @ParameterizedTest
    @CsvSource({
            "MICROSERVICE, MONGODB, JDBC, jdbc-needs-relational-target",
            "MICROSERVICE, MICROSERVICE, EVENT, messaging-needs-broker",
            "MICROSERVICE, POSTGRESQL, REPLICATION, replication-needs-data-stores",
            "POSTGRESQL, MICROSERVICE, REST, data-store-cannot-call"})
    void rejectsIncompatibleProtocols(String source, String target, Protocol protocol, String code) {
        assertRejected(model().add("a", source).add("b", target).link("a", "b", protocol).build(), code);
    }

    @Test
    void acceptsCompatibleProtocols() {
        validator.validate(model().add("a", "MICROSERVICE").add("db", "POSTGRESQL").add("copy", "POSTGRESQL").add("k", "APACHE_KAFKA")
                .link("a", "db", Protocol.JDBC).link("db", "copy", Protocol.REPLICATION).link("a", "k", Protocol.EVENT).build(), TYPES);
    }

    @Test
    void rejectsBrokenSelfAndDuplicatedConnections() {
        assertRejected(model().add("a", "MICROSERVICE").link("a", "ghost", Protocol.REST).build(), "broken-connection");
        assertRejected(model().add("a", "MICROSERVICE").link("a", "a", Protocol.REST).build(), "self-connection");
        ArchitectureModel m = model().add("a", "MICROSERVICE").add("b", "MICROSERVICE").link("a", "b", Protocol.REST).build();
        var e = m.connections().getFirst();
        assertRejected(new ArchitectureModel(m.components(), List.of(e, new br.com.archstudio.shared.domain.model.ConnectionEdge(
                UUID.randomUUID(), e.sourceId(), e.targetId(), e.protocol(), false, "", null)), List.of()), "duplicate-connection");
    }

    @Test
    void rejectsUnknownTypesSecretsAndOversizedModels() {
        assertRejected(model().add("a", "NOPE").build(), "unknown-component-type");
        assertRejected(model().add("a", "POSTGRESQL", "dbPassword", "x").build(), "secret-not-allowed");
        assertRejected(model().add("a", "POSTGRESQL", "replicas", -1).build(), "invalid-property");
        assertRejected(model().add("a", "POSTGRESQL", "nested", List.of(1)).build(), "invalid-property");
        Models big = model();
        for (int i = 0; i < 11; i++) {
            big.add("c" + i, "MICROSERVICE");
        }
        assertRejected(big.build(), "model-too-large");
    }

    @Test
    void rejectsInvalidPositionsAndGroups() {
        ComponentNode c = model().add("a", "MICROSERVICE").build().components().getFirst();
        assertRejected(new ArchitectureModel(List.of(new ComponentNode(c.id(), c.type(), c.category(), "a", "", Double.NaN, 0,
                null, null)), List.of(), List.of()), "invalid-position");
        assertRejected(new ArchitectureModel(List.of(new ComponentNode(c.id(), c.type(), c.category(), "a", "", 0, 0,
                UUID.randomUUID(), null)), List.of(), List.of()), "unknown-group");
    }

    @Test
    void copyKeepsStructureWithNewIdentity() {
        ArchitectureModel original = Models.template("ecommerce");
        ArchitectureModel copy = ModelCopier.withNewIds(original);

        assertThat(copy.components()).hasSameSizeAs(original.components()).extracting(ComponentNode::id)
                .doesNotContainAnyElementsOf(original.components().stream().map(ComponentNode::id).toList());
        new ArchitectureValidator(300, 1000).validate(copy, TYPES);
    }
}
