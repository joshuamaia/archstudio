package br.com.archstudio.shared.infrastructure.web;

import br.com.archstudio.shared.domain.exception.DomainException;
import br.com.archstudio.shared.infrastructure.configuration.ArchStudioProperties;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs work on a bounded pool and streams its progress as server-sent events. A client disconnect cancels the work;
 * a full queue is reported as HTTP 429 instead of accumulating tasks.
 *
 * <p>A server only notices that a client left when it writes. A periodic comment makes that happen even while the work
 * has nothing to send, for example while a language model is being loaded.
 */
@Component
public class SseTasks {

    private static final Logger LOG = LoggerFactory.getLogger(SseTasks.class);

    /** Handed to the running work. {@code send} fails with {@link CancellationException} once the client is gone. */
    public interface Channel {
        void send(String event, Object data);

        boolean cancelled();

        /** Registers an action executed when the client disconnects or the stream times out. */
        void onCancel(Runnable action);
    }

    private static final long HEARTBEAT_SECONDS = 2;

    private final ThreadPoolExecutor executor;
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("sse-heartbeat").daemon().factory());

    SseTasks(ArchStudioProperties properties) {
        var limits = properties.limits();
        BlockingQueue<Runnable> queue = limits.maxQueuedTasks() == 0
                ? new SynchronousQueue<>() : new ArrayBlockingQueue<>(limits.maxQueuedTasks());
        this.executor = new ThreadPoolExecutor(limits.maxConcurrentTasks(), limits.maxConcurrentTasks(), 30,
                TimeUnit.SECONDS, queue, Thread.ofPlatform().name("task-", 0).daemon().factory());
        this.executor.allowCoreThreadTimeOut(true);
    }

    public SseEmitter start(Duration timeout, java.util.function.Consumer<Channel> work) {
        SseEmitter emitter = new SseEmitter(timeout.toMillis());
        EmitterChannel channel = new EmitterChannel(emitter);
        emitter.onTimeout(channel::cancel);
        emitter.onError(e -> channel.cancel());
        Map<String, String> context = MDC.getCopyOfContextMap();
        Locale locale = LocaleContextHolder.getLocale();
        try {
            executor.execute(() -> run(work, emitter, channel, context, locale));
        } catch (RejectedExecutionException e) {
            throw DomainException.limit("too-many-tasks", "Too many operations are running. Try again shortly.");
        }
        ScheduledFuture<?> beat = heartbeat.scheduleWithFixedDelay(channel::beat, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS,
                TimeUnit.SECONDS);
        emitter.onCompletion(() -> {
            beat.cancel(false);
            channel.cancel();
        });
        return emitter;
    }

    private static void run(java.util.function.Consumer<Channel> work, SseEmitter emitter, EmitterChannel channel,
                            Map<String, String> context, Locale locale) {
        if (context != null) {
            MDC.setContextMap(context);
        }
        LocaleContextHolder.setLocale(locale);
        try {
            if (!channel.cancelled()) {
                work.accept(channel);
            }
        } catch (CancellationException e) {
            LOG.debug("Streamed task cancelled by the client");
        } catch (DomainException e) {
            channel.trySend("error", Map.of("code", e.code(), "detail", String.valueOf(e.getMessage())));
        } catch (RuntimeException e) {
            LOG.error("Streamed task failed", e);
            channel.trySend("error", Map.of("code", "internal-error", "detail", "Unexpected error"));
        } finally {
            emitter.complete();
            LocaleContextHolder.resetLocaleContext();
            MDC.clear();
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
        heartbeat.shutdownNow();
    }

    private static final class EmitterChannel implements Channel {
        private final SseEmitter emitter;
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private volatile Runnable action = () -> { };

        private EmitterChannel(SseEmitter emitter) {
            this.emitter = emitter;
        }

        @Override
        public void send(String event, Object data) {
            if (cancelled.get() || !trySend(event, data)) {
                throw new CancellationException();
            }
        }

        private boolean trySend(String event, Object data) {
            try {
                emitter.send(SseEmitter.event().name(event).data(data));
                return true;
            } catch (IOException | IllegalStateException e) {
                cancel();
                return false;
            }
        }

        private void beat() {
            try {
                emitter.send(SseEmitter.event().comment(""));
            } catch (IOException | IllegalStateException e) {
                cancel();
            }
        }

        @Override
        public boolean cancelled() {
            return cancelled.get();
        }

        @Override
        public void onCancel(Runnable newAction) {
            this.action = newAction;
            if (cancelled.get()) {
                newAction.run();
            }
        }

        private void cancel() {
            if (cancelled.compareAndSet(false, true)) {
                action.run();
            }
        }
    }
}
