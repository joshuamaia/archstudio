package br.com.archstudio.advisor.infrastructure.configuration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Administrative configuration. The URL can only be changed here, never through the API (SSRF prevention). */
@Validated
@ConfigurationProperties("archstudio.ai")
public record AiProperties(boolean enabled, @NotBlank @Pattern(regexp = "https?://[^\\s/]+/?") String url,
                           @NotBlank String model, int numCtx, double temperature, int numPredict, int timeoutSeconds,
                           @Pattern(regexp = "-?\\d+[smh]?") String keepAlive,
                           @Min(1) @Max(4) int maxConcurrentRequests) {
}
