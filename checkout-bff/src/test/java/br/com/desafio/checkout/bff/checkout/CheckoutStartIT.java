package br.com.desafio.checkout.bff.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.bff.MutableClock;
import br.com.desafio.checkout.bff.MutableClockConfiguration;
import br.com.desafio.checkout.bff.TestcontainersConfiguration;
import br.com.desafio.checkout.bff.error.ErrorResponseSchema;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonAssert;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.util.TestSocketUtils;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Parte síncrona do checkout de ponta a ponta: pré-checkout real (mocks HTTP + Redis) → {@code POST
 * /operations/checkout} → caso de uso transacional → PostgreSQL + outbox. Usa os padrões de
 * configuração (Luhn ligado, simulação desligada) e um {@link MutableClock} para expirar carrinhos.
 *
 * <p>O listener do RabbitMQ e a varredura de tentativas presas ficam desligados: a tentativa
 * permanece {@code PROCESSANDO} e o carrinho {@code PROCESSING}, e o que se verifica é o estado
 * gravado na transação do checkout. O processamento assíncrono é coberto pelo {@code
 * CheckoutFlowIT}.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
    properties = {
      "mocks.enabled=true",
      "spring.rabbitmq.listener.simple.auto-startup=false",
      "checkout.payment.sweeper.enabled=false",
      "checkout.payment.outbox.enabled=false"
    })
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, MutableClockConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class CheckoutStartIT {

  private static final String CREDIT = "Cartão de Crédito";
  private static final String DEBIT = "Cartão de Débito";
  private static final String PIX = "Pix";
  private static final String APPROVED_PAN = "4242424242424242";
  private static final String DECLINED_PAN = "4000000000000002";
  private static final String CVV = "9731";
  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** Porta escolhida quando o contexto sobe; {@code clients.*.base-url} usa {@code server.port}. */
  @DynamicPropertySource
  static void serverPort(DynamicPropertyRegistry registry) {
    int port = TestSocketUtils.findAvailableTcpPort();
    registry.add("server.port", () -> port);
  }

  @Value("${local.server.port}")
  int port;

  @Autowired DataSource dataSource;
  @Autowired MutableClock clock;

  private RestTestClient client;
  private JdbcTemplate jdbc;

  @BeforeEach
  void setUp() {
    client = RestTestClient.bindToServer().baseUrl("http://127.0.0.1:" + port).build();
    jdbc = new JdbcTemplate(dataSource);
  }

  @AfterEach
  void resetClock() {
    clock.reset();
  }

  // ---------------------------------------------------------------- sucesso (RF-18)

  @Test
  void cardCheckoutIsAcceptedAndStartsAProcessingAttempt() {
    UUID cartId = preCheckout("premium");

    Response response = checkout(cartId, CREDIT, card(APPROVED_PAN));

    assertThat(response.status()).isEqualTo(202);
    JsonAssert.comparator(JsonCompareMode.STRICT)
        .assertIsMatch(
            """
            {"cartId": "%s", "status": "PROCESSANDO"}\
            """
                .formatted(cartId),
            response.body());
    assertThat(response.location()).isEqualTo("/operations/checkout/" + cartId);
    assertThat(response.retryAfter()).isEqualTo("1");

    assertThat(cartStatus(cartId)).isEqualTo("PROCESSING");
    Map<String, Object> attempt = singleAttempt(cartId);
    assertThat(attempt.get("status")).isEqualTo("PROCESSANDO");
    assertThat(attempt.get("method")).isEqualTo(CREDIT);
    assertThat(attempt.get("last_digits")).isEqualTo("4242");
    assertThat(attempt.get("amount")).isEqualTo(new BigDecimal("39.90"));
    assertThat(attempt.get("currency")).isEqualTo("BRL");

    // Outbox: o PaymentRequested foi gravado no registry junto com a tentativa (RF-26).
    JsonNode event = outboxEvent(cartId);
    assertThat(event.get("attemptId").asString()).isEqualTo(attempt.get("id").toString());
    assertThat(event.get("lastDigits").asString()).isEqualTo("4242");
    assertThat(event.get("hint").asString()).isEqualTo("NONE");
  }

  @Test
  void pixCheckoutIsAcceptedWithoutLastDigits() {
    UUID cartId = preCheckout("basico", "familia");

    Response response = checkout(cartId, PIX, null);

    assertThat(response.status()).isEqualTo(202);
    assertThat(response.json().get("status").asString()).isEqualTo("PROCESSANDO");
    Map<String, Object> attempt = singleAttempt(cartId);
    assertThat(attempt.get("method")).isEqualTo(PIX);
    assertThat(attempt.get("last_digits")).isNull();
    assertThat(attempt.get("amount")).isEqualTo(new BigDecimal("79.80"));
  }

  @Test
  void simulationHeaderIsIgnoredWhileTheFlagIsOff() {
    UUID cartId = preCheckout("premium");

    EntityExchangeResult<String> result =
        client
            .post()
            .uri("/operations/checkout")
            .contentType(MediaType.APPLICATION_JSON)
            .header("X-Payment-Simulation", "DECLINE")
            .body(body(cartId, PIX, null))
            .exchange()
            .returnResult(String.class);

    assertThat(result.getStatus().value()).isEqualTo(202);
    // O evento que segue para o gateway não carrega o gatilho de recusa.
    assertThat(outboxEvent(cartId).get("hint").asString()).isEqualTo("NONE");
  }

  @Test
  void rejectedCheckoutRecordsNoEvent() {
    UUID cartId = preCheckout("premium");

    assertError(checkout(cartId, "Boleto", null), 422, "PAYMENT_METHOD_NOT_ALLOWED");

    assertThat(outboxEventCount(cartId)).isZero();
  }

  // ---------------------------------------------------------------- erros síncronos

  @Test
  void unknownCartIsCartNotFound() {
    UUID unknown = UUID.randomUUID();

    Response response = checkout(unknown, CREDIT, card(APPROVED_PAN));

    assertError(response, 404, "CART_NOT_FOUND");
    assertThat(response.json().get("cartId").asString()).isEqualTo(unknown.toString());
    assertThat(attemptCount(unknown)).isZero();
  }

  @Test
  void expiredCartIsCartExpired() {
    UUID cartId = preCheckout("premium");
    clock.advance(Duration.ofMinutes(30).plusSeconds(1));

    Response response = checkout(cartId, CREDIT, card(APPROVED_PAN));

    assertError(response, 410, "CART_EXPIRED");
    assertThat(cartStatus(cartId)).isEqualTo("OPEN");
    assertThat(attemptCount(cartId)).isZero();
  }

  @Test
  void methodOutsideTheCartIsNotAllowed() {
    UUID cartId = preCheckout("premium");

    Response response = checkout(cartId, "Boleto", null);

    assertError(response, 422, "PAYMENT_METHOD_NOT_ALLOWED");
    assertThat(attemptCount(cartId)).isZero();
  }

  @Test
  void pixWithCardIsInvalidRequest() {
    UUID cartId = preCheckout("premium");

    Response response = checkout(cartId, PIX, card(APPROVED_PAN));

    assertError(response, 400, "INVALID_REQUEST");
    assertThat(attemptCount(cartId)).isZero();
  }

  @Test
  void challengeExampleCardFailsLuhnByDefault() {
    UUID cartId = preCheckout("premium");

    Response response = checkout(cartId, CREDIT, card("4111111111114242"));

    assertError(response, 422, "INVALID_CARD_DATA");
    assertThat(attemptCount(cartId)).isZero();
  }

  @Test
  void paidCartIsCartAlreadyPaid() {
    UUID cartId = preCheckout("premium");
    jdbc.update("update cart set status = 'PAID' where id = ?", cartId);

    Response response = checkout(cartId, DEBIT, card(APPROVED_PAN));

    assertError(response, 409, "CART_ALREADY_PAID");
    assertThat(response.json().get("displayType").asString()).isEqualTo("BLOCK");
    assertThat(attemptCount(cartId)).isZero();
  }

  @Test
  void secondCheckoutOnTheSameCartIsPaymentInProgress() {
    UUID cartId = preCheckout("premium");
    assertThat(checkout(cartId, PIX, null).status()).isEqualTo(202);

    Response second = checkout(cartId, CREDIT, card(APPROVED_PAN));

    assertError(second, 409, "PAYMENT_IN_PROGRESS");
    assertThat(attemptCount(cartId)).isEqualTo(1);
  }

  // ---------------------------------------------------------------- concorrência (RF-17)

  @Test
  void concurrentCheckoutsForTheSameCartStartExactlyOnePayment() throws Exception {
    UUID cartId = preCheckout("premium");
    int requests = 10;
    CountDownLatch start = new CountDownLatch(1);
    List<Future<Response>> futures = new ArrayList<>();

    try (ExecutorService pool = Executors.newFixedThreadPool(requests)) {
      for (int i = 0; i < requests; i++) {
        futures.add(
            pool.submit(() -> {
              start.await();
              return checkout(cartId, CREDIT, card(APPROVED_PAN));
            }));
      }
      start.countDown();

      List<Response> responses = new ArrayList<>();
      for (Future<Response> future : futures) {
        responses.add(future.get(30, TimeUnit.SECONDS));
      }

      assertThat(responses).filteredOn(r -> r.status() == 202).hasSize(1);
      List<Response> rejected = responses.stream().filter(r -> r.status() != 202).toList();
      assertThat(rejected).hasSize(requests - 1);
      rejected.forEach(r -> assertError(r, 409, "PAYMENT_IN_PROGRESS"));
    }

    Integer active =
        jdbc.queryForObject(
            "select count(*) from payment_attempt"
                + " where cart_id = ? and status in ('PROCESSANDO', 'APROVADO')",
            Integer.class,
            cartId);
    assertThat(active).isEqualTo(1);
    assertThat(attemptCount(cartId)).isEqualTo(1);
    assertThat(cartStatus(cartId)).isEqualTo("PROCESSING");
  }

  // ---------------------------------------------------------------- dados sensíveis (RF-25/26)

  @Test
  void neitherPanNorCvvIsPersistedOrLogged(CapturedOutput output) {
    UUID credit = preCheckout("premium");
    UUID debit = preCheckout("familia");
    assertThat(checkout(credit, CREDIT, card(APPROVED_PAN)).status()).isEqualTo(202);
    assertThat(checkout(debit, DEBIT, card(DECLINED_PAN)).status()).isEqualTo(202);
    // Falha de validação e corpo truncado também não podem vazar o cartão
    checkout(preCheckout("basico"), CREDIT, card("4242424242424241"));
    postRaw(body(debit, CREDIT, card(APPROVED_PAN)).replace("}}", ""));

    assertThat(singleAttempt(credit).get("last_digits")).isEqualTo("4242");
    assertThat(singleAttempt(debit).get("last_digits")).isEqualTo("0002");

    List<Map<String, Object>> columns =
        jdbc.queryForList(
            "select table_name, column_name from information_schema.columns"
                + " where table_schema = 'public'"
                + " and data_type in ('text', 'character varying', 'character')");
    assertThat(columns).isNotEmpty();
    assertThat(columns)
        .extracting(c -> ((String) c.get("column_name")).toLowerCase())
        .noneMatch(name -> name.contains("cvv") || name.contains("pan") || name.contains("number"));
    for (Map<String, Object> column : columns) {
      String table = (String) column.get("table_name");
      String name = (String) column.get("column_name");
      Integer leaks =
          jdbc.queryForObject(
              "select count(*) from \"%s\" where \"%s\" like ? or \"%s\" like ? or trim(\"%s\") = ?"
                  .formatted(table, name, name, name),
              Integer.class,
              "%" + APPROVED_PAN + "%",
              "%" + DECLINED_PAN + "%",
              CVV);
      assertThat(leaks).as("PAN/CVV em %s.%s", table, name).isZero();
    }

    assertThat(output.getAll())
        .doesNotContain(APPROVED_PAN, DECLINED_PAN, "4242424242424241", "\"cvv\"");
  }

  // ---------------------------------------------------------------- apoio

  private UUID preCheckout(String... slugs) {
    StringBuilder json = new StringBuilder("{\"products\": [");
    for (int i = 0; i < slugs.length; i++) {
      json.append(i == 0 ? "" : ", ").append("{\"slug\": \"").append(slugs[i]).append("\"}");
    }
    EntityExchangeResult<String> result =
        client
            .post()
            .uri("/operations/pre-checkout")
            .contentType(MediaType.APPLICATION_JSON)
            .body(json.append("]}").toString())
            .exchange()
            .returnResult(String.class);
    assertThat(result.getStatus().value()).as(result.getResponseBody()).isEqualTo(201);
    return UUID.fromString(JSON.readTree(result.getResponseBody()).get("cartId").asString());
  }

  private Response checkout(UUID cartId, String method, String cardJson) {
    return postRaw(body(cartId, method, cardJson));
  }

  private Response postRaw(String json) {
    EntityExchangeResult<String> result =
        client
            .post()
            .uri("/operations/checkout")
            .contentType(MediaType.APPLICATION_JSON)
            .body(json)
            .exchange()
            .returnResult(String.class);
    HttpHeaders headers = result.getResponseHeaders();
    return new Response(
        result.getStatus().value(),
        result.getResponseBody(),
        headers.getFirst(HttpHeaders.LOCATION),
        headers.getFirst(HttpHeaders.RETRY_AFTER));
  }

  private static String card(String number) {
    return """
    {"holderName": "Ana Souza", "number": "%s", "expiry": "12/28", "cvv": "%s"}\
    """
        .formatted(number, CVV);
  }

  private static String body(UUID cartId, String method, String cardJson) {
    return """
    {"cartId": "%s", "paymentMethod": {"name": "%s"%s}}\
    """
        .formatted(cartId, method, cardJson == null ? "" : ", \"card\": " + cardJson);
  }

  private static void assertError(Response response, int status, String errorCode) {
    assertThat(response.status()).as(response.body()).isEqualTo(status);
    assertThat(response.json().get("errorCode").asString()).isEqualTo(errorCode);
    ErrorResponseSchema.assertValid(response.body());
  }

  private String cartStatus(UUID cartId) {
    return jdbc.queryForObject("select status from cart where id = ?", String.class, cartId);
  }

  private int attemptCount(UUID cartId) {
    Integer count =
        jdbc.queryForObject(
            "select count(*) from payment_attempt where cart_id = ?", Integer.class, cartId);
    return count == null ? 0 : count;
  }

  private Map<String, Object> singleAttempt(UUID cartId) {
    return jdbc.queryForMap(
        "select id, status, method, last_digits, amount, trim(currency) as currency"
            + " from payment_attempt where cart_id = ?",
        cartId);
  }

  /** O {@code PaymentRequested} gravado no registry do Spring Modulith para o carrinho. */
  private JsonNode outboxEvent(UUID cartId) {
    String serialized =
        jdbc.queryForObject(
            "select serialized_event from event_publication where serialized_event like ?",
            String.class,
            "%" + cartId + "%");
    return JSON.readTree(serialized);
  }

  private int outboxEventCount(UUID cartId) {
    Integer count =
        jdbc.queryForObject(
            "select count(*) from event_publication where serialized_event like ?",
            Integer.class,
            "%" + cartId + "%");
    return count == null ? 0 : count;
  }

  private record Response(int status, String body, String location, String retryAfter) {

    JsonNode json() {
      return JSON.readTree(body);
    }
  }
}
