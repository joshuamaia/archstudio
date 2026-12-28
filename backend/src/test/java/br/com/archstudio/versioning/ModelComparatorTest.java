package br.com.archstudio.versioning;

import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.support.Models;
import br.com.archstudio.versioning.domain.model.ModelDiff.PropertyChange;
import br.com.archstudio.versioning.domain.service.ModelComparator;
import br.com.archstudio.versioning.domain.service.ModelHash;
import org.junit.jupiter.api.Test;

import java.util.List;

import static br.com.archstudio.support.Models.id;
import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;

class ModelComparatorTest {

    @Test
    void classifiesAddedRemovedAndModifiedElements() {
        var before = model().add("a", "MICROSERVICE", "replicas", 1).add("old", "MYSQL").link("a", "old", Protocol.JDBC).build();
        var after = model().add("a", "MICROSERVICE", "replicas", 3).add("new", "POSTGRESQL").link("a", "new", Protocol.JDBC).build();
        var diff = ModelComparator.compare(before, after);

        assertThat(diff.addedComponents()).extracting(ComponentNode::name).containsExactly("new");
        assertThat(diff.removedComponents()).extracting(ComponentNode::name).containsExactly("old");
        assertThat(diff.modifiedComponents()).singleElement().satisfies(m ->
                assertThat(m.changes()).containsExactly(new PropertyChange("replicas", 1, 3)));
        assertThat(diff.addedConnections()).hasSize(1);
        assertThat(diff.removedConnections()).hasSize(1);
        assertThat(diff.unchanged()).isZero();
    }

    @Test
    void reportsConnectionChanges() {
        var before = model().add("a", "MICROSERVICE").add("b", "MICROSERVICE").link("a", "b", Protocol.REST, "timeoutMs", 1).build();
        var edge = before.connections().getFirst();
        var after = new ArchitectureModel(before.components(), List.of(new br.com.archstudio.shared.domain.model.ConnectionEdge(
                edge.id(), edge.targetId(), edge.sourceId(), Protocol.GRPC, false, "", null)), List.of());
        assertThat(ModelComparator.compare(before, after).modifiedConnections()).singleElement().satisfies(m ->
                assertThat(m.changes()).extracting(PropertyChange::property).containsExactly("source", "target", "protocol", "timeoutMs"));
    }

    @Test
    void ignoresPositionAndNumericRepresentation() {
        ComponentNode c = model().add("a", "MICROSERVICE", "replicas", 2).build().components().getFirst();
        var moved = new ComponentNode(c.id(), c.type(), c.category(), c.name(), "", 999, 999, null, Models.map("replicas", 2.0));
        assertThat(ModelComparator.compare(new ArchitectureModel(List.of(c), List.of(), List.of()),
                new ArchitectureModel(List.of(moved), List.of(), List.of())).isEmpty()).isTrue();
    }

    @Test
    void hashDependsOnContentAndNotOnPropertyOrder() {
        var a = model().add("a", "MICROSERVICE", "x", 1, "y", 2).build();
        var b = model().add("a", "MICROSERVICE", "y", 2, "x", 1).build();
        assertThat(ModelHash.sha256(a)).isEqualTo(ModelHash.sha256(b)).hasSize(64);
        assertThat(ModelHash.sha256(a)).isNotEqualTo(ModelHash.sha256(model().add("a", "MICROSERVICE", "x", 9).build()));
        assertThat(id("a")).isEqualTo(id("a"));
    }
}
