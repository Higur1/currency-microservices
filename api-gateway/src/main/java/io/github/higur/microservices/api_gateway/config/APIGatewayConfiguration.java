package io.github.higur.microservices.api_gateway.config;

import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class APIGatewayConfiguration {

    @Bean
    public RouteLocator gatewayRouter(RouteLocatorBuilder builder){
        return builder.routes()
                .route(path -> path.path("/get")
                        .filters(filter -> filter.addRequestHeader("MyHeader", "MyURI")
                                .addRequestHeader("Param", "MyValue"))
                        .uri("http://httpbin.org:80"))

                .route(p -> p.path("/currency-exchange/**")
                        .uri("lb://currency-exchange-service"))

                .route(p -> p.path("/currency-conversion/**")
                        .uri("lb://currency-conversion-service"))

                .route(p -> p.path("/currency-conversion-feign/**")
                        .uri("lb://currency-conversion-service"))

                .route(p -> p.path("/currency-conversion-new/**")
                        .filters(f -> f.rewritePath(
                                "/currency-conversion-new/?(?<segment>.*)",
                                "/currency-conversion-feign/${segment}"))
                        .uri("lb://currency-conversion-service"))
                .build();
    }
}
