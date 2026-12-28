package br.com.archstudio.catalog;

import br.com.archstudio.catalog.domain.model.ArchitectureTemplate;
import br.com.archstudio.catalog.domain.model.ComponentTemplate;
import br.com.archstudio.catalog.domain.model.PropertyDefinition;
import br.com.archstudio.designer.domain.service.ArchitectureValidator;
import org.junit.jupiter.api.Test;

import java.util.stream.Collectors;

import static br.com.archstudio.support.Models.LIBRARY;
import static org.assertj.core.api.Assertions.assertThat;

class BuiltInLibraryTest {

    @Test
    void offersAtLeastSixtyComponentTypesWithDescribedProperties() {
        assertThat(LIBRARY.components()).hasSizeGreaterThanOrEqualTo(60).extracting(ComponentTemplate::type).doesNotHaveDuplicates();
        var known = LIBRARY.properties().stream().map(PropertyDefinition::key).collect(Collectors.toSet());
        assertThat(LIBRARY.components()).allSatisfy(c -> {
            assertThat(known).containsAll(c.propertyKeys());
            assertThat(c.propertyKeys()).containsAll(c.defaultProperties().keySet());
            assertThat(c.descriptionEn()).isNotBlank();
            assertThat(c.descriptionPt()).isNotBlank();
        });
    }

    @Test
    void offersAtLeastTwelveCompleteTemplatesAndIdentifiedAntipatterns() {
        assertThat(LIBRARY.templates().stream().filter(t -> !t.antipattern())).hasSizeGreaterThanOrEqualTo(12);
        assertThat(LIBRARY.templates().stream().filter(ArchitectureTemplate::antipattern)).hasSizeGreaterThanOrEqualTo(3);
        var validator = new ArchitectureValidator(300, 1000);
        var types = LIBRARY.components().stream().map(ComponentTemplate::type).collect(Collectors.toSet());
        assertThat(LIBRARY.templates()).allSatisfy(t -> {
            validator.validate(t.model(), types);
            assertThat(t.guides()).containsOnlyKeys("en", "pt");
            assertThat(t.guides().values()).allSatisfy(g -> {
                assertThat(g.requirements()).isNotEmpty();
                assertThat(g.advantages()).isNotEmpty();
                assertThat(g.disadvantages()).isNotEmpty();
                assertThat(g.tradeOffs()).isNotEmpty();
                assertThat(g.recommended()).isNotEmpty();
                assertThat(g.notRecommended()).isNotEmpty();
            });
        });
    }
}
