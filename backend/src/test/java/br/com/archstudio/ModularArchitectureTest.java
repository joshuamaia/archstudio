package br.com.archstudio;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

@AnalyzeClasses(packages = "br.com.archstudio", importOptions = ImportOption.DoNotIncludeTests.class)
class ModularArchitectureTest {

    @ArchTest
    static final ArchRule DOMAIN_IS_FRAMEWORK_FREE = noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "jakarta..", "org.hibernate..",
                    "tools.jackson..", "com.fasterxml..", "org.mapstruct..", "io.micrometer..", "org.slf4j..");

    @ArchTest
    static final ArchRule DOMAIN_KNOWS_ONLY_DOMAIN = noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("..application..", "..infrastructure..");

    @ArchTest
    static final ArchRule APPLICATION_DOES_NOT_KNOW_ADAPTERS = noClasses().that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage("..infrastructure.adapter..", "jakarta.persistence..",
                    "org.springframework.web..", "org.springframework.ai..");

    @ArchTest
    static final ArchRule SPRING_AI_STAYS_IN_ITS_ADAPTER = noClasses().that().resideOutsideOfPackage("..adapter.out.ollama..")
            .should().dependOnClassesThat().resideInAPackage("org.springframework.ai..");

    @ArchTest
    static final ArchRule MODULES_HAVE_NO_CYCLES = slices().matching("br.com.archstudio.(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule MODULES_TALK_THROUGH_PORTS = classes().that().resideInAPackage("br.com.archstudio.*..")
            .and().resideOutsideOfPackage("br.com.archstudio.demo..")
            .should(new ArchCondition<>("use other modules only through their ports or domain") {
                @Override
                public void check(JavaClass item, ConditionEvents events) {
                    item.getDirectDependenciesFromSelf().stream().filter(d -> {
                        String target = d.getTargetClass().getPackageName();
                        String own = module(item.getPackageName());
                        String other = module(target);
                        return other != null && own != null && !other.equals(own) && !other.equals("shared")
                                && (target.contains(".infrastructure") || target.contains(".usecase"));
                    }).forEach(d -> events.add(SimpleConditionEvent.violated(item, d.getDescription())));
                }
            });

    @ArchTest
    static final ArchRule SHARED_KERNEL_IS_INDEPENDENT = noClasses().that().resideInAPackage("br.com.archstudio.shared..")
            .should().dependOnClassesThat().resideInAnyPackage("br.com.archstudio.project..", "br.com.archstudio.designer..",
                    "br.com.archstudio.catalog..", "br.com.archstudio.analysis..", "br.com.archstudio.scoring..",
                    "br.com.archstudio.capacity..", "br.com.archstudio.simulation..", "br.com.archstudio.advisor..",
                    "br.com.archstudio.versioning..", "br.com.archstudio.decision..", "br.com.archstudio.cost..",
                    "br.com.archstudio.exchange..", "br.com.archstudio.resilience..", "br.com.archstudio.governance..");

    private static String module(String packageName) {
        String[] parts = packageName.split("\\.");
        return packageName.startsWith("br.com.archstudio.") && parts.length > 3 ? parts[3] : null;
    }
}
