package br.com.desafio.checkout.bff.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.desafio.checkout.bff.TestcontainersConfiguration;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.TestSocketUtils;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Observabilidade de ponta a ponta (PRD RF-42, RF-43 e Objectives → segurança de dados), com a
 * aplicação inteira sobre PostgreSQL, RabbitMQ e Redis reais:
 *
 * <ul>
 *   <li>o mesmo {@code correlationId} aparece nos logs JSON da requisição HTTP e do listener, e o
 *       trace continua do HTTP para o AMQP;
 *   <li>PAN e CVV nunca aparecem no log, nem com o Spring MVC e o AMQP em {@code DEBUG};
 *   <li>{@code /actuator/prometheus} expõe as métricas de negócio e as embutidas;
 *   <li>{@code /actuator/health} fica {@code DOWN} com o circuit breaker de um upstream aberto.
 * </ul>
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
    properties = {
      "mocks.enabled=true",
      "checkout.payment.sweeper.enabled=false",
      "checkout.payment.outbox.enabled=false",
      "checkout.payment.gateway.min-latency=50ms",
      "checkout.payment.gateway.max-latency=100ms",
      // Diagnóstico ligado: mesmo assim, nenhum dado de cartão pode chegar ao log.
      "logging.level.org.springframework.web=DEBUG",
      // ...exceto o RestClient do próprio teste, que faz o papel do frontend e loga o corpo
      // enviado.
      // O BFF só usa RestClient com os serviços de catálogo, sem dados de cartão.
      "logging.level.org.springframework.web.client=INFO",
      "logging.level.org.springframework.amqp=DEBUG",
      "logging.level.org.springframework.modulith=DEBUG"
    })
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class ObservabilityIT {

  private static final String CREDIT = "Cartão de Crédito";
  private static final String PIX = "Pix";

  /** Valores improváveis em qualquer outra linha de log. */
  private static final String APPROVED_PAN = "4242424242424242";

  private static final String REJECTED_PAN = "5555555555554444";
  private static final String CVV = "8317";

  private static final Duration PAYMENT_SLO = Duration.ofSeconds(5);
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @DynamicPropertySource
  static void serverPort(DynamicPropertyRegistry registry) {
    int port = TestSocketUtils.findAvailableTcpPort();
    registry.add("server.port", () -> port);
  }

  @Value("${local.server.port}")
  int port;

  @Autowired CircuitBreakerRegistry circuitBreakers;

  // ---------------------------------------------------------------- logs (RF-43)

  @Test
  void correlationIdFollowsThePaymentFromHttpToTheListener(CapturedOutput output) {
    String correlationId = "obs-" + UUID.randomUUID();
    UUID cartId = preCheckout("premium");

    EntityExchangeResult<String> accepted =
        checkout(cartId, CREDIT, card(APPROVED_PAN, "12/40"), correlationId);
    assertThat(accepted.getStatus().value()).isEqualTo(202);
    assertThat(accepted.getResponseHeaders().getFirst(CorrelationIdFilter.HEADER))
        .isEqualTo(correlationId);

    await()
        .atMost(PAYMENT_SLO)
        .untilAsserted(() ->
            assertThat(logLines(output, correlationId))
                .anySatisfy(line -> assertThat(message(line)).startsWith("Pagamento aprovado")));

    List<JsonNode> lines = logLines(output, correlationId);
    JsonNode http = single(lines, "Checkout iniciado");
    JsonNode listener = single(lines, "Pagamento aprovado");
    // Thread da requisição e thread do listener, com o mesmo correlationId e o mesmo carrinho
    assertThat(http.get("process").get("thread").get("name").asString())
        .isNotEqualTo(listener.get("process").get("thread").get("name").asString());
    assertThat(http.get("cartId").asString()).isEqualTo(cartId.toString());
    assertThat(listener.get("cartId").asString()).isEqualTo(cartId.toString());
    // Trace HTTP → AMQP → listener
    assertThat(http.get("traceId").asString()).isNotBlank();
    assertThat(listener.get("traceId").asString()).isEqualTo(http.get("traceId").asString());
    assertThat(listener.get("spanId").asString()).isNotEqualTo(http.get("spanId").asString());
  }

  @Test
  void generatedCorrelationIdIsReturnedAndLogged(CapturedOutput output) {
    EntityExchangeResult<String> result =
        client()
            .post()
            .uri("/operations/pre-checkout")
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"products\": [{\"slug\": \"inexistente\"}]}")
            .exchange()
            .returnResult(String.class);

    String correlationId = result.getResponseHeaders().getFirst(CorrelationIdFilter.HEADER);
    assertThat(result.getStatus().value()).isEqualTo(422);
    assertThat(correlationId).isNotBlank();
    // WARN do erro de negócio, com o id gerado
    assertThat(logLines(output, correlationId))
        .anySatisfy(line -> {
          assertThat(line.get("log").get("level").asString()).isEqualTo("WARN");
          assertThat(message(line)).contains("PRODUCT_NOT_FOUND");
        });
  }

  // ---------------------------------------------------------------- dados de cartão

  @Test
  void cardDataNeverReachesTheLogs(CapturedOutput output) {
    String correlationId = "pan-" + UUID.randomUUID();
    UUID cartId = preCheckout("familia");

    // Recusado na validação (validade vencida): o número vai no corpo rejeitado
    assertThat(checkout(cartId, CREDIT, card(REJECTED_PAN, "01/20"), null).getStatus().value())
        .isEqualTo(422);
    // Aceito e processado de ponta a ponta
    assertThat(
            checkout(cartId, CREDIT, card(APPROVED_PAN, "12/40"), correlationId)
                .getStatus()
                .value())
        .isEqualTo(202);
    await()
        .atMost(PAYMENT_SLO)
        .untilAsserted(() ->
            assertThat(logLines(output, correlationId))
                .anySatisfy(line -> assertThat(message(line)).startsWith("Pagamento aprovado")));

    String logs = output.getAll();
    assertThat(logs).contains("Checkout iniciado").doesNotContain(APPROVED_PAN, REJECTED_PAN);
    assertThat(Pattern.compile("(?<![0-9A-Za-z])" + CVV + "(?![0-9A-Za-z])").matcher(logs).find())
        .as("CVV no log")
        .isFalse();
  }

  // ---------------------------------------------------------------- métricas

  @Test
  void prometheusExposesTheBusinessAndBuiltInMetrics() {
    UUID cartId = preCheckout("basico");
    assertThat(
            client()
                .post()
                .uri("/operations/pre-checkout")
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"products\": [{\"slug\": \"inexistente\"}]}")
                .exchange()
                .returnResult(String.class)
                .getStatus()
                .value())
        .isEqualTo(422);
    assertThat(checkout(cartId, PIX, null, null).getStatus().value()).isEqualTo(202);
    await()
        .atMost(PAYMENT_SLO)
        .untilAsserted(() ->
            assertThat(scrape())
                .anyMatch(line ->
                    line.startsWith("checkout_payment_result_total{")
                        && line.contains("method=\"PIX\"")
                        && line.contains("status=\"APROVADO\"")
                        && line.contains("reason=\"NONE\"")));

    List<String> metrics = scrape();

    assertThat(metrics)
        .anyMatch(series("checkout_precheckout_total", "outcome=\"success\""))
        .anyMatch(series("checkout_precheckout_total", "outcome=\"PRODUCT_NOT_FOUND\""))
        .anyMatch(series("checkout_errors_total", "errorCode=\"PRODUCT_NOT_FOUND\""))
        .anyMatch(series("checkout_payment_requested_total", "method=\"PIX\""))
        .anyMatch(series("checkout_payment_duration_seconds_count", "method=\"PIX\""))
        .anyMatch(series("checkout_payment_duration_seconds_bucket", "le=\"5.0\""))
        .anyMatch(line -> line.startsWith("checkout_outbox_pending "))
        .anyMatch(series("http_server_requests_seconds_count", "uri=\"/operations/pre-checkout\""))
        .anyMatch(series("cache_gets_total", "cache=\"products\""))
        .anyMatch(line -> line.startsWith("rabbitmq_"))
        .anyMatch(line -> line.startsWith("hikaricp_connections"))
        .anyMatch(series("resilience4j_circuitbreaker_state", "name=\"products\""));
  }

  // ---------------------------------------------------------------- health (RF-42)

  @Test
  void healthGoesDownWhileAnUpstreamCircuitIsOpen() {
    JsonNode up = health("/actuator/health", 200);
    assertThat(up.get("status").asString()).isEqualTo("UP");
    JsonNode components = up.get("components");
    assertThat(components.propertyNames()).contains("db", "rabbit", "redis", "upstreams");
    assertThat(components.get("upstreams").get("components").propertyNames())
        .containsExactlyInAnyOrder("products", "paymentMethods");

    CircuitBreaker products = circuitBreakers.circuitBreaker("products");
    products.transitionToOpenState();
    try {
      JsonNode down = health("/actuator/health", 503);
      assertThat(down.get("status").asString()).isEqualTo("DOWN");
      JsonNode upstreams = down.get("components").get("upstreams");
      assertThat(upstreams.get("status").asString()).isEqualTo("DOWN");
      assertThat(upstreams.get("components").get("products").get("status").asString())
          .isEqualTo("DOWN");
      assertThat(upstreams.get("components").get("paymentMethods").get("status").asString())
          .isEqualTo("UP");

      // Probes separadas: o upstream fora não reinicia nem tira a instância do balanceamento
      assertThat(health("/actuator/health/liveness", 200).get("status").asString()).isEqualTo("UP");
      assertThat(health("/actuator/health/readiness", 200).get("status").asString())
          .isEqualTo("UP");
    } finally {
      products.reset();
    }

    assertThat(health("/actuator/health", 200).get("status").asString()).isEqualTo("UP");
  }

  // ---------------------------------------------------------------- apoio

  private RestTestClient client() {
    return RestTestClient.bindToServer().baseUrl("http://127.0.0.1:" + port).build();
  }

  private UUID preCheckout(String slug) {
    EntityExchangeResult<String> result =
        client()
            .post()
            .uri("/operations/pre-checkout")
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"products\": [{\"slug\": \"%s\"}]}".formatted(slug))
            .exchange()
            .returnResult(String.class);
    assertThat(result.getStatus().value()).as(result.getResponseBody()).isEqualTo(201);
    return UUID.fromString(JSON.readTree(result.getResponseBody()).get("cartId").asString());
  }

  private EntityExchangeResult<String> checkout(
      UUID cartId, String method, String cardJson, String correlationId) {
    String body =
        """
        {"cartId": "%s", "paymentMethod": {"name": "%s"%s}}\
        """
            .formatted(cartId, method, cardJson == null ? "" : ", \"card\": " + cardJson);
    RestTestClient.RequestBodySpec request =
        client().post().uri("/operations/checkout").contentType(MediaType.APPLICATION_JSON);
    if (correlationId != null) {
      request.header(CorrelationIdFilter.HEADER, correlationId);
    }
    return request.body(body).exchange().returnResult(String.class);
  }

  private static String card(String pan, String expiry) {
    return """
    {"holderName": "Ana Souza", "number": "%s", "expiry": "%s", "cvv": "%s"}\
    """
        .formatted(pan, expiry, CVV);
  }

  private List<String> scrape() {
    EntityExchangeResult<String> result =
        client().get().uri("/actuator/prometheus").exchange().returnResult(String.class);
    assertThat(result.getStatus().value()).isEqualTo(200);
    return result.getResponseBody().lines().filter(line -> !line.startsWith("#")).toList();
  }

  private static java.util.function.Predicate<String> series(String name, String label) {
    return line -> line.startsWith(name + "{") && line.contains(label);
  }

  private JsonNode health(String path, int expectedStatus) {
    EntityExchangeResult<String> result =
        client().get().uri(path).exchange().returnResult(String.class);
    assertThat(result.getStatus().value()).as(result.getResponseBody()).isEqualTo(expectedStatus);
    return JSON.readTree(result.getResponseBody());
  }

  /** Linhas JSON (ECS) do log com o {@code correlationId} informado. */
  private static List<JsonNode> logLines(CapturedOutput output, String correlationId) {
    return output
        .getAll()
        .lines()
        .filter(line -> line.startsWith("{") && line.contains(correlationId))
        .map(JSON::readTree)
        .filter(node -> correlationId.equals(text(node, "correlationId")))
        .toList();
  }

  private static JsonNode single(List<JsonNode> lines, String messagePrefix) {
    List<JsonNode> matching =
        lines.stream().filter(line -> message(line).startsWith(messagePrefix)).toList();
    assertThat(matching).as("log '%s'", messagePrefix).hasSize(1);
    return matching.getFirst();
  }

  private static String message(JsonNode line) {
    return text(line, "message");
  }

  private static String text(JsonNode node, String field) {
    JsonNode value = node.get(field);
    return value == null ? "" : value.asString();
  }
}
