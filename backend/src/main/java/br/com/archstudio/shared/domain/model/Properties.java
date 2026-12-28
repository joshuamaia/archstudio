package br.com.archstudio.shared.domain.model;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

/** Typed, null-safe reads over dynamic properties. An absent key means "not informed", never "false". */
public final class Properties {

    private Properties() {
    }

    public static Optional<String> text(Map<String, Object> source, String key) {
        Object value = source.get(key);
        return value == null || value.toString().isBlank() ? Optional.empty() : Optional.of(value.toString().trim());
    }

    public static OptionalDouble number(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (value instanceof Number n) {
            return finite(n.doubleValue());
        }
        if (value instanceof String s && !s.isBlank()) {
            try {
                return finite(Double.parseDouble(s.trim()));
            } catch (NumberFormatException e) {
                return OptionalDouble.empty();
            }
        }
        return OptionalDouble.empty();
    }

    private static OptionalDouble finite(double value) {
        return Double.isFinite(value) ? OptionalDouble.of(value) : OptionalDouble.empty();
    }

    public static Optional<Boolean> flag(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (value instanceof Boolean b) {
            return Optional.of(b);
        }
        if (value instanceof String s && (s.equalsIgnoreCase("true") || s.equalsIgnoreCase("false"))) {
            return Optional.of(Boolean.parseBoolean(s));
        }
        return Optional.empty();
    }

    public static Optional<BigDecimal> decimal(Map<String, Object> source, String key) {
        return text(source, key).flatMap(raw -> {
            try {
                return Optional.of(new BigDecimal(raw));
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        });
    }
}
