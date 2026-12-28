package br.com.archstudio.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** HTTP server that follows the public Ollama contract for /api/tags and /api/chat (newline-delimited JSON). */
public final class FakeOllama implements AutoCloseable {

    private final HttpServer server;
    public final List<String> requests = new CopyOnWriteArrayList<>();
    public final AtomicBoolean clientDisconnected = new AtomicBoolean();
    public volatile List<String> tokens = List.of("Scale ", "[C1]", " first.");
    public volatile long delayMillis;
    public volatile int status = 200;
    public volatile CountDownLatch started = new CountDownLatch(1);

    public FakeOllama() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/api/tags", x -> respond(x, """
                {"models":[{"name":"qwen3:8b","model":"qwen3:8b","modified_at":"2026-01-01T00:00:00Z","size":5225388164,
                "digest":"abc","details":{"format":"gguf","family":"qwen3","families":["qwen3"],"parameter_size":"8.2B",
                "quantization_level":"Q4_K_M"}},{"name":"qwen3:4b","model":"qwen3:4b","modified_at":"2026-01-01T00:00:00Z",
                "size":2600000000,"digest":"def","details":{"format":"gguf","family":"qwen3","parameter_size":"4B",
                "quantization_level":"Q4_K_M"}}]}"""));
        server.createContext("/api/chat", this::chat);
        server.start();
    }

    public String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    private void chat(HttpExchange x) throws IOException {
        String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(body);
        started.countDown();
        if (status != 200) {
            x.sendResponseHeaders(status, 0);
            x.getResponseBody().write("{\"error\":\"model not found\"}".getBytes(StandardCharsets.UTF_8));
            x.close();
            return;
        }
        x.getResponseHeaders().add("Content-Type", "application/x-ndjson");
        x.sendResponseHeaders(200, 0);
        try (OutputStream out = x.getResponseBody()) {
            for (String token : tokens) {
                Thread.sleep(delayMillis);
                line(out, """
                        {"model":"qwen3:8b","created_at":"2026-01-01T00:00:00Z","message":{"role":"assistant","content":"%s"},"done":false}"""
                        .formatted(token.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")));
            }
            line(out, """
                    {"model":"qwen3:8b","created_at":"2026-01-01T00:00:01Z","message":{"role":"assistant","content":""},"done":true,"done_reason":"stop","total_duration":1000000,"load_duration":1000,"prompt_eval_count":120,"prompt_eval_duration":1000,"eval_count":34,"eval_duration":1000}""");
        } catch (IOException e) {
            clientDisconnected.set(true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void line(OutputStream out, String json) throws IOException {
        out.write((json + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static void respond(HttpExchange x, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().add("Content-Type", "application/json");
        x.sendResponseHeaders(200, body.length);
        x.getResponseBody().write(body);
        x.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
