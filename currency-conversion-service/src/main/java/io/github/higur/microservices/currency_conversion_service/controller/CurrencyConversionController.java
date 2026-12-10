package io.github.higur.microservices.currency_conversion_service.controller;

import io.github.higur.microservices.currency_conversion_service.entities.CurrencyConversion;
import io.github.higur.microservices.currency_conversion_service.proxy.CurrencyConversionProxy;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;

@RestController
public class CurrencyConversionController {

    private final CurrencyConversionProxy proxy;
    private final RestClient restClient;

    public CurrencyConversionController(CurrencyConversionProxy proxy, RestClient.Builder builder){
        this.proxy = proxy;
        this.restClient = builder.build();
    }

    @GetMapping("/currency-conversion/from/{from}/to/{to}/quantity/{quantity}")
    public CurrencyConversion calculateCurrencyConversion(
            @PathVariable String from,
            @PathVariable String to,
            @PathVariable BigDecimal quantity
            ){

        CurrencyConversion exchangeProxy = restClient.get()
                .uri("http://currency-exchange-service/currency-exchange/from/{from}/to/{to}", from, to)
                .retrieve()
                .body(CurrencyConversion.class);

        return new CurrencyConversion(
                exchangeProxy.getId(),
                from,
                to,
                quantity,
                exchangeProxy.getConversionMultiple(),
                quantity.multiply(exchangeProxy.getConversionMultiple()),
                exchangeProxy.getEnvironment() + " Rest Client"
        );
    }

    @GetMapping("/currency-conversion-feign/from/{from}/to/{to}/quantity/{quantity}")
    public CurrencyConversion calculateCurrencyConversionFeign(
            @PathVariable String from,
            @PathVariable String to,
            @PathVariable BigDecimal quantity
            ){
        CurrencyConversion currencyConversion = proxy.retrieveExchangeValue(from, to);

        return new CurrencyConversion(
                currencyConversion.getId(),
                from,
                to,
                quantity,
                currencyConversion.getConversionMultiple(),
                quantity.multiply(currencyConversion.getConversionMultiple()),
                currencyConversion.getEnvironment() + " Feign"
        );
    }
}
