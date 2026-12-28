package br.com.archstudio.shared.domain.exception;

/** Base of every expected business failure. The {@link Kind} is translated to an HTTP status by the web adapter. */
public class DomainException extends RuntimeException {

    public enum Kind { NOT_FOUND, CONFLICT, INVALID, LIMIT_EXCEEDED, UNAVAILABLE }

    private final Kind kind;
    private final String code;

    public DomainException(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public Kind kind() {
        return kind;
    }

    public String code() {
        return code;
    }

    public static DomainException notFound(String resource, Object id) {
        return new DomainException(Kind.NOT_FOUND, "not-found", "%s %s was not found".formatted(resource, id));
    }

    public static DomainException invalid(String code, String message) {
        return new DomainException(Kind.INVALID, code, message);
    }

    public static DomainException conflict(String code, String message) {
        return new DomainException(Kind.CONFLICT, code, message);
    }

    public static DomainException limit(String code, String message) {
        return new DomainException(Kind.LIMIT_EXCEEDED, code, message);
    }

    public static DomainException unavailable(String code, String message) {
        return new DomainException(Kind.UNAVAILABLE, code, message);
    }
}
