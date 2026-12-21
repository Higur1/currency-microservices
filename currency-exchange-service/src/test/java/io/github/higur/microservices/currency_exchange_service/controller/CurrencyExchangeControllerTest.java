package io.github.higur.microservices.currency_exchange_service.controller;

import io.github.higur.microservices.currency_exchange_service.entities.CurrencyExchange;
import io.github.higur.microservices.currency_exchange_service.repository.CurrencyExchangeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class CurrencyExchangeControllerTest {

    @Mock
    private CurrencyExchangeRepository repository;

    @Mock
    private Environment environment;

    @InjectMocks
    private CurrencyExchangeController controller;

    @Test
    void shouldReturnExchangeValueWithEnvironmentPort() {
        CurrencyExchange exchange = new CurrencyExchange(10001L, "USD", "INR", new BigDecimal("65.00"));
        when(repository.findByFromAndTo("USD", "INR")).thenReturn(exchange);
        when(environment.getProperty("local.server.port")).thenReturn("8000");

        CurrencyExchange result = controller.retrieveExchangeValue("USD", "INR");

        assertEquals(10001L, result.getId());
        assertEquals("USD", result.getFrom());
        assertEquals("INR", result.getTo());
        assertEquals(0, new BigDecimal("65.00").compareTo(result.getConversionMultiple()));
        assertEquals("8000", result.getEnvironment());
    }

    @Test
    void shouldThrowExceptionWhenCurrencyPairNotFound() {
        when(repository.findByFromAndTo("USD", "XXX")).thenReturn(null);

        RuntimeException exception = assertThrows(RuntimeException.class, () -> controller.retrieveExchangeValue("USD", "XXX"));

        assertEquals("Unable to Find data forUSD to XXX", exception.getMessage());
    }
}
