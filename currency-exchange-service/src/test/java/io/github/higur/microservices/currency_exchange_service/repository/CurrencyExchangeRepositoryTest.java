package io.github.higur.microservices.currency_exchange_service.repository;

import io.github.higur.microservices.currency_exchange_service.entities.CurrencyExchange;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class CurrencyExchangeRepositoryTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private CurrencyExchangeRepository repository;

    @Test
    void shouldFindExchangeByFromAndTo() {
        entityManager.persist(new CurrencyExchange(20001L, "BRL", "USD", new BigDecimal("0.19")));
        entityManager.flush();
        entityManager.clear();

        CurrencyExchange result = repository.findByFromAndTo("BRL", "USD");

        assertNotNull(result);
        assertEquals(20001L, result.getId());
        assertEquals(0, new BigDecimal("0.19").compareTo(result.getConversionMultiple()));
    }

    @Test
    void shouldReturnNullWhenCurrencyPairDoesNotExist() {
        CurrencyExchange result = repository.findByFromAndTo("XXX", "YYY");

        assertNull(result);
    }
}