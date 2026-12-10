package io.github.higur.microservices.currency_exchange_service.repository;

import io.github.higur.microservices.currency_exchange_service.entities.CurrencyExchange;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CurrencyExchangeRepository extends JpaRepository<CurrencyExchange, Long> {

    CurrencyExchange findByFromAndTo(String from, String to);
}
