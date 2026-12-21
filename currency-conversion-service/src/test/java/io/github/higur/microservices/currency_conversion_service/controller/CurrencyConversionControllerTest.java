package io.github.higur.microservices.currency_conversion_service.controller;

import io.github.higur.microservices.currency_conversion_service.entities.CurrencyConversion;
import io.github.higur.microservices.currency_conversion_service.proxy.CurrencyConversionProxy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ExtendWith(MockitoExtension.class)
class CurrencyConversionControllerTest {

    @Mock
    private CurrencyConversionProxy proxy;

    private MockRestServiceServer server;

    private CurrencyConversionController controller;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        controller = new CurrencyConversionController(proxy, builder);
    }

    @Test
    void shouldCalculateTotalAmountUsingFeignProxy() {
        stubExchangeResponse();

        CurrencyConversion result = controller.calculateCurrencyConversionFeign(
                "USD", "INR", new BigDecimal("10"));

        assertEquals(10001L, result.getId());
        assertEquals(0, new BigDecimal("650.00").compareTo(result.getTotalCalculatedAmount()));
        assertEquals("8000 Feign", result.getEnvironment());
        verify(proxy).retrieveExchangeValue("USD", "INR");
    }

    @Test
    void shouldCalculateTotalAmountForFractionalQuantity() {
        stubExchangeResponse();

        CurrencyConversion result = controller.calculateCurrencyConversionFeign(
                "USD", "INR", new BigDecimal("2.5"));

        assertEquals(0, new BigDecimal("162.50").compareTo(result.getTotalCalculatedAmount()));
    }

    @Test
    void shouldCalculateTotalAmountUsingRestClient() {
        server.expect(requestTo("http://currency-exchange-service/currency-exchange/from/USD/to/INR"))
                .andRespond(withSuccess("""
                        {
                          "id": 10001,
                          "from": "USD",
                          "to": "INR",
                          "conversionMultiple": 65.00,
                          "environment": "8000"
                        }
                        """, MediaType.APPLICATION_JSON));

        CurrencyConversion result = controller.calculateCurrencyConversion(
                "USD", "INR", new BigDecimal("10"));

        assertEquals(10001L, result.getId());
        assertEquals(0, new BigDecimal("650.00").compareTo(result.getTotalCalculatedAmount()));
        assertEquals("8000 Rest Client", result.getEnvironment());
        server.verify();
    }

    private void stubExchangeResponse() {
        CurrencyConversion exchange = new CurrencyConversion(
                10001L, "USD", "INR", null, new BigDecimal("65.00"), null, "8000");
        when(proxy.retrieveExchangeValue("USD", "INR")).thenReturn(exchange);
    }
}