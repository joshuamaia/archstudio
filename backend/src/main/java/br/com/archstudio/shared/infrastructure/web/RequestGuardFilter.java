package br.com.archstudio.shared.infrastructure.web;

import br.com.archstudio.shared.infrastructure.configuration.ArchStudioProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * First line of defence of a local single-user application: correlation id, security headers, payload size, and
 * protection against other web pages driving the local API (cross-origin writes and DNS rebinding).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestGuardFilter extends OncePerRequestFilter {

    static final String CORRELATION_HEADER = "X-Correlation-Id";
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9-]{8,64}");

    private final ArchStudioProperties.Web web;

    RequestGuardFilter(ArchStudioProperties properties) {
        this.web = properties.web();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String received = request.getHeader(CORRELATION_HEADER);
        String correlationId = received != null && SAFE_ID.matcher(received).matches()
                ? received : UUID.randomUUID().toString();
        MDC.put("correlationId", correlationId);
        request.setAttribute(CORRELATION_HEADER, correlationId);
        response.setHeader(CORRELATION_HEADER, correlationId);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "no-referrer");
        try {
            if (!web.allowedHosts().contains(host(request))) {
                reject(response, 403, "host-not-allowed", "Host header is not allowed");
            } else if (isCrossOrigin(request)) {
                reject(response, 403, "origin-not-allowed", "Origin is not allowed");
            } else if (request.getContentLengthLong() > web.maxRequestBytes()) {
                reject(response, 413, "payload-too-large", "Request body exceeds the configured limit");
            } else if (request.getContentLengthLong() < 0 && request.getHeader("Transfer-Encoding") != null) {
                reject(response, 411, "length-required", "Content-Length is required");
            } else {
                chain.doFilter(request, response);
            }
        } finally {
            MDC.remove("correlationId");
        }
    }

    /** Host without port. Health probes may omit the name and use an IP address, which is covered by the allow list. */
    private static String host(HttpServletRequest request) {
        return request.getServerName();
    }

    private boolean isCrossOrigin(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        if (origin == null || web.allowedOrigins().contains(origin)) {
            return false;
        }
        String host = request.getHeader("Host");
        return !origin.equals("http://" + host) && !origin.equals("https://" + host);
    }

    private static void reject(HttpServletResponse response, int status, String code, String detail) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.getWriter().write("{\"type\":\"about:blank\",\"status\":%d,\"code\":\"%s\",\"detail\":\"%s\"}"
                .formatted(status, code, detail));
    }
}
