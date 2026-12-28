package br.com.archstudio.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Real HTTP server and real PostgreSQL. One container serves every context, each one with its own database. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class IntegrationTest {

    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    static {
        POSTGRES.start();
    }

    @LocalServerPort
    private int port;
    @Autowired
    protected JsonMapper json;
    protected HttpClient http;

    protected record Response(int status, String body, JsonNode json, HttpResponse<String> raw) {
    }

    protected record SseEvent(String name, JsonNode data) {
    }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    protected static String database(String name) {
        try (var c = POSTGRES.createConnection(""); var s = c.createStatement()) {
            s.execute("create database " + name);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return "jdbc:postgresql://%s:%d/%s".formatted(POSTGRES.getHost(), POSTGRES.getMappedPort(5432), name);
    }

    @BeforeEach
    void client() {
        http = HttpClient.newHttpClient();
    }

    protected URI uri(String path) {
        return URI.create("http://localhost:" + port + (path.startsWith("/actuator") || path.startsWith("/v3") ? "" : "/api/v1") + path);
    }

    protected Response call(String method, String path, Object body, String... headers) {
        try {
            var builder = HttpRequest.newBuilder(uri(path)).method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body instanceof String s ? s : json.writeValueAsString(body)))
                    .header("Content-Type", "application/json");
            for (int i = 0; i < headers.length; i += 2) {
                builder.header(headers[i], headers[i + 1]);
            }
            var response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            JsonNode tree = response.headers().firstValue("Content-Type").orElse("").contains("json") && !response.body().isBlank()
                    ? json.readTree(response.body()) : null;
            return new Response(response.statusCode(), response.body(), tree, response);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    protected JsonNode ok(String method, String path, Object body, String... headers) {
        Response r = call(method, path, body, headers);
        if (r.status() >= 300) {
            throw new AssertionError(method + " " + path + " -> " + r.status() + " " + r.body());
        }
        return r.json();
    }

    protected JsonNode get(String path) {
        return ok("GET", path, null);
    }

    protected List<SseEvent> stream(String path, Object body) {
        Response r = call("POST", path, body);
        List<SseEvent> events = new ArrayList<>();
        for (String block : r.body().split("\n\n")) {
            String name = "message";
            StringBuilder data = new StringBuilder();
            for (String line : block.split("\n")) {
                if (line.startsWith("event:")) {
                    name = line.substring(6).strip();
                } else if (line.startsWith("data:")) {
                    data.append(line.substring(5));
                }
            }
            if (!data.isEmpty()) {
                events.add(new SseEvent(name, json.readTree(data.toString())));
            }
        }
        return events;
    }

    protected String createProject(String name, String template) {
        Map<String, Object> body = Models.map("name", name, "category", "Tests", "description", "d", "tags", List.of("t"));
        if (template != null) {
            body.put("templateId", template);
        }
        return ok("POST", "/projects", body).get("id").asString();
    }
}
