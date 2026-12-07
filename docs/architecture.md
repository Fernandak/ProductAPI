# ProductAPI — arquitetura e limites / Architecture and boundaries

Proposta DEC-013, baseada no SHA `f7ab30a320b88805327d7f0e089d70af7b56fd9e` (PR #7). Não descreve uma release publicada. / Proposed architecture, not a published release.

## Componentes / Components

```mermaid
flowchart LR
    Client[HTTP client] --> MVC[ProductController]
    MVC --> SVC[ProductServiceImpl]
    SVC --> FEIGN[ProductFeignClient]
    FEIGN -->|HTTP JSON| UP[DummyJSON or configured upstream]
    FEIGN -. failure .-> ERR[UpstreamExceptionHandler]
    SVC -. invalid result .-> ERR
    ERR -->|Sanitized ProblemDetail| Client
```

| Camada / Layer | Responsabilidade / Responsibility |
| --- | --- |
| Controller | Rotas HTTP e respostas / HTTP routes and responses |
| Service | Orquestração e verificação de presença do resultado / Orchestration and result presence checks |
| Feign | Integração HTTP, timeouts e política sem retries / HTTP integration, timeouts and no retries |
| DTO / ProductList | Representação JSON e envelope de listagem / JSON representation and list envelope |
| Exception handler | Tradução de erros externos sem expor corpo upstream / Sanitized upstream error mapping |

## Contratos HTTP / HTTP contracts

| API | Upstream | Sucesso / Success |
| --- | --- | --- |
| GET /products | GET /products | 200, array de produtos / product array |
| GET /products/{id} | GET /products/{id} | 200, produto / product |
| POST /products/add | POST /products/add | 200, produto / product |
| PUT /products/{id} | PUT /products/{id} | 200, produto / product |
| DELETE /products/{id} | DELETE /products/{id} | 200, produto / product |

```mermaid
sequenceDiagram
    participant C as Client
    participant A as ProductAPI
    participant U as Upstream
    C->>A: PUT /products/{id} + JSON
    A->>U: PUT /products/{id} + JSON
    alt Valid response
        U-->>A: 2xx + product
        A-->>C: 200 + product
    else Timeout
        A-->>C: 504 sanitized ProblemDetail
    else Invalid response
        A-->>C: 502 sanitized ProblemDetail
    end
```

## Decisões / Decisions

- Java 17, Spring Boot 4.0.10, Spring Cloud 2025.1.5; OpenFeign mantido para preservar o contrato. / OpenFeign retained to preserve the contract.
- Sem banco local ou garantia de persistência no DummyJSON; mutações simuladas não constituem CRUD durável. / No local database or durable CRUD guarantee.
- Timeout de conexão 2 s e leitura 5 s por padrão; sem retries automáticos. Um timeout de escrita pode ter resultado desconhecido. / Default connect/read timeouts 2s/5s; no automatic retries. Mutation outcomes may be unknown.
- Primitivos ausentes/nulos e campos adicionais preservam compatibilidade Jackson anterior. Validação completa de esquema não implementada. / Legacy Jackson compatibility retained; full schema validation not implemented.
- Escritas exigem token Bearer externo; leituras permanecem públicas. / Writes require an external bearer token; reads remain public. See [mutation boundary](mutation-boundary.md).
- Sem armazenamento de idempotência ou reconciliação. Observação e propagação W3C locais, sem exportação externa por padrão. / No idempotency store or reconciliation; local observations and W3C propagation, no external export by default. See [observability](observability.md).

## Verificação / Verification

`mvn clean test` usa WireMock nos testes de integração. A CI resolve dependências em cache descartável e executa testes offline em namespace apenas loopback, sem credenciais ou upstream real. / CI resolves dependencies in a disposable cache and runs tests offline with loopback only. See [CI baseline](ci-baseline.md), [dependency audit](dependency-modernization.md) and [resilience contract](upstream-resilience.md).

Artefatos Maven em `target/` são gerados localmente e não versionados; a CI verifica o índice Git e a regra de ignore. O histórico anterior é preservado. / Generated Maven artifacts are not tracked; CI checks the Git index and ignore rule. History remains intact.
