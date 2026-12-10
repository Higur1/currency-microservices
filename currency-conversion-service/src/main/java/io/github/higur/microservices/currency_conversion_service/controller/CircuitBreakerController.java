package io.github.higur.microservices.currency_conversion_service.controller;

import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

@RestController
public class CircuitBreakerController {

    private final Logger logger =
            LoggerFactory.getLogger(CircuitBreakerController.class);

    private final RestClient restClient;

    public CircuitBreakerController(RestClient.Builder builder) {
        this.restClient = builder.build();
    }

    @GetMapping("/sample-api")
    @Retry(name = "sample-api", fallbackMethod = "hardcodedResponse")
    //@CircuitBreaker(name = "sample-api", fallbackMethod = "hardcodedResponse")
    //@RateLimiter(name = "sample-api")
    @Bulkhead(name = "sample-api")
    public String sambleApi() {
        logger.info("Sample api call received");
        return restClient.get()
                .uri("http://localhost:8080/some-dummy-url")
                .retrieve()
                .body(String.class);
    }

    public String hardcodedResponse(Exception ex) {
        return "fallback-response";
    }
}
