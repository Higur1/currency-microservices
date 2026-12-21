# Currency Microservices: Spring Cloud na prática

![Java](https://img.shields.io/badge/Java-25-orange?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.0-6DB33F?logo=springboot&logoColor=white)
![Spring Cloud](https://img.shields.io/badge/Spring%20Cloud-2026.0.0--SNAPSHOT-6DB33F?logo=spring&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)
![Maven](https://img.shields.io/badge/Maven-Wrapper-C71A36?logo=apachemaven&logoColor=white)
[![CI](https://github.com/Higur1/currency-microservices/actions/workflows/ci.yml/badge.svg)](https://github.com/Higur1/currency-microservices/actions/workflows/ci.yml)

Projeto de estudo com uma **arquitetura de microsserviços** completa em Java, usando o ecossistema **Spring Cloud**. O domínio é simples de propósito (conversão de moedas) para que o foco fique no que importa: **como os serviços se descobrem, se comunicam, se protegem de falhas, são configurados por ambiente e observados**.

> A ideia deste README é mostrar **o que eu usei e como apliquei** cada tecnologia, com trechos do código real.

| Repositório | Conteúdo |
|---|---|
| [currency-microservices](https://github.com/Higur1/currency-microservices) (este) | Os serviços e o `docker-compose.yaml` |
| [currency-microservices-config-repo](https://github.com/Higur1/currency-microservices-config-repo) | Configurações lidas pelo Config Server, por serviço e por perfil |

---

## Sumário

- [Arquitetura](#arquitetura)
- [Os serviços](#os-serviços)
- [Tecnologias e como foram aplicadas](#tecnologias-e-como-foram-aplicadas)
- [Configuração centralizada por ambiente](#configuração-centralizada-por-ambiente)
- [Endpoints](#endpoints)
- [Como executar](#como-executar)
- [Experimentos para fazer](#experimentos-para-fazer)
- [Estrutura do repositório](#estrutura-do-repositório)
- [Detalhes interessantes](#detalhes-interessantes)
- [Testes](#testes)
- [Próximos passos](#próximos-passos)

---

## Arquitetura

```mermaid
flowchart LR
    Client(["Cliente / Browser"]) -->|":8765"| GW["API Gateway"]

    GW -->|"lb://currency-conversion-service"| CC["Currency Conversion :8100"]
    GW -->|"lb://currency-exchange-service"| CE["Currency Exchange :8000"]

    CC -->|"OpenFeign / RestClient + LoadBalancer"| CE
    CE --> DB[("H2 em memória")]

    EU{{"Naming Server - Eureka :8761"}}
    GW -.->|"consulta"| EU
    CC -.->|"registra / consulta"| EU
    CE -.->|"registra"| EU

    CS["Config Server :8888"]
    CC -.->|"configuração"| CS
    CE -.->|"configuração"| CS
    CS -->|"git clone"| GH[("GitHub: config-repo")]

    ZP["Zipkin :9411"]
    GW -.->|"traces"| ZP
    CC -.->|"traces"| ZP
    CE -.->|"traces"| ZP
```

**Fluxo de uma requisição:**

1. O cliente chama o **API Gateway** (`:8765`).
2. O Gateway casa o path com uma rota e usa o **Eureka** para descobrir onde o serviço está (`lb://nome-do-serviço`).
3. O **Currency Conversion** precisa da taxa de câmbio e chama o **Currency Exchange** pelo **nome lógico**, sem saber URL nem porta.
4. O Exchange busca a taxa no banco e responde, informando em qual porta rodou.
5. Todo o caminho é rastreado e enviado ao **Zipkin**.

Na inicialização, Exchange e Conversion também pedem suas configurações ao **Config Server**, que as lê de um repositório Git separado.

---

## Os serviços

| Serviço | Porta | Papel |
|---|---|---|
| `naming-server` | 8761 | Service Discovery (Eureka Server) |
| `spring-cloud-config-server` | 8888 | Entrega configurações lidas do Git, por serviço e perfil |
| `api-gateway` | 8765 | Ponto único de entrada, roteamento e filtros |
| `currency-exchange-service` | 8000 | Fornece a taxa de câmbio entre duas moedas (JPA + H2) |
| `currency-conversion-service` | 8100 | Calcula o valor convertido consumindo o Exchange |
| Zipkin | 9411 | Visualização de tracing distribuído |

---

## Tecnologias e como foram aplicadas

### Base: Java 25, Spring Boot 4 e Maven

- **Java 25** e **Spring Boot 4.2.0** em todos os módulos.
- **Maven Wrapper** (`mvnw`) em cada serviço, então não é preciso ter o Maven instalado.
- Os starters da linha 4.x são modulares (`spring-boot-starter-webmvc`, `spring-boot-starter-zipkin`, `spring-boot-h2console`...), então cada serviço carrega só o que usa.
- **Spring Boot DevTools** para reinício rápido no desenvolvimento.

### Spring Web MVC: APIs REST

Exchange e Conversion expõem endpoints com `@RestController` e `@GetMapping`, extraindo moedas e quantidade da URL com `@PathVariable`. Valores monetários usam `BigDecimal` (e não `double`) para evitar erros de arredondamento.

### Spring Data JPA + H2: persistência

- `CurrencyExchange` é uma `@Entity` e o repositório estende `JpaRepository`.
- Consulta **derivada do nome do método**: `findByFromAndTo(from, to)` gera o SQL sozinho.
- `from` e `to` são palavras reservadas do SQL, então as colunas foram mapeadas como `currency_from` e `currency_to`.
- Banco **H2 em memória**, populado por um `data.sql` (USD, EUR e AUD para INR).
- `spring.jpa.defer-datasource-initialization=true` faz o Hibernate criar as tabelas **antes** do `data.sql`.

### Eureka (Naming Server): Service Discovery

O `naming-server` é um **Eureka Server** (`@EnableEurekaServer`). Os demais serviços são **Eureka Clients**: ao subir, se registram pelo `spring.application.name` e passam a ser encontrados por esse nome, não por IP e porta.

```properties
# naming-server: ele é o registro, então não se registra em si mesmo
eureka.client.register-with-eureka=false
eureka.client.fetch-registry=false
```

O painel (`http://localhost:8761`) mostra todas as instâncias ativas.

### Spring Cloud Gateway: API Gateway

Construído sobre **WebFlux** (reativo). Usado de três formas:

**1. Rotas em código (`RouteLocator`)** com balanceamento via `lb://`:

```java
.route(p -> p.path("/currency-exchange/**").uri("lb://currency-exchange-service"))
.route(p -> p.path("/currency-conversion/**").uri("lb://currency-conversion-service"))
```

**2. Filtros de rota**: adicionar headers e **reescrever o path**, expondo uma URL "nova" que aponta para um endpoint existente:

```java
.route(p -> p.path("/currency-conversion-new/**")
        .filters(f -> f.rewritePath("/currency-conversion-new/?(?<segment>.*)",
                                    "/currency-conversion-feign/${segment}"))
        .uri("lb://currency-conversion-service"))
```

**3. Filtro global (`GlobalFilter`)**: o `LoggingFilter` registra o path de **toda** requisição que passa pelo Gateway, um bom ponto para depois plugar autenticação ou auditoria.

Além das rotas manuais, o **Discovery Locator** (`spring.cloud.gateway.server.webflux.discovery.locator.enabled=true`) cria rotas automáticas a partir do Eureka, no formato `/NOME-DO-SERVICO/...`.

### OpenFeign e RestClient: comunicação entre serviços

O Conversion chama o Exchange de **duas formas**, cada uma em um endpoint, para comparar.

**OpenFeign**: declara uma interface e o Feign gera a implementação:

```java
@FeignClient(name = "currency-exchange-service")
public interface CurrencyConversionProxy {
    @GetMapping("/currency-exchange/from/{from}/to/{to}")
    CurrencyConversion retrieveExchangeValue(@PathVariable String from, @PathVariable String to);
}
```

**RestClient com `@LoadBalanced`**: o cliente HTTP do Spring, com o builder balanceado:

```java
restClient.get()
    .uri("http://currency-exchange-service/currency-exchange/from/{from}/to/{to}", from, to)
    .retrieve()
    .body(CurrencyConversion.class);
```

Nos dois casos não há URL real: `currency-exchange-service` é o **ID do serviço no Eureka**, e o caminho depois dele é o `@GetMapping` do Exchange. O campo `environment` da resposta termina em `Feign` ou `Rest Client`, mostrando qual caminho foi usado.

### Spring Cloud LoadBalancer: balanceamento no cliente

Ao resolver `currency-exchange-service`, o Feign, o `RestClient` e o Gateway (`lb://`) consultam o Eureka, recebem a lista de instâncias e **distribuem as chamadas entre elas** (client-side load balancing).

Para enxergar isso, o Exchange devolve em `environment` a **porta em que aquela instância está rodando**. Subindo duas instâncias em portas diferentes, as respostas alternam entre elas.

### Spring Cloud Config: configuração centralizada

Um **Config Server** (`@EnableConfigServer`) lê as configurações de um repositório Git e as entrega aos serviços pelo nome e perfil. Exchange e Conversion são clientes:

```properties
spring.config.import=optional:configserver:http://localhost:8888
```

O `optional:` faz o serviço subir mesmo sem o servidor no ar. Detalhes na seção [Configuração centralizada por ambiente](#configuração-centralizada-por-ambiente).

### Resilience4j: tolerância a falhas

Integrado ao Spring Boot 4 por `resilience4j-spring-boot4` + `spring-boot-starter-aspectj` (necessário para as anotações funcionarem via AOP). O `CircuitBreakerController` é o laboratório: o endpoint `/sample-api` chama de propósito uma URL que não existe, para provocar falhas.

| Padrão | O que faz | Estado no projeto |
|---|---|---|
| **Retry** | Tenta de novo em caso de falha, com **backoff exponencial** | Ativo (`@Retry`). 3 tentativas por padrão, 5 no `dev`, 2 no `qa` |
| **Bulkhead** | Limita chamadas concorrentes para um recurso não derrubar o resto | Ativo (`@Bulkhead`). 10 por padrão, 5 no `qa` |
| **Circuit Breaker** | "Abre o circuito" quando a taxa de falha passa do limite e para de chamar o serviço com problema | Configurado no Config Server, anotação comentada para alternar entre experimentos |
| **Rate Limiter** | Limita quantas chamadas por período | Anotação comentada, sem configuração própria |

Tudo isso é configurado no **`config-repo`**, não no código. O `fallbackMethod` aponta para um método que devolve uma resposta padrão quando todas as tentativas falham. O endpoint `/actuator/circuitbreakers` mostra o estado dos circuitos.

### Actuator, Micrometer e Zipkin: observabilidade

- **Spring Boot Actuator** em todos os serviços.
- **Micrometer Observation + Tracing** geram `traceId` e `spanId` para cada requisição.
- **feign-micrometer** propaga o contexto de tracing nas chamadas Feign, então Gateway → Conversion → Exchange aparece como **um único trace**.
- **Zipkin** (`openzipkin/zipkin:2.23`) recebe os spans e mostra o caminho e o tempo gasto em cada serviço.
- O padrão de log inclui `[nome-do-serviço, traceId, spanId]` para correlacionar logs e traces.
- A **taxa de amostragem** vem do Config Server: 100% no `dev` e 10% no `qa`.

### Docker e Docker Compose

- As imagens são geradas **sem Dockerfile**, com **Cloud Native Buildpacks** pelo `spring-boot-maven-plugin`, nomeadas `higur/microservices-v1-<módulo>:0.0.1-SNAPSHOT`.
- O `docker-compose.yaml` sobe tudo numa rede própria (`currency-network`), com limite de memória por container.
- Dentro da rede Docker, `localhost` deixa de servir, então os endereços (Eureka, Zipkin, Config Server) e o **perfil ativo** são sobrescritos por **variáveis de ambiente**, graças ao *relaxed binding* do Spring, sem mexer nos `application.properties`:

```yaml
environment:
  EUREKA.CLIENT.SERVICEURL.DEFAULTZONE: http://naming-server:8761/eureka
  MANAGEMENT_TRACING_EXPORT_ZIPKIN_ENDPOINT: http://zipkin-service:9411/api/v2/spans
  SPRING_CONFIG_IMPORT: optional:configserver:http://spring-cloud-config-server:8888
  SPRING_PROFILES_ACTIVE: dev
```

---

## Configuração centralizada por ambiente

O repositório [`currency-microservices-config-repo`](https://github.com/Higur1/currency-microservices-config-repo) guarda **o que muda entre ambientes**. O Config Server junta os arquivos: o do perfil sobrescreve só as chaves que lista, e o resto vem do padrão.

| Arquivo | Vale para | Conteúdo |
|---|---|---|
| `application.properties` | todos os clientes | Amostragem de tracing: `1.0` |
| `application-qa.properties` | todos, no perfil `qa` | Amostragem de tracing: `0.1` |
| `currency-conversion-service.properties` | Conversion | Retry, Circuit Breaker e Bulkhead padrão |
| `currency-conversion-service-dev.properties` | Conversion em `dev` | Mais tolerante: 5 tentativas, falha em 70% |
| `currency-conversion-service-qa.properties` | Conversion em `qa` | Mais rígido: 2 tentativas, circuito aberto por 30s, bulkhead de 5 |
| `currency-exchange-service.properties` | Exchange | `show-sql` e H2 Console **desligados** |
| `currency-exchange-service-dev.properties` | Exchange em `dev` | `show-sql` e H2 Console **ligados** |

O padrão é o **seguro**: o que só ajuda a depurar (SQL no log, console do banco) fica ligado apenas no `dev`.

**O que fica no `application.properties` de cada serviço:** só o que ele precisa *antes* de falar com o Config Server (`spring.application.name`, `spring.config.import`, `server.port`, endereço do Eureka). O restante vem de lá.

Para conferir o que o servidor entrega a um serviço:

```
http://localhost:8888/currency-conversion-service/dev
http://localhost:8888/currency-exchange-service/qa
```

---

## Endpoints

### Direto nos serviços

| Serviço | URL |
|---|---|
| Exchange | `GET http://localhost:8000/currency-exchange/from/USD/to/INR` |
| Conversion (RestClient) | `GET http://localhost:8100/currency-conversion/from/USD/to/INR/quantity/10` |
| Conversion (Feign) | `GET http://localhost:8100/currency-conversion-feign/from/USD/to/INR/quantity/10` |
| Laboratório de resiliência | `GET http://localhost:8100/sample-api` |
| Circuit breakers | `GET http://localhost:8100/actuator/circuitbreakers` |
| Eureka (painel) | `http://localhost:8761` |
| Config Server | `http://localhost:8888/{serviço}/{perfil}` |
| Zipkin | `http://localhost:9411` |

Exemplo de resposta do Conversion:

```json
{
  "id": 10001,
  "from": "USD",
  "to": "INR",
  "quantity": 10,
  "conversionMultiple": 65,
  "totalCalculatedAmount": 650,
  "environment": "8000 Rest Client"
}
```

### Pelo API Gateway (porta 8765)

| Tipo de rota | URL |
|---|---|
| Rota manual | `http://localhost:8765/currency-exchange/from/USD/to/INR` |
| Rota manual | `http://localhost:8765/currency-conversion/from/USD/to/INR/quantity/10` |
| Rota com rewrite | `http://localhost:8765/currency-conversion-new/from/USD/to/INR/quantity/10` |
| Discovery Locator | `http://localhost:8765/CURRENCY-EXCHANGE-SERVICE/currency-exchange/from/USD/to/INR` |
| Discovery Locator | `http://localhost:8765/CURRENCY-CONVERSION-SERVICE/currency-conversion-feign/from/USD/to/INR/quantity/10` |
| Rota com header extra | `http://localhost:8765/get` (encaminha para httpbin.org adicionando headers) |

Moedas disponíveis nos dados de exemplo: `USD`, `EUR` e `AUD`, todas convertidas para `INR`.

---

## Como executar

### Pré-requisitos

- **JDK 25**
- **Docker** (para o Zipkin e/ou para rodar tudo pelo Compose)
- Acesso ao repositório `https://repo.spring.io/snapshot`, já que o projeto usa Spring Cloud `2026.0.0-SNAPSHOT` (configurado nos `pom.xml`)

> O Config Server lê o repositório de configurações **direto do GitHub**. Para alterar uma configuração, é preciso fazer `push` no `config-repo`.

### Opção 1: Rodando localmente

Suba **nesta ordem**, cada um em um terminal, dentro da pasta do serviço:

```bash
# 0. Zipkin (opcional, para tracing)
docker run -d -p 9411:9411 openzipkin/zipkin:2.23

# 1. Config Server
cd spring-cloud-config-server && ./mvnw spring-boot:run

# 2. Naming Server (Eureka)
cd naming-server && ./mvnw spring-boot:run

# 3. Currency Exchange (perfil dev)
cd currency-exchange-service && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

# 4. Currency Conversion (perfil dev)
cd currency-conversion-service && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

# 5. API Gateway
cd api-gateway && ./mvnw spring-boot:run
```

No Windows, use `mvnw.cmd` no lugar de `./mvnw`. Depois, abra `http://localhost:8761` e confirme que os serviços aparecem registrados. Sem perfil informado, os serviços usam só os arquivos padrão do `config-repo`.

### Opção 2: Docker Compose

Primeiro gere as imagens, uma vez por módulo:

```bash
cd spring-cloud-config-server  && ./mvnw spring-boot:build-image
cd naming-server               && ./mvnw spring-boot:build-image
cd currency-exchange-service   && ./mvnw spring-boot:build-image
cd currency-conversion-service && ./mvnw spring-boot:build-image
cd api-gateway                 && ./mvnw spring-boot:build-image
```

Depois, na raiz do repositório:

```bash
docker-compose up
```

Os serviços levam cerca de 30 segundos para se registrar no Eureka. Para trocar de ambiente, mude `SPRING_PROFILES_ACTIVE` (`dev` ou `qa`) no Compose e rode `docker-compose up -d` de novo.

---

## Experimentos para fazer

1. **Ver o load balancing:** suba uma segunda instância do Exchange em outra porta (`./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=8001`) e chame o Conversion várias vezes. O campo `environment` alterna entre `8000` e `8001`.
2. **Ver o Retry mudar por ambiente:** chame `/sample-api` com o perfil `dev` e conte as linhas `Sample api call received` no log: **5** tentativas, com intervalos crescentes. Com `qa`: **2**.
3. **Ver o Config Server por perfil:** compare `http://localhost:8888/currency-conversion-service/dev` e `.../qa`.
4. **Ver o H2 Console só no `dev`:** `http://localhost:8000/h2-console` abre no `dev` e dá 404 no `qa`. O mesmo vale para as linhas `Hibernate: select ...` no log.
5. **Ver o tracing distribuído:** faça uma chamada pelo Gateway e abra o Zipkin. O trace mostra Gateway → Conversion → Exchange.
6. **Ver a amostragem:** com `qa`, só cerca de 1 em cada 10 requisições aparece no Zipkin.
7. **Ver o rewrite de path:** compare `/currency-conversion-new/...` e `/currency-conversion-feign/...` pelo Gateway.
8. **Ver o Circuit Breaker abrindo:** descomente `@CircuitBreaker` no `CircuitBreakerController`, chame `/sample-api` repetidamente e acompanhe em `/actuator/circuitbreakers`.

---

## Estrutura do repositório

```
currency-microservices/
├── api-gateway/                    # Spring Cloud Gateway (WebFlux)
│   └── config/                     #   rotas (APIGatewayConfiguration) e LoggingFilter
├── currency-exchange-service/      # REST + JPA + H2
│   ├── controller/  entities/  repository/
│   └── resources/data.sql          #   carga inicial de taxas
├── currency-conversion-service/    # REST + Feign + RestClient + Resilience4j
│   ├── controller/                 #   conversão e laboratório de resiliência
│   ├── proxy/                      #   interface Feign
│   └── entities/  config/
├── naming-server/                  # Eureka Server
├── spring-cloud-config-server/     # Config Server (lê o config-repo no GitHub)
└── docker-compose.yaml             # Orquestração dos containers
```

---

## Detalhes interessantes

- **Nenhuma URL fixa entre serviços:** tudo é resolvido por nome lógico via Eureka. Mudar porta, escalar ou trocar de máquina não exige alterar código.
- **Um único ponto de entrada:** clientes conhecem só o Gateway; os serviços internos podem mudar sem afetar quem consome.
- **Mesmo artefato, vários ambientes:** o comportamento muda pelo perfil (`dev`/`qa`) e pelo `config-repo`, sem recompilar nem gerar nova imagem.
- **Configuração versionada à parte:** mudar um parâmetro de resiliência é um commit no `config-repo`, não um novo deploy do serviço.
- **`optional:configserver`:** o serviço sobe mesmo sem o Config Server, mas **ignora a configuração em silêncio**. Se o número de tentativas do Retry vier errado, é o primeiro lugar para olhar.
- **`No servers available for service: localhost`:** aparece no log do `/sample-api` e é esperado. Como o `RestClient` é `@LoadBalanced`, ele trata `localhost` como *nome de serviço* e falha no load balancer, antes mesmo de tentar a porta 8080.
- **Sem Dockerfile:** imagens geradas por Buildpacks, com camadas otimizadas e JVM configurada pelo próprio builder.
- **Observabilidade desde o início:** `traceId` e `spanId` nos logs e tracing em todos os serviços.

---

## Testes

Os serviços com lógica de negócio têm testes unitários e de repositório:

- **Exchange**: controller (sucesso e par de moedas inexistente) e repositório com `@DataJpaTest` em H2.
- **Conversion**: cálculo do total via Feign e via RestClient (interceptado com `MockRestServiceServer`), além do contrato do fallback de resiliência.

Para rodar a suíte de um serviço:

```bash
cd currency-exchange-service && ./mvnw test
cd currency-conversion-service && ./mvnw test
```

A mesma suíte roda automaticamente no GitHub Actions a cada push e pull request para a `main`, com um job por serviço.

---

## Próximos passos

- [ ] Health checks no Compose (`depends_on` com `condition: service_healthy`), para os clientes só subirem depois do Config Server pronto
- [ ] Tornar o API Gateway também cliente do Config Server
- [ ] Devolver **404** (e não 500) no Exchange quando a moeda não existe
- [ ] Testes de integração dos fluxos Gateway → Conversion → Exchange
- [x] Pipeline de CI com GitHub Actions (build e testes de cada módulo)
- [ ] Trocar H2 por PostgreSQL com container no Compose
- [ ] Autenticação no Gateway (Spring Security + JWT/OAuth2)
- [ ] Atualização de configuração sem reiniciar (`@RefreshScope` + `/actuator/refresh`)

---

## Autor

Feito por **[Higor Hungria](https://github.com/Higur1)**. Sugestões e issues são bem-vindas.
