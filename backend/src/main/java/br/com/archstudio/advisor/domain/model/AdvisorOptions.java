package br.com.archstudio.advisor.domain.model;

import br.com.archstudio.shared.domain.exception.DomainException;

/** Generation settings that the user may change. The server address is deliberately not one of them. */
public record AdvisorOptions(boolean enabled, String model, int contextTokens, double temperature, int maxOutputTokens,
                             int timeoutSeconds) {

    public AdvisorOptions {
        check(model != null && model.matches("[A-Za-z0-9][A-Za-z0-9._:/-]{0,79}"), "model");
        check(contextTokens >= 2048 && contextTokens <= 32768, "contextTokens");
        check(temperature >= 0 && temperature <= 1.5, "temperature");
        check(maxOutputTokens >= 64 && maxOutputTokens <= 8192 && maxOutputTokens <= contextTokens / 2, "maxOutputTokens");
        check(timeoutSeconds >= 5 && timeoutSeconds <= 900, "timeoutSeconds");
    }

    private static void check(boolean valid, String field) {
        if (!valid) {
            throw DomainException.invalid("invalid-ai-settings", "Invalid AI setting: " + field);
        }
    }
}
