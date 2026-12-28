package br.com.archstudio.analysis.domain.model;

/**
 * Result of one rule. {@code checked} counts the elements the rule applied to and {@code unknown} those that could not
 * be decided; both feed the score coverage.
 */
public record RuleOutcome(String ruleId, State state, int checked, int unknown, int violations) {
    public enum State { PASSED, VIOLATED, NOT_APPLICABLE, DISABLED }
}
