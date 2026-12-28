package br.com.archstudio.shared;

import br.com.archstudio.shared.domain.graph.ArchitectureGraph;
import br.com.archstudio.shared.domain.graph.TrafficModel;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.support.Models;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static br.com.archstudio.support.Models.id;
import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ArchitectureGraphTest {

    private static final Protocol REST = Protocol.REST;

    private static Models services(String... names) {
        Models m = model();
        for (String n : names) {
            m.add(n, "MICROSERVICE");
        }
        return m;
    }

    private static ArchitectureGraph graph(Models m) {
        return ArchitectureGraph.of(m.build());
    }

    @Test
    void findsStronglyConnectedComponentsOnlyWhereACycleExists() {
        var g = graph(services("a", "b", "c", "d", "e").link("a", "b", REST).link("b", "c", REST).link("c", "a", REST)
                .link("c", "d", REST).link("d", "e", REST));

        assertThat(g.cycles()).hasSize(1);
        assertThat(new HashSet<>(g.cycles().getFirst())).isEqualTo(Set.of(id("a"), id("b"), id("c")));
        assertThat(g.stronglyConnectedComponents()).hasSize(3);
        assertThat(g.topologicalOrder()).isEmpty();
    }

    @Test
    void removingBackEdgesAlwaysLeavesAnAcyclicGraph() {
        var g = graph(services("a", "b", "c", "d").link("a", "b", REST).link("b", "c", REST).link("c", "a", REST)
                .link("c", "d", REST).link("d", "b", REST));
        Set<UUID> back = g.backEdges();

        assertThat(back).hasSize(2);
        assertThat(g.filterEdges(e -> !back.contains(e.id())).topologicalOrder()).isPresent();
    }

    @Test
    void topologicalOrderPlacesCallersBeforeCallees() {
        var order = graph(services("d", "c", "b", "a").link("a", "b", REST).link("a", "c", REST).link("b", "d", REST)
                .link("c", "d", REST)).topologicalOrder().orElseThrow();

        assertThat(order.indexOf(id("a"))).isLessThan(order.indexOf(id("b")));
        assertThat(order.indexOf(id("b"))).isLessThan(order.indexOf(id("d")));
        assertThat(order.indexOf(id("c"))).isLessThan(order.indexOf(id("d")));
    }

    @Test
    void traversalsRespectDirection() {
        var g = graph(services("a", "b", "c", "x").link("a", "b", REST).link("b", "c", REST).link("x", "b", REST));

        assertThat(g.depthFirst(id("a"))).containsExactly(id("a"), id("b"), id("c"));
        assertThat(g.breadthFirst(List.of(id("a")))).containsEntry(id("c"), 2).doesNotContainKey(id("x"));
        assertThat(g.transitiveDependencies(id("a"))).containsExactlyInAnyOrder(id("b"), id("c"));
        assertThat(g.transitiveDependents(id("c"))).containsExactlyInAnyOrder(id("a"), id("b"), id("x"));
    }

    @Test
    void articulationPointsIgnoreNodesWithAnAlternativePath() {
        // Two triangles sharing "hub".
        var g = graph(services("a", "b", "hub", "c", "d").link("a", "b", REST).link("b", "hub", REST).link("hub", "a", REST)
                .link("hub", "c", REST).link("c", "d", REST).link("d", "hub", REST));

        assertThat(g.articulationPoints()).containsExactly(id("hub"));
    }

    @Test
    void failureImpactUsesReachabilityFromTheEntryPoints() {
        var g = graph(model().add("web", "WEB_APPLICATION").add("a", "MICROSERVICE").add("b", "MICROSERVICE")
                .add("db", "POSTGRESQL").link("web", "a", REST).link("web", "b", REST).link("a", "db", Protocol.JDBC)
                .link("b", "db", Protocol.JDBC));

        assertThat(g.lostWhenRemoved(List.of(id("web")), id("a"))).as("db is still reachable through b").isEmpty();
        assertThat(g.lostWhenRemoved(List.of(id("web")), id("web"))).hasSize(3);
    }

    @Test
    void criticalPathIsTheHeaviestOne() {
        var g = graph(services("a", "fast", "slow", "end").link("a", "fast", REST).link("a", "slow", REST)
                .link("fast", "end", REST).link("slow", "end", REST));
        var path = g.criticalPath(c -> c.name().equals("slow") ? 100 : 1, e -> 0).orElseThrow();

        assertThat(path.nodes()).containsExactly(id("a"), id("slow"), id("end"));
        assertThat(path.weight()).isEqualTo(102);
    }

    @Test
    void entryPointsPreferClientsAndDeclaredComponents() {
        assertThat(graph(model().add("web", "WEB_APPLICATION").add("a", "MICROSERVICE").link("web", "a", REST)).entryPoints())
                .extracting(ComponentNode::name).containsExactly("web");
        assertThat(graph(services("a", "b").link("a", "b", REST)).entryPoints())
                .extracting(ComponentNode::name).containsExactly("a");
    }

    @Test
    void survivesVeryDeepChainsWithoutRecursion() {
        Models m = model();
        for (int i = 0; i < 20_000; i++) {
            m.add("n" + i, "MICROSERVICE");
            if (i > 0) {
                m.link("n" + (i - 1), "n" + i, REST);
            }
        }
        var g = graph(m);
        assertThat(g.stronglyConnectedComponents()).hasSize(20_000);
        assertThat(g.articulationPoints()).hasSize(19_998);
        assertThat(g.backEdges()).isEmpty();
    }

    @Test
    void trafficSplitsBetweenEntriesAndMultipliesByCallsPerRequest() {
        var traffic = new TrafficModel(graph(model().add("web", "WEB_APPLICATION").add("app", "MOBILE_APPLICATION")
                .add("api", "MICROSERVICE").add("db", "POSTGRESQL").link("web", "api", REST).link("app", "api", REST)
                .link("api", "db", Protocol.JDBC, "callsPerRequest", 3)));

        assertThat(traffic.propagate(100, (Double) null)).containsEntry(id("web"), 50d).containsEntry(id("api"), 100d)
                .containsEntry(id("db"), 300d);
    }

    @Test
    void cacheHitRatioReducesDatabaseReads() {
        var traffic = new TrafficModel(graph(model().add("api", "MICROSERVICE").add("cache", "REDIS", "cacheHitRatio", 0.8)
                .add("db", "POSTGRESQL").link("api", "cache", Protocol.TCP).link("api", "db", Protocol.JDBC)));

        assertThat(traffic.propagate(100, (Double) null).get(id("db"))).isCloseTo(20, within(1e-9));
        assertThat(traffic.propagate(100, 0.5).get(id("db"))).isCloseTo(50, within(1e-9));
    }

    @Test
    void cyclesDoNotAmplifyTraffic() {
        var traffic = new TrafficModel(graph(model().add("web", "WEB_APPLICATION").add("a", "MICROSERVICE")
                .add("b", "MICROSERVICE").link("web", "a", REST).link("a", "b", REST).link("b", "a", REST)));

        assertThat(traffic.propagate(10, (Double) null)).containsEntry(id("a"), 10d).containsEntry(id("b"), 10d);
    }
}
