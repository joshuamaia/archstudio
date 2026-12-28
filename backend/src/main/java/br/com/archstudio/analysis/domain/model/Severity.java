package br.com.archstudio.analysis.domain.model;

/** Ordered from least to most severe. {@code penalty} is the base deduction used by the scoring module. */
public enum Severity {
    INFO(0), LOW(4), MEDIUM(10), HIGH(20), CRITICAL(35);

    private final double penalty;

    Severity(double penalty) {
        this.penalty = penalty;
    }

    public double penalty() {
        return penalty;
    }

    public Severity lower() {
        return values()[Math.max(0, ordinal() - 1)];
    }
}
