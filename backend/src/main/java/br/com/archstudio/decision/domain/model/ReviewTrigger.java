package br.com.archstudio.decision.domain.model;

import br.com.archstudio.analysis.domain.model.Severity;
import br.com.archstudio.shared.domain.exception.DomainException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Set;
import java.util.UUID;

/**
 * Condition that puts a decision under review. It never changes the status of the decision.
 *
 * @param targetId    component or connection to observe; null observes everything linked to the decision
 * @param subject     property, indicator or, for simulations, null
 * @param conditionId for simulations: component whose failure is being tolerated; null accepts any failure
 * @param value       reference value: number, text, date or impact level, depending on the type
 * @param strict      true when the condition contradicts the decision, false when it only asks for an evaluation
 */
public record ReviewTrigger(UUID id, Type type, UUID targetId, String subject, UUID conditionId, Operator operator,
                            String value, Severity severity, boolean strict, String note) {

    private enum Kind { CHANGE, METRIC, DATE, BEHAVIOUR }

    public enum Type {
        TECHNOLOGY_CHANGED(Kind.CHANGE), COMPONENT_REMOVED(Kind.CHANGE), DEPENDENCY_ADDED(Kind.CHANGE),
        PROTOCOL_CHANGED(Kind.CHANGE), COMMUNICATION_STYLE_CHANGED(Kind.CHANGE), DATABASE_CHANGED(Kind.CHANGE),
        SCALING_STRATEGY_CHANGED(Kind.CHANGE), SERVICE_ADDED(Kind.CHANGE), PROVIDER_CHANGED(Kind.CHANGE),
        REQUIREMENTS_CHANGED(Kind.CHANGE), NEW_SINGLE_POINT_OF_FAILURE(Kind.CHANGE),
        INSTANCES(Kind.METRIC), COUPLING(Kind.METRIC), PROPERTY(Kind.METRIC), INDICATOR(Kind.METRIC),
        ASSUMPTION_EXPIRED(Kind.DATE), REVIEW_DATE(Kind.DATE), SIMULATION(Kind.BEHAVIOUR);

        private final Kind kind;

        Type(Kind kind) {
            this.kind = kind;
        }

        /** Compares the current architecture with the reference version of the decision. */
        public boolean isChange() {
            return kind == Kind.CHANGE;
        }

        public boolean isMetric() {
            return kind == Kind.METRIC;
        }

        public boolean isDate() {
            return kind == Kind.DATE;
        }
    }

    public enum Operator { GT, GTE, LT, LTE, EQ, NEQ }

    public static final Set<String> INDICATORS = Set.of("resilience", "dependencyRisk", "blastRadius", "faultTolerance",
            "redundancy", "recoveryReadiness", "cascadingRisk");
    private static final Set<String> TOLERATED = Set.of("OPERATIONAL", "DEGRADED", "HIGH_RISK");

    public ReviewTrigger {
        id = id == null ? UUID.randomUUID() : id;
        severity = severity == null ? Severity.MEDIUM : severity;
        note = note == null ? "" : note.strip();
        subject = blankToNull(subject);
        value = blankToNull(value);
        check(type != null, "the type is required");
        check(note.length() <= 1000 && length(subject) <= 60 && length(value) <= 120, "a text is too long");
        switch (type.kind) {
            case CHANGE -> { }
            case METRIC -> {
                check(operator != null && value != null, "an operator and a reference value are required");
                check(type != Type.PROPERTY || subject != null, "the property is required");
                check(type != Type.INDICATOR || subject != null && INDICATORS.contains(subject), "unknown indicator");
                check(type == Type.PROPERTY || number(value) != null, "the reference value must be a number");
                check(number(value) != null || operator == Operator.EQ || operator == Operator.NEQ,
                        "texts can only be compared for equality");
            }
            case DATE -> check(date(value) != null, "a date is required");
            case BEHAVIOUR -> {
                value = value == null ? "DEGRADED" : value;
                check(targetId != null, "the component that must keep working is required");
                check(TOLERATED.contains(value), "unknown impact level");
            }
        }
    }

    public LocalDate dueOn() {
        return date(value);
    }

    /** Whether the observed value satisfies the condition, that is, whether the review is due. */
    public boolean matches(Object observed) {
        Double left = number(observed == null ? null : observed.toString());
        Double right = number(value);
        if (left == null || right == null) {
            boolean equal = observed != null && observed.toString().strip().equalsIgnoreCase(value);
            return operator == Operator.EQ ? equal : operator == Operator.NEQ && observed != null && !equal;
        }
        int order = left.compareTo(right);
        return switch (operator) {
            case GT -> order > 0;
            case GTE -> order >= 0;
            case LT -> order < 0;
            case LTE -> order <= 0;
            case EQ -> order == 0;
            case NEQ -> order != 0;
        };
    }

    public static Double number(String text) {
        try {
            double number = text == null ? Double.NaN : Double.parseDouble(text.strip());
            return Double.isFinite(number) ? number : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static LocalDate date(String text) {
        try {
            return text == null ? null : LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private static int length(String text) {
        return text == null ? 0 : text.length();
    }

    private static void check(boolean valid, String message) {
        if (!valid) {
            throw DomainException.invalid("invalid-trigger", "Invalid review trigger: " + message);
        }
    }
}
