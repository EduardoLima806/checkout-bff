# BFF de Checkout de Assinatura

Backend for Frontend do checkout de assinatura: monta o carrinho (**pré-checkout**), valida e inicia o pagamento simulado (**checkout**) e devolve o resultado (**consulta de status**), sempre no formato exato de cada tela — pagamento, sucesso e erro. Toda falha exibível sai no mesmo objeto `frontendError`, então a tela de erro é dirigida pelo backend.

Stack: Java 21 · Spring Boot 4.1 · PostgreSQL 17 · RabbitMQ 4 · Redis 8 · Spring Modulith (outbox) · springdoc-openapi · Testcontainers.

- [Subir em 1 comando](#como-subir)
- [Simular cada cenário](#como-simular-cada-cenário)
- [Tabela de erros](#tabela-de-erros)
- [Decisões e desvios conscientes](#decisões-e-desvios-conscientes)

---

## Visão geral

O projeto é um monorepo Maven em **arquitetura hexagonal**. O BFF compila só contra o núcleo; a infraestrutura entra em runtime por auto-configuração. ArchUnit e o escopo das dependências Maven impedem que essa fronteira se perca.

```
                    ┌──────────────────────────── checkout-bff (app Spring Boot) ──────────────────────┐
  frontend ──HTTP──▶│ controllers /operations/** · DTOs · FrontendErrorCatalog · OpenAPI · validação    │
                    └───────────────┬──────────────────────────────────────────────────────────────────┘
                                    │ compile (portas de entrada)
                    ┌───────────────▼─────────────── checkout-core (Java puro) ─────────────────────────┐
                    │ domínio (Cart, PaymentAttempt, Money) · casos de uso · portas · BusinessError     │
                    └───────────────▲──────────────────────────────────────────────────────────────────┘
                                    │ implementa as portas de saída (runtime)
  ┌─────────────────────────────────┴──────────── checkout-integration (auto-config) ───────────────────┐
  │ JPA + Flyway (PostgreSQL) · outbox Modulith → RabbitMQ · listener idempotente · gateway simulado     │
  │ clientes HTTP de produtos e meios de pagamento (timeout, retry, circuit breaker, cache Redis)        │
  └──────────────────────────────────────────┬──────────────────────────────────────────────────────────┘
                                             │ HTTP real
                    ┌────────────────────────▼─────── external-mocks (auto-config, mocks.enabled) ───────┐
                    │ GET /mock/products · GET /mock/payment-methods (catálogo fixo, latência/falha)   │
                    └───────────────────────────────────────────────────────────────────────────────────┘
```

| Módulo | Responsabilidade |
|---|---|
| `checkout-core` | Domínio, regras e casos de uso. Sem Spring. |
| `checkout-integration` | Adapters: persistência, clientes HTTP com resiliência e cache, eventos, consumidor RabbitMQ, gateway simulado. |
| `checkout-bff` | Camada web: contratos com o frontend, catálogo de erros, OpenAPI, observabilidade. |
| `external-mocks` | Serviços simulados de produtos e de meios de pagamento, consumidos por HTTP real. |

**Fluxo do pagamento**

1. `POST /operations/pre-checkout` busca produtos e meios de pagamento (cache Redis de 10 min) e cria o carrinho (expira em 30 min).
2. `POST /operations/checkout` valida tudo de forma síncrona. Na mesma transação, cria a tentativa `PROCESSANDO` e grava o evento `PaymentRequested` no outbox. Responde `202`.
3. O outbox publica o evento no RabbitMQ depois do commit. O consumidor simula a cobrança (300–800 ms) e finaliza a tentativa como `APROVADO` ou `RECUSADO`.
4. `GET /operations/checkout/{cartId}` devolve `PROCESSANDO`, o contrato de sucesso ou o `frontendError`.

O número completo do cartão e o CVV **nunca** saem da requisição: o BFF extrai os últimos 4 dígitos e descarta o resto. Não há coluna, campo de evento, chave de cache ou log com esses dados.

## Pré-requisitos

| Para | Precisa de |
|---|---|
| Subir a aplicação | Docker com Compose v2 (Docker Desktop, OrbStack, Colima…). Nada mais: o build Java roda dentro da imagem. |
| Rodar o smoke | `bash`, `curl` e `jq` |
| Rodar os testes | JDK 21 ou mais novo e Docker (o Testcontainers sobe PostgreSQL, RabbitMQ e Redis) |

Portas usadas no host: `8080` (API), `15672` (RabbitMQ UI) e, no perfil de observabilidade, `9090` (Prometheus) e `3000` (Grafana). Para trocar, copie `.env.example` para `.env` e ajuste.

## Como subir

```bash
docker compose up --build
```

É o único comando necessário. O Compose sobe PostgreSQL, RabbitMQ e Redis, espera cada um ficar saudável e só então inicia a API (perfil `docker`, com os serviços simulados e a simulação de recusa ligados). O primeiro build baixa as dependências Maven e leva alguns minutos; os seguintes usam cache.

A API está pronta quando `http://localhost:8080/actuator/health/readiness` responde `{"status":"UP"}`.

Em outro terminal, confira todos os cenários de uma vez:

```bash
./scripts/smoke.sh
```

Saída esperada (resumida):

```
▶ Sucesso com cartão de crédito (4242424242424242)
  ✔ HTTP 201 — pré-checkout
  ...
▶ Pagamento duplicado (5 cliques simultâneos em pagar)
  ✔ exatamente 1 × 202 e 4 × 409 (PAYMENT_IN_PROGRESS)
  ...
45 verificações em ~9s — todas OK.
```

O script sai com código diferente de zero se qualquer verificação divergir. Use `BASE_URL=http://outro-host:8080 ./scripts/smoke.sh` para apontar para outro endereço.

**Observabilidade (opcional):**

```bash
docker compose --profile observability up --build
```

Adiciona Prometheus e Grafana com o dashboard **Checkout BFF** já provisionado (página inicial do Grafana, acesso de leitura sem login).

**Parar e limpar:** `docker compose down` (mantém o banco) ou `docker compose down -v` (apaga o volume do PostgreSQL).

### Links

| O quê | URL |
|---|---|
| Swagger UI (3 endpoints, exemplo de cada erro) | http://localhost:8080/swagger-ui.html |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |
| Health (db, rabbit, redis, upstreams) | http://localhost:8080/actuator/health |
| Métricas Prometheus | http://localhost:8080/actuator/prometheus |
| RabbitMQ UI (usuário e senha `checkout`) | http://localhost:15672 |
| Prometheus (perfil `observability`) | http://localhost:9090 |
| Grafana (perfil `observability`, admin/`admin`) | http://localhost:3000 |

## Como rodar os testes

```bash
./mvnw verify
```

Roda Spotless (formatação), testes unitários (Surefire, `*Test`), testes de integração com Testcontainers (Failsafe, `*IT`), ArchUnit e o JaCoCo (mínimo de 80% de linhas no `checkout-core`). O Docker precisa estar rodando.

| Comando | O que faz |
|---|---|
| `./mvnw test` | Só testes unitários (sem Docker). |
| `./mvnw verify -DskipITs` | Tudo, menos os testes de integração (sem Docker). Ver [`docs/desktop.md`](docs/desktop.md) para uso offline. |
| `./mvnw -pl checkout-bff -am verify` | Só o BFF. Use sempre `-am`: sem ele o Maven pega jars antigos dos outros módulos no `~/.m2`. |
| `./mvnw spotless:apply` | Formata o código (Google Java Format). |
| `./mvnw -pl checkout-core -am test -Dtest='Interleaving*,InMemoryDatabase*'` | Explora todas as ordens de checkout, processamento e varredura de tentativas presas e imprime cada cobrança dupla encontrada, passo a passo (~1 min). |

Relatórios de cobertura: `*/target/site/jacoco/index.html`.

## Como simular cada cenário

Os cenários abaixo estão prontos em dois formatos:

- `scripts/smoke.sh` — executa e verifica todos de uma vez;
- `docs/checkout.http` — requisições para rodar uma a uma no HTTP Client do IntelliJ (guarda o `cartId` automaticamente).

### Dados de teste

| Para | Use |
|---|---|
| Planos (slugs) | `basico` (R$ 19,90), `premium` (R$ 39,90), `familia` (R$ 59,90) |
| Meios de pagamento | `Cartão de Crédito`, `Cartão de Débito`, `Pix` (exatamente como o pré-checkout devolve) |
| Cartão **aprovado** | `4242424242424242` — qualquer nome, validade futura (`12/30`) e CVV de 3 ou 4 dígitos |
| Cartão **recusado** | `400000000002` — todo cartão válido com final `0002` é recusado. Número fictício de 12 dígitos, curto demais para ser um Visa real |
| Pix **aprovado** | `{"name": "Pix"}`, sem `card` |
| Pix **recusado** | o mesmo corpo com o header `X-Payment-Simulation: DECLINE` |

> [!WARNING]
> **O cartão do exemplo do desafio (`4111111111114242`) é recusado com `422 INVALID_CARD_DATA`.**
> Ele não passa no algoritmo de Luhn, que a API valida antes de qualquer cobrança (PRD RF-15).
> Use `4242424242424242` (aprova) ou `400000000002` (recusa).
> Para aceitar o número do PDF, desligue o Luhn:
> `CHECKOUT_CARD_LUHN_CHECK_ENABLED=false docker compose up --build`
> (ou `checkout.card.luhn-check-enabled=false` fora do Docker). As demais validações continuam ativas.

O header `X-Payment-Simulation` só tem efeito com `checkout.simulation.enabled=true`, ligado nos perfis `dev` e `docker`. Fora deles é ignorado, e o Pix é sempre aprovado.

### Passo a passo com curl

**1. Pré-checkout** — `201 Created`

```bash
curl -s -X POST http://localhost:8080/operations/pre-checkout \
  -H 'Content-Type: application/json' \
  -d '{"products": [{"slug": "premium"}]}'
```

```json
{
  "cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10",
  "products": [
    {
      "slug": "premium",
      "name": "Premium",
      "description": "Todo o catálogo em até 2 telas simultâneas, com qualidade Full HD e sem anúncios.",
      "price": 39.90,
      "currency": "BRL"
    }
  ],
  "paymentMethods": [{"name": "Cartão de Crédito"}, {"name": "Cartão de Débito"}, {"name": "Pix"}]
}
```

Para os próximos passos, guarde o `cartId`:

```bash
CART_ID=$(curl -s -X POST http://localhost:8080/operations/pre-checkout \
  -H 'Content-Type: application/json' -d '{"products": [{"slug": "premium"}]}' | jq -r .cartId)
```

**2a. Checkout com cartão** — `202 Accepted`, com `Location` e `Retry-After: 1`

```bash
curl -si -X POST http://localhost:8080/operations/checkout \
  -H 'Content-Type: application/json' \
  -d '{"cartId": "'"$CART_ID"'", "paymentMethod": {"name": "Cartão de Crédito",
       "card": {"holderName": "Ana Souza", "number": "4242424242424242", "expiry": "12/30", "cvv": "123"}}}'
```

```json
{"cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10", "status": "PROCESSANDO"}
```

Para a **recusa**, troque o número por `400000000002`.

**2b. Checkout com Pix** — `202 Accepted`

```bash
curl -s -X POST http://localhost:8080/operations/checkout \
  -H 'Content-Type: application/json' \
  -d '{"cartId": "'"$CART_ID"'", "paymentMethod": {"name": "Pix"}}'
```

Para a **recusa de Pix**, acrescente `-H 'X-Payment-Simulation: DECLINE'`.

**3. Consulta de status** — repita até sair de `PROCESSANDO` (em geral menos de 1 s)

```bash
curl -s http://localhost:8080/operations/checkout/$CART_ID
```

Aprovado com cartão (`200`):

```json
{
  "cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10",
  "status": "APROVADO",
  "paidAt": "2026-11-20T16:00:00Z",
  "payment": {"method": "Cartão de Crédito", "lastDigits": "4242", "amount": 39.90, "currency": "BRL"},
  "products": [{"slug": "premium", "name": "Premium", "price": 39.90}]
}
```

Aprovado com Pix: `payment.lastDigits` dá lugar a `payment.pixCode`, um código simulado no formato do BR Code, com CRC16 válido. Não é pagável:

```json
"payment": {
  "method": "Pix",
  "pixCode": "00020101021226490014br.gov.bcb.pix0127pagamentos@checkout.example520400005303986540539.905802BR5920CHECKOUT ASSINATURAS6009SAO PAULO62360532588f9d0528ea4ed8aa4889e9089b3b556304FC6C",
  "amount": 39.90,
  "currency": "BRL"
}
```

Recusado (`422`):

```json
{
  "displayType": "BLOCK",
  "errorCode": "PAYMENT_DECLINED",
  "cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10",
  "frontendError": {
    "code": "P-1001",
    "title": "Pagamento não aprovado",
    "description": "Não foi possível concluir o pagamento. Tente novamente ou escolha outro meio.",
    "primaryButton": {"label": "Tentar novamente", "url": "RETRY"},
    "secondaryButton": {"label": "Trocar meio de pagamento", "url": "/checkout/pagamento"}
  }
}
```

Depois de uma recusa, o **mesmo carrinho** aceita um novo checkout, com o mesmo meio ou com outro, até expirar.

### Outros cenários

| Cenário | Como reproduzir | Resultado |
|---|---|---|
| Pagamento duplicado | Dois `POST /operations/checkout` seguidos (ou simultâneos) no mesmo carrinho | 1 × `202`; os demais `409 PAYMENT_IN_PROGRESS`. Uma única cobrança. |
| Pagar carrinho já aprovado | Novo checkout depois do `APROVADO` | `409 CART_ALREADY_PAID` |
| Carrinho inexistente | `cartId` que não veio do pré-checkout, ex.: `00000000-0000-4000-8000-000000000000` | `404 CART_NOT_FOUND` |
| Carrinho expirado | Suba com `CHECKOUT_CART_TTL=10s docker compose up -d`, faça o pré-checkout e espere 10 s antes do checkout | `410 CART_EXPIRED` |
| Status sem checkout | `GET` de um carrinho recém-criado | `409 CHECKOUT_NOT_STARTED` |
| Slug inválido | `{"products": [{"slug": "ouro"}]}` | `422 PRODUCT_NOT_FOUND` (carrinho não é criado) |
| Lista vazia ou slug repetido | `{"products": []}` | `400 INVALID_REQUEST` |
| Meio fora do carrinho | `{"name": "Boleto"}` | `422 PAYMENT_METHOD_NOT_ALLOWED` |
| Pix com cartão | `{"name": "Pix", "card": {...}}` | `400 INVALID_REQUEST` |
| Cartão inválido | Luhn, validade vencida, CVV fora de 3–4 dígitos ou nome vazio | `422 INVALID_CARD_DATA` |
| Serviço externo fora | Suba com `MOCKS_FAILURE_RATE=1.0 docker compose up -d` e esvazie o cache (`docker compose exec redis redis-cli FLUSHALL`) | `503 SERVICE_UNAVAILABLE` no pré-checkout |

## Fluxo de polling recomendado (frontend)

1. `POST /operations/checkout` → `202` com `status: "PROCESSANDO"`. Um erro síncrono (`4xx`) é exibido na hora.
2. Exiba o estado de carregamento e consulte `GET /operations/checkout/{cartId}` (o header `Location`) a cada **1 s** (o header `Retry-After`).
3. Pare quando:
   - `200` com `status: "APROVADO"` → tela de sucesso;
   - qualquer `4xx`/`5xx` → tela de erro com o `frontendError` (em geral `422 PAYMENT_DECLINED`);
   - **15 tentativas** sem resultado → exiba um aviso local (`INTERVENTION`) e ofereça consultar de novo. O pagamento chega ao status final em até 5 s; uma mensagem perdida vira `RECUSADO` (timeout) em 2 min.

As respostas do `GET` têm `Cache-Control: no-store`. O header `X-Correlation-Id` (aceito ou gerado) volta em todas as respostas e acompanha o pagamento nos logs até o fim do processamento assíncrono.

## Tabela de erros

Todo erro tem o mesmo formato: `displayType`, `errorCode`, `cartId` (quando há carrinho) e `frontendError` (`code`, `title`, `description`, `primaryButton` e, quando faz sentido, `secondaryButton`). O Swagger traz o corpo completo de cada um.

| errorCode | HTTP | displayType | code | Quando |
|---|---|---|---|---|
| `INVALID_REQUEST` | 400 | INTERVENTION | P-1000 | JSON malformado, campos obrigatórios, lista vazia, slug repetido, Pix com cartão |
| `PAYMENT_DECLINED` | 422 | BLOCK | P-1001 | Cobrança recusada (cartão final `0002`, Pix com o header de recusa) |
| `PRODUCT_NOT_FOUND` | 422 | BLOCK | P-2001 | Slug fora do catálogo |
| `CART_NOT_FOUND` | 404 | BLOCK | P-2002 | `cartId` não criado no pré-checkout |
| `CART_EXPIRED` | 410 | BLOCK | P-2003 | Carrinho passou do tempo de vida (30 min) |
| `PAYMENT_METHOD_NOT_ALLOWED` | 422 | INTERVENTION | P-2004 | Meio não devolvido no pré-checkout do carrinho |
| `INVALID_CARD_DATA` | 422 | INTERVENTION | P-2005 | Luhn, validade, CVV ou titular inválidos |
| `CART_ALREADY_PAID` | 409 | BLOCK | P-2006 | Carrinho já aprovado |
| `PAYMENT_IN_PROGRESS` | 409 | INTERVENTION | P-2007 | Já há pagamento em processamento no carrinho |
| `CHECKOUT_NOT_STARTED` | 409 | INTERVENTION | P-2008 | Status consultado antes do checkout |
| `SERVICE_UNAVAILABLE` | 503 | BLOCK | P-9001 | Serviço de produtos ou de meios de pagamento fora do ar ou lento |
| `UNEXPECTED_ERROR` | 500 | BLOCK | P-9999 | Qualquer falha não prevista (sem detalhes internos na resposta) |

Nos botões, `url` é uma rota do frontend (`/planos`, `/checkout/pagamento`, `/checkout/sucesso`) ou uma ação: `RETRY` (repete a última ação) ou `DISMISS` (fecha o aviso e mantém a tela).

## Configuração

Principais propriedades (`checkout-bff/src/main/resources/application.yml`), sobrescrevíveis por variável de ambiente. No Docker, o `compose.yaml` repassa as que estão no `.env.example`; as outras podem ser acrescentadas em `services.app.environment`.

| Propriedade | Variável | Padrão | Efeito |
|---|---|---|---|
| `checkout.cart.ttl` | `CHECKOUT_CART_TTL` | `30m` | Tempo de vida do carrinho |
| `checkout.card.luhn-check-enabled` | `CHECKOUT_CARD_LUHN_CHECK_ENABLED` | `true` | Validação de Luhn do número do cartão |
| `checkout.simulation.enabled` | `CHECKOUT_SIMULATION_ENABLED` | `false` (`true` em `dev`/`docker`) | Aceita o header `X-Payment-Simulation` |
| `checkout.cache.ttl` | `CHECKOUT_CACHE_TTL` | `10m` | Cache de produtos e meios de pagamento |
| `checkout.payment.gateway.min-latency` / `max-latency` | `CHECKOUT_PAYMENT_GATEWAY_MIN_LATENCY` … | `300ms` / `800ms` | Latência da cobrança simulada |
| `clients.*.read-timeout` | `CLIENTS_PRODUCTS_READ_TIMEOUT` … | `1500ms` | Tempo-limite dos serviços externos |
| `mocks.latency` / `mocks.failure-rate` | `MOCKS_LATENCY` / `MOCKS_FAILURE_RATE` | `0ms` / `0.0` | Lentidão e falha dos serviços simulados |

Para rodar fora do Docker (com PostgreSQL, RabbitMQ e Redis locais): `./mvnw -pl checkout-bff -am spring-boot:run -Dspring-boot.run.profiles=dev`.

## Decisões e desvios conscientes

| Decisão | Por quê |
|---|---|
| **5xx para falhas de infraestrutura** (`SERVICE_UNAVAILABLE` 503, `UNEXPECTED_ERROR` 500) | O desafio pede 4xx para erros, mas essas falhas não são culpa do cliente. Um 4xx aqui faria proxies, retries automáticos, alertas e métricas de SLO tratarem uma queda nossa como erro do usuário. O **corpo é exatamente o mesmo `frontendError`**, então o frontend não precisa de nenhum tratamento especial (PRD RF-38). |
| **Checkout assíncrono com polling** (`202` + `GET`) | Desacopla a cobrança da requisição: retry, DLQ e reprocessamento sem segurar conexão. O `GET` devolve exatamente os contratos de sucesso e erro do desafio. SSE ou WebSocket complicariam o frontend sem ganho para um pagamento que termina em menos de 1 s. |
| **`frontendError` em vez de `ProblemDetail`** (RFC 9457) | O padrão Spring sugere `application/problem+json`, mas o desafio define o objeto `frontendError`. Expor um `ProblemDetail` com o `frontendError` como extensão mudaria o contrato, então foi rejeitado. |
| **Outbox com Spring Modulith** | O evento é gravado na mesma transação da tentativa e publicado depois do commit, com *publisher confirms*. Sem *dual-write*: se o RabbitMQ cair, o evento fica pendente e é reenviado. |
| **Anti-cobrança dupla em três camadas** | `SELECT … FOR UPDATE` no carrinho, carrinho no estado `PROCESSING` e um índice único parcial (`PROCESSANDO`/`APROVADO` por carrinho). O consumidor finaliza com `UPDATE … WHERE status = 'PROCESSANDO'`: mensagem repetida não altera nada. |
| **PAN e CVV descartados no BFF** | Segue a PCI-DSS (não armazenar dados sensíveis de autenticação) e a LGPD (minimização). O core só recebe o titular e os últimos 4 dígitos. |
| **Luhn ligado por padrão** | Validação realista. O custo é o cartão do PDF ser recusado, o que está documentado acima com o modo de desligar. |
| **Recusa de Pix por header** | Não altera o corpo do contrato e fica desligada fora de `dev`/`docker`. |
| **Serviços externos simulados via HTTP real** | Timeout, retry, circuit breaker e cache funcionam de verdade, inclusive nos testes com WireMock. |
| **Multi-módulo hexagonal** | A separação BFF / clientes / regra de negócio é imposta pelo compilador e pelo ArchUnit, não por convenção. |

### Riscos conhecidos e mitigação

- **Mensagem na DLQ** deixaria a tentativa em `PROCESSANDO`: uma varredura a cada 30 s marca como `RECUSADO` (timeout) as tentativas com mais de 2 min, e o carrinho volta a aceitar checkout.
- **Carrinho expira durante o processamento:** a tentativa já iniciada termina normalmente; a expiração só bloqueia novos checkouts.
- **Redis fora do ar:** o cache é ignorado (com log de aviso) e a requisição segue direto aos serviços externos.

## Estrutura do repositório

```
checkout-core/            domínio, casos de uso e portas
checkout-integration/     adapters (JPA, Flyway, RabbitMQ, Redis, clientes HTTP, gateway simulado)
checkout-bff/             app Spring Boot: controllers, erros, OpenAPI, observabilidade
external-mocks/           serviços simulados de produtos e meios de pagamento
observability/            Prometheus e Grafana (perfil observability)
scripts/smoke.sh          smoke/E2E da API (curl + jq)
docs/checkout.http        cenários para o HTTP Client da IDE
Dockerfile, compose.yaml  imagem multi-stage (usuário não-root) e stack completa
```
