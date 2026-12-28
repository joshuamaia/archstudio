package br.com.archstudio.shared.infrastructure.configuration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@Validated
@ConfigurationProperties("archstudio")
public record ArchStudioProperties(@DefaultValue Web web, @DefaultValue Limits limits,
                                   @DefaultValue("true") boolean demoData) {

    public record Web(@DefaultValue({"http://localhost:4200", "http://localhost:8090", "http://127.0.0.1:8090"})
                      List<String> allowedOrigins,
                      @DefaultValue({"localhost", "127.0.0.1", "[::1]", "backend"}) List<String> allowedHosts,
                      @DefaultValue("2097152") @Min(1024) long maxRequestBytes) {
    }

    public record Limits(@DefaultValue("300") @Min(1) @Max(2000) int maxComponents,
                         @DefaultValue("1000") @Min(1) @Max(10000) int maxConnections,
                         @DefaultValue("2") @Min(1) @Max(16) int maxConcurrentTasks,
                         @DefaultValue("4") @Min(0) @Max(64) int maxQueuedTasks,
                         @DefaultValue("50") @Min(1) @Max(1000) int maxHistoryPerProject) {
    }
}
