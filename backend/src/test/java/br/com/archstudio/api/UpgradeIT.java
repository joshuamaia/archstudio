package br.com.archstudio.api;

import br.com.archstudio.support.IntegrationTest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

import java.sql.DriverManager;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** A database created by the previous release keeps its decisions after V5. */
class UpgradeIT extends IntegrationTest {

    private static final UUID PROJECT = UUID.randomUUID();
    private static final UUID DECISION = UUID.randomUUID();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) throws Exception {
        String url = database("upgrade_it");
        Flyway.configure().dataSource(url, POSTGRES.getUsername(), POSTGRES.getPassword()).target("4").load().migrate();
        try (var c = DriverManager.getConnection(url, POSTGRES.getUsername(), POSTGRES.getPassword()); var s = c.createStatement()) {
            String content = "{\"context\":\"c\",\"problem\":\"p\",\"requirements\":\"\",\"alternatives\":[],\"decision\":\"Keep it\","
                    + "\"justification\":\"j\",\"positiveConsequences\":[],\"negativeConsequences\":[],\"tradeOffs\":\"\"}";
            s.execute("insert into architecture_project (id, name, category, status, created_at, updated_at) values ('%s', 'Old', 'x', 'ACTIVE', now(), now())"
                    .formatted(PROJECT));
            s.execute("insert into architecture_workspace (project_id, updated_at) values ('%s', now())".formatted(PROJECT));
            s.execute("""
                    insert into architecture_decision_record (id, project_id, number, title, status, content, created_at, updated_at)
                    values ('%s', '%s', 1, 'Old decision', 'ACCEPTED', '%s', now(), now())""".formatted(DECISION, PROJECT, content));
            s.execute("""
                    insert into architecture_decision_revision (id, decision_id, revision, title, status, content, created_at)
                    values ('%s', '%s', 0, 'Old decision', 'ACCEPTED', '%s', now())""".formatted(UUID.randomUUID(), DECISION, content));
        }
        registry.add("spring.datasource.url", () -> url);
        registry.add("archstudio.demo-data", () -> "false");
        registry.add("archstudio.ai.enabled", () -> "false");
    }

    @Test
    void oldDecisionsAreKeptAndGainEmptyGovernance() {
        String project = "/projects/" + PROJECT;
        JsonNode d = get(project + "/decisions/" + DECISION);
        assertThat(d.get("title").asString()).isEqualTo("Old decision");
        assertThat(d.get("status").asString()).isEqualTo("ACCEPTED");
        assertThat(d.get("reviewState").asString()).isEqualTo("UP_TO_DATE");
        assertThat(d.at("/content/decision").asString()).isEqualTo("Keep it");
        assertThat(d.at("/governance/triggers").size()).isZero();
        assertThat(d.at("/content/assumptions").size()).isZero();
        assertThat(get(project + "/decisions/" + DECISION + "/history").size()).isEqualTo(1);
        assertThat(ok("POST", project + "/governance/evaluations", null).get("decisions").asInt()).isEqualTo(1);
    }
}
