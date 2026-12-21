package io.github.higur.microservices.currency_conversion_service.controller;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class CircuitBreakerControllerTest {

    @Test
    void shouldReturnFallbackResponse() {
        CircuitBreakerController controller = new CircuitBreakerController(RestClient.builder());

        String result = controller.hardcodedResponse(new RuntimeException("sample-api-unavailable"));

        assertEquals("fallback-response", result);
    }
}
