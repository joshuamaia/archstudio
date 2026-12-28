package br.com.archstudio.shared.domain.model;

public enum Criticality {
    LOW, MEDIUM, HIGH, CRITICAL;

    static Criticality parse(String raw) {
        for (Criticality c : values()) {
            if (c.name().equalsIgnoreCase(raw)) {
                return c;
            }
        }
        return MEDIUM;
    }

    public boolean isElevated() {
        return this == HIGH || this == CRITICAL;
    }
}
