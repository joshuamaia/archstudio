package br.com.archstudio.analysis.domain.rule;

import java.util.List;
import java.util.stream.Stream;

/** Built-in rule catalogue. */
public final class RuleRegistry {

    private RuleRegistry() {
    }

    public static List<ArchitectureRule> builtIn() {
        return Stream.of(StructureRules.all(), ResilienceRules.all(), DataRules.all(), SecurityRules.all(),
                OperationsRules.all()).flatMap(List::stream).toList();
    }
}
