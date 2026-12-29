package com.jinesh.app;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tiny dependency-free HTTP app used as the workload for the DevSecOps pipeline.
 *
 * Endpoints:
 *   GET /        -> greeting (JSON)
 *   GET /health  -> liveness/readiness probe target (JSON)
 *   GET /metrics -> Prometheus text exposition format
 *
 * Port comes from the PORT environment variable (default 8080).
 */
public final class App {

    static final AtomicLong REQUESTS = new AtomicLong();
    private static final long STARTED_AT = System.currentTimeMillis();

    private App() {
    }

    public static String greeting() {
        return "Hello from the DevSecOps CI/CD demo app!";
    }

    public static String healthJson() {
        return "{\"status\":\"UP\"}";
    }

    public static String metricsText() {
        long uptimeSeconds = (System.currentTimeMillis() - STARTED_AT) / 1000;
        return "# HELP app_requests_total Total HTTP requests served.\n"
                + "# TYPE app_requests_total counter\n"
                + "app_requests_total " + REQUESTS.get() + "\n"
                + "# HELP app_uptime_seconds Seconds since the app started.\n"
                + "# TYPE app_uptime_seconds gauge\n"
                + "app_uptime_seconds " + uptimeSeconds + "\n"
                + "# HELP app_up Whether the app is up (1 = up).\n"
                + "# TYPE app_up gauge\n"
                + "app_up 1\n";
    }

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", App::handle);
        server.setExecutor(Executors.newFixedThreadPool(4));
        server.start();
        System.out.println("devsecops-demo-app listening on port " + port);
    }

    private static void handle(HttpExchange exchange) throws IOException {
        REQUESTS.incrementAndGet();
        String path = exchange.getRequestURI().getPath();
        int status = 200;
        String contentType;
        String body;
        switch (path) {
            case "/" -> {
                contentType = "application/json";
                body = "{\"message\":\"" + greeting() + "\"}";
            }
            case "/health" -> {
                contentType = "application/json";
                body = healthJson();
            }
            case "/metrics" -> {
                contentType = "text/plain; version=0.0.4; charset=utf-8";
                body = metricsText();
            }
            default -> {
                status = 404;
                contentType = "application/json";
                body = "{\"error\":\"not found\"}";
            }
        }
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
