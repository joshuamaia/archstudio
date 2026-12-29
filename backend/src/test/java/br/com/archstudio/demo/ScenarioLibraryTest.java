package br.com.archstudio.demo;

import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.catalog.domain.model.PropertyDefinition;
import br.com.archstudio.designer.domain.service.ArchitectureValidator;
import br.com.archstudio.governance.domain.service.ArchitectureState;
import br.com.archstudio.support.Models;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ScenarioLibraryTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 1, 1);
    private final ScenarioLibrary library = new ScenarioLibrary(Models.LIBRARY);

    @Test
    void sixValidScenariosInBothLanguages() {
        var types = Models.LIBRARY.components().stream().map(ComponentTemplate::type).collect(Collectors.toSet());
        var properties = Models.LIBRARY.properties().stream().map(PropertyDefinition::key).collect(Collectors.toSet());
        assertThat(library.list("en")).hasSize(6);
        for (String language : new String[]{"en", "pt"}) {
            assertThat(library.list(language)).allSatisfy(summary -> {
                assertThat(summary.hint()).isNotBlank();
                var s = library.build(summary.id(), language, TODAY);
                new ArchitectureValidator(300, 1000).validate(s.evolved() == null ? s.model() : s.evolved(), types);
                assertThat(s.model().components()).allSatisfy(c -> assertThat(properties).containsAll(c.properties().keySet()));
                assertThat(s.simulationName()).isNotBlank();
                assertThat(s.decisions()).isNotEmpty().allSatisfy(d -> {
                    assertThat(d.title()).isNotBlank();
                    assertThat(d.content().decision()).isNotBlank();
                    assertThat(d.content().justification()).isNotBlank();
                    assertThat(d.governance().triggers()).isNotEmpty();
                });
            });
        }
    }

    @Test
    void theResilientStoreScoresBetterThanTheFragileOne() {
        double fragile = ArchitectureState.of(library.build("fragile-microservices", "en", TODAY).model(), 1).indicators().resilience();
        double resilient = ArchitectureState.of(library.build("resilient-microservices", "en", TODAY).model(), 1).indicators().resilience();
        assertThat(resilient).isGreaterThan(fragile + 30);
    }
}
