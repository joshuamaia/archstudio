package br.com.archstudio.exchange;

import br.com.archstudio.exchange.domain.service.MermaidRenderer;
import br.com.archstudio.exchange.domain.service.PlantUmlRenderer;
import br.com.archstudio.exchange.domain.service.SvgRenderer;
import br.com.archstudio.shared.domain.model.ArchitectureModel;
import br.com.archstudio.shared.domain.model.ComponentGroup;
import br.com.archstudio.shared.domain.model.ComponentNode;
import br.com.archstudio.shared.domain.model.Protocol;
import br.com.archstudio.support.Models;
import org.junit.jupiter.api.Test;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static br.com.archstudio.support.Models.model;
import static org.assertj.core.api.Assertions.assertThat;

class RenderersTest {

    private static final String HOSTILE = "x\"]\n!include /etc/passwd <script>alert(1)</script> & #end";

    private static ArchitectureModel hostile() {
        UUID group = UUID.randomUUID();
        ComponentNode c = model().add("a", "MICROSERVICE").build().components().getFirst();
        return new ArchitectureModel(List.of(new ComponentNode(c.id(), c.type(), c.category(), HOSTILE, "", -50, 10, group, null)),
                List.of(), List.of(new ComponentGroup(group, HOSTILE, null, -80, -20, 400, 200)));
    }

    @Test
    void mermaidDescribesNodesAndAsynchronousEdges() {
        String code = new MermaidRenderer().render("Shop", model().add("API", "MICROSERVICE").add("DB", "POSTGRESQL").add("Bus", "APACHE_KAFKA")
                .link("API", "DB", Protocol.JDBC).link("API", "Bus", Protocol.EVENT).build());
        assertThat(code).contains("flowchart LR", "c1[\"API\"]", "c2[(\"DB\")]", "c3[[\"Bus\"]]", "c1 -- \"JDBC\" --> c2",
                "c1 -. \"EVENT\" .-> c3");
    }

    @Test
    void plantUmlDescribesTheSameModel() {
        String code = new PlantUmlRenderer().render("Shop", model().add("API", "MICROSERVICE").add("DB", "POSTGRESQL")
                .link("API", "DB", Protocol.JDBC).build());
        assertThat(code).startsWith("@startuml").endsWith("@enduml\n").contains("database \"DB\" as c2 <<POSTGRESQL>>", "c1 --> c2 : JDBC");
    }

    @Test
    void hostileTextCannotEscapeItsPlace() throws Exception {
        assertThat(new MermaidRenderer().render(HOSTILE, hostile())).doesNotContain("<script>").doesNotContain("x\"]");
        String uml = new PlantUmlRenderer().render(HOSTILE, hostile());
        assertThat(uml.lines()).noneMatch(l -> l.strip().startsWith("!"));
        String svg = new SvgRenderer().render(HOSTILE, hostile());
        assertThat(svg).doesNotContain("<script>");
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void everyTemplateProducesWellFormedSvg() {
        assertThat(Models.LIBRARY.templates()).allSatisfy(t -> DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(
                new ByteArrayInputStream(new SvgRenderer().render(t.id(), t.model()).getBytes(StandardCharsets.UTF_8))));
        assertThat(new SvgRenderer().render("empty", ArchitectureModel.empty())).contains("viewBox");
    }
}
