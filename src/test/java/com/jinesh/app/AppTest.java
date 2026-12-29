package com.jinesh.app;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppTest {

    @Test
    void greetingIsNotBlank() {
        assertTrue(App.greeting().contains("DevSecOps"));
    }

    @Test
    void healthReportsUp() {
        assertEquals("{\"status\":\"UP\"}", App.healthJson());
    }

    @Test
    void metricsExposePrometheusCounters() {
        String metrics = App.metricsText();
        assertTrue(metrics.contains("app_requests_total"));
        assertTrue(metrics.contains("app_up 1"));
    }
}
