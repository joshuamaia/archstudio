package br.com.archstudio.decision.domain.model;

import br.com.archstudio.shared.domain.exception.DomainException;

import java.util.UUID;

/**
 * Relation between a decision and an element of the architecture other than a component, which has its own list.
 * Identifiers are the ones of the model, stable between versions; names are used for concepts without identity.
 */
public record DecisionLink(Type type, UUID targetId, String value) {

    public enum Type {
        CONNECTION(true), VERSION(true), BOUNDED_CONTEXT(false), ENVIRONMENT(false), TECHNOLOGY(false), PATTERN(false),
        BUSINESS_FLOW(false);

        private final boolean identified;

        Type(boolean identified) {
            this.identified = identified;
        }
    }

    public DecisionLink {
        value = value == null || value.isBlank() ? null : value.strip();
        if (type == null || (type.identified ? targetId == null : value == null) || value != null && value.length() > 120) {
            throw DomainException.invalid("invalid-link", "The link does not say what it points at");
        }
    }
}
