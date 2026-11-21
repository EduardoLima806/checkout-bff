package br.com.desafio.checkout.bff.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import br.com.desafio.checkout.bff.ApplicationInstance;
import br.com.desafio.checkout.bff.TestcontainersConfiguration;
import br.com.desafio.checkout.bff.error.ErrorResponseSchema;
import br.com.desafio.checkout.core.port.in.ProcessPaymentUseCase;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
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
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fluxo completo e assíncrono do pagamento (PRD seções 3 e 4): pré-checkout → {@code POST
 * /operations/checkout} ({@code 202}) → outbox do Spring Modulith → RabbitMQ → listener → gateway
 * simulado → polling em {@code GET /operations/checkout/{cartId}} com Awaitility.
 *
 * <p>Simulação ligada (header {@code X-Payment-Simulation}). Latência mínima de 500 ms no gateway,
 * para que a primeira consulta logo após o {@code 202} veja {@code PROCESSANDO}. O {@link
 * CountingProcessPayment} conta as entregas de cada tentativa (reenvio e DLQ).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
    properties = {
      "mocks.enabled=true",
      "checkout.simulation.enabled=true",
      "checkout.payment.sweeper.enabled=false",
      "checkout.payment.outbox.enabled=false",
      "checkout.payment.gateway.min-latency=500ms",
      "checkout.payment.gateway.max-latency=800ms"
    })
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, CheckoutFlowIT.CountingConfiguration.class})
class CheckoutFlowIT {

  private static final String CREDIT = "Cartão de Crédito";
  private static final String DEBIT = "Cartão de Débito";
  private static final String PIX = "Pix";
  private static final String APPROVED_PAN = "4242424242424242";
  private static final String DECLINED_PAN = "4000000000000002";
  private static final String CVV = "9731";
  private static final String EXCHANGE = "checkout.payments";
  private static final String ROUTING_KEY = "payment.requested";
  private static final String DLQ = "checkout.payment.requested.dlq";
  private static final Duration PAYMENT_SLO = Duration.ofSeconds(5);
  private static final JsonMapper JSON = JsonMapper.builder().build();

  @DynamicPropertySource
  static void serverPort(DynamicPropertyRegistry registry) {
    int port = TestSocketUtils.findAvailableTcpPort();
    registry.add("server.port", () -> port);
  }

  @Value("${local.server.port}")
  int port;

  @Autowired DataSource dataSource;
  @Autowired RabbitTemplate rabbitTemplate;
  @Autowired AmqpAdmin amqpAdmin;
  @Autowired CountingProcessPayment deliveries;
  @Autowired PostgreSQLContainer postgres;
  @Autowired RabbitMQContainer rabbit;

  @Autowired
  @Qualifier("redisContainer")
  GenericContainer<?> redis;

  private JdbcTemplate jdbc;

  @BeforeEach
  void setUp() {
    jdbc = new JdbcTemplate(dataSource);
  }

  // ---------------------------------------------------------------- sucesso (RF-28 a RF-30)

  @Test
  void cardPaymentIsApprovedWithinTheSloWithTheSuccessContract() {
    Api api = api(port);
    UUID cartId = api.preCheckout("premium");
    Instant start = Instant.now();

    assertThat(api.checkout(cartId, CREDIT, card(APPROVED_PAN), null).status()).isEqualTo(202);

    Response processing = api.status(cartId);
    assertThat(processing.status()).isEqualTo(200);
    assertThat(processing.retryAfter()).isEqualTo("1");
    JsonAssert.comparator(JsonCompareMode.STRICT)
        .assertIsMatch(
            """
            {"cartId": "%s", "status": "PROCESSANDO"}\
            """
                .formatted(cartId),
            processing.body());

    Response result = api.awaitResult(cartId, PAYMENT_SLO);
    assertThat(Duration.between(start, Instant.now())).isLessThan(PAYMENT_SLO);
    assertThat(result.status()).as(result.body()).isEqualTo(200);
    assertThat(result.retryAfter()).isNull();
    String paidAt = result.json().get("paidAt").asString();
    assertThat(paidAt).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z");
    JsonAssert.comparator(JsonCompareMode.STRICT)
        .assertIsMatch(
            """
            {
              "cartId": "%s",
              "status": "APROVADO",
              "paidAt": "%s",
              "payment": {
                "method": "Cartão de Crédito",
                "lastDigits": "4242",
                "amount": 39.90,
                "currency": "BRL"
              },
              "products": [{"slug": "premium", "name": "Premium", "price": 39.90}]
            }
            """
                .formatted(cartId, paidAt),
            result.body());
    assertThat(result.body()).contains("\"amount\":39.90", "\"price\":39.90");

    assertThat(cartStatus(cartId)).isEqualTo("PAID");
    assertThat(latestAttempt(cartId)).containsEntry("status", "APROVADO");
  }

  @Test
  void pixPaymentIsApprovedWithAPixCodeInsteadOfLastDigits() {
    Api api = api(port);
    UUID cartId = api.preCheckout("basico", "familia");

    assertThat(api.checkout(cartId, PIX, null, null).status()).isEqualTo(202);
    Response result = api.awaitResult(cartId, PAYMENT_SLO);

    assertThat(result.status()).as(result.body()).isEqualTo(200);
    JsonNode payment = result.json().get("payment");
    assertThat(payment.has("lastDigits")).isFalse();
    assertThat(payment.get("method").asString()).isEqualTo(PIX);
    assertThat(payment.get("amount").decimalValue()).isEqualByComparingTo("79.80");
    String pixCode = payment.get("pixCode").asString();
    assertThat(pixCode).startsWith("000201").contains("br.gov.bcb.pix", "540579.80");
    assertThat(pixCode.substring(pixCode.length() - 8, pixCode.length() - 4)).isEqualTo("6304");
    assertThat(pixCode.substring(pixCode.length() - 4))
        .isEqualTo(crc16(pixCode.substring(0, pixCode.length() - 4)));
    String attemptId = latestAttempt(cartId).get("id").toString().replace("-", "");
    assertThat(pixCode).contains(attemptId);
    assertThat(result.json().get("products")).hasSize(2);
  }

  // ---------------------------------------------------------------- recusa (RF-22, RF-24, RF-31)

  @Test
  void cardEndingIn0002IsDeclinedAndTheSameCartThenPaysWithPix() {
    Api api = api(port);
    UUID cartId = api.preCheckout("premium");

    assertThat(api.checkout(cartId, CREDIT, card(DECLINED_PAN), null).status()).isEqualTo(202);
    Response declined = api.awaitResult(cartId, PAYMENT_SLO);

    assertDeclined(declined, cartId);
    assertThat(cartStatus(cartId)).isEqualTo("OPEN");
    assertThat(latestAttempt(cartId))
        .containsEntry("status", "RECUSADO")
        .containsEntry("decline_reason", "CARD_DECLINED");

    // RF-20: nova tentativa no mesmo carrinho, com outro meio
    assertThat(api.checkout(cartId, PIX, null, null).status()).isEqualTo(202);
    Response approved = api.awaitResult(cartId, PAYMENT_SLO);

    assertThat(approved.status()).as(approved.body()).isEqualTo(200);
    assertThat(approved.json().get("payment").get("method").asString()).isEqualTo(PIX);
    assertThat(attemptCount(cartId)).isEqualTo(2);
    assertThat(cartStatus(cartId)).isEqualTo("PAID");
  }

  @Test
  void pixDeclinedByTheSimulationHeaderAndTheSameCartThenPaysWithCard() {
    Api api = api(port);
    UUID cartId = api.preCheckout("familia");

    assertThat(api.checkout(cartId, PIX, null, "DECLINE").status()).isEqualTo(202);
    Response declined = api.awaitResult(cartId, PAYMENT_SLO);

    assertDeclined(declined, cartId);
    assertThat(latestAttempt(cartId)).containsEntry("decline_reason", "PIX_DECLINED");

    assertThat(api.checkout(cartId, DEBIT, card(APPROVED_PAN), null).status()).isEqualTo(202);
    Response approved = api.awaitResult(cartId, PAYMENT_SLO);

    assertThat(approved.status()).as(approved.body()).isEqualTo(200);
    assertThat(approved.json().get("payment").get("lastDigits").asString()).isEqualTo("4242");
    assertThat(attemptCount(cartId)).isEqualTo(2);
  }

  // ---------------------------------------------------------------- idempotência (RF-27)

  @Test
  void redeliveredMessageDoesNotChangeTheFinalizedAttempt() {
    Api api = api(port);
    UUID cartId = api.preCheckout("premium");
    assertThat(api.checkout(cartId, CREDIT, card(APPROVED_PAN), null).status()).isEqualTo(202);
    assertThat(api.awaitResult(cartId, PAYMENT_SLO).status()).isEqualTo(200);
    Map<String, Object> before = latestAttempt(cartId);
    UUID attemptId = (UUID) before.get("id");
    assertThat(deliveries.count(attemptId)).isEqualTo(1);

    // Reenvio manual da mesma mensagem publicada (o JSON gravado no outbox).
    rabbitTemplate.send(EXCHANGE, ROUTING_KEY, json(outboxEvent(cartId)));

    await().atMost(Duration.ofSeconds(5)).until(() -> deliveries.count(attemptId) == 2);
    assertThat(latestAttempt(cartId)).isEqualTo(before);
    assertThat(attemptCount(cartId)).isEqualTo(1);
    assertThat(cartStatus(cartId)).isEqualTo("PAID");
    assertThat(api.status(cartId).status()).isEqualTo(200);
  }

  // ---------------------------------------------------------------- DLQ

  @Test
  void messageThatKeepsFailingGoesToTheDeadLetterQueueAfterThreeAttempts() {
    UUID attemptId = UUID.randomUUID();
    String orphan =
        """
        {"attemptId": "%s", "cartId": "%s", "method": "Pix", "amount": 39.90,
         "currency": "BRL", "lastDigits": null, "hint": "NONE", "correlationId": "poison"}\
        """
            .formatted(attemptId, UUID.randomUUID());

    rabbitTemplate.send(EXCHANGE, ROUTING_KEY, json(orphan));

    Message dead = awaitDeadLetter(attemptId.toString());
    assertThat(deliveries.count(attemptId)).isEqualTo(3);
    assertThat(dead.getMessageProperties().getHeaders()).containsKey("x-death");
  }

  @Test
  void malformedMessageGoesToTheDeadLetterQueue() {
    String marker = "malformado-" + UUID.randomUUID();

    rabbitTemplate.send(EXCHANGE, ROUTING_KEY, json("{\"attemptId\": \"" + marker));

    assertThat(new String(awaitDeadLetter(marker).getBody(), StandardCharsets.UTF_8))
        .contains(marker);
  }

  // ---------------------------------------------------------------- dados sensíveis (RF-26)

  @Test
  void publishedMessageCarriesNeitherPanNorCvv() {
    Queue tap = amqpAdmin.declareQueue();
    amqpAdmin.declareBinding(
        BindingBuilder.bind(tap).to(new TopicExchange(EXCHANGE)).with(ROUTING_KEY));
    try {
      Api api = api(port);
      UUID cartId = api.preCheckout("premium");
      assertThat(api.checkout(cartId, CREDIT, card(APPROVED_PAN), null).status()).isEqualTo(202);

      String published = awaitMessage(tap.getName(), cartId.toString());

      assertThat(JSON.readTree(published).get("lastDigits").asString()).isEqualTo("4242");
      assertThat(published)
          .doesNotContain(APPROVED_PAN, CVV, "Ana Souza")
          .doesNotContainIgnoringCase("cvv")
          .doesNotContainIgnoringCase("number");
      assertThat(outboxEvent(cartId)).doesNotContain(APPROVED_PAN, CVV);
    } finally {
      amqpAdmin.deleteQueue(tap.getName());
    }
  }

  // ---------------------------------------------------------------- outbox (RF-26/27)

  /**
   * Instância A grava o checkout com o RabbitMQ fora do ar (porta sem broker) e para: a publicação
   * fica pendente no outbox. A instância B sobe com o RabbitMQ certo e a republica, e o pagamento
   * termina.
   */
  @Test
  void pendingPublicationIsRepublishedWhenTheApplicationRestarts() {
    UUID cartId;
    int unreachableRabbit = TestSocketUtils.findAvailableTcpPort();
    try (ApplicationInstance crashing =
        ApplicationInstance.start(
            postgres,
            rabbit,
            unreachableRabbit,
            redis,
            "spring.rabbitmq.listener.simple.auto-startup=false",
            "spring.modulith.events.republish-outstanding-events-on-restart=false")) {
      Api api = api(crashing.port());
      cartId = api.preCheckout("premium");
      assertThat(api.checkout(cartId, CREDIT, card(APPROVED_PAN), null).status()).isEqualTo(202);
      UUID pending = cartId;
      await()
          .atMost(Duration.ofSeconds(10))
          .until(() -> "FAILED".equals(outboxStatus(pending).get("status")));
    }
    assertThat(outboxStatus(cartId).get("completion_date")).isNull();
    assertThat(latestAttempt(cartId)).containsEntry("status", "PROCESSANDO");

    try (ApplicationInstance restarted =
        ApplicationInstance.start(
            postgres,
            rabbit,
            rabbit.getAmqpPort(),
            redis,
            "spring.modulith.events.republish-outstanding-events-on-restart=true")) {
      Response result = api(port).awaitResult(cartId, Duration.ofSeconds(10));

      assertThat(result.status()).as(result.body()).isEqualTo(200);
      assertThat(result.json().get("status").asString()).isEqualTo("APROVADO");
      UUID completed = cartId;
      await()
          .atMost(Duration.ofSeconds(5))
          .until(() -> outboxStatus(completed).get("completion_date") != null);
      assertThat(restarted.port()).isPositive();
    }
  }

  // ---------------------------------------------------------------- apoio

  private static void assertDeclined(Response response, UUID cartId) {
    assertThat(response.status()).as(response.body()).isEqualTo(422);
    JsonAssert.comparator(JsonCompareMode.STRICT)
        .assertIsMatch(
            """
            {
              "displayType": "BLOCK",
              "errorCode": "PAYMENT_DECLINED",
              "cartId": "%s",
              "frontendError": {
                "code": "P-1001",
                "title": "Pagamento não aprovado",
                "description": "Não foi possível concluir o pagamento. Tente novamente ou escolha outro meio.",
                "primaryButton": {"label": "Tentar novamente", "url": "RETRY"},
                "secondaryButton": {"label": "Trocar meio de pagamento", "url": "/checkout/pagamento"}
              }
            }
            """
                .formatted(cartId),
            response.body());
    ErrorResponseSchema.assertValid(response.body());
  }

  private Message awaitDeadLetter(String marker) {
    AtomicReference<Message> found = new AtomicReference<>();
    await()
        .atMost(Duration.ofSeconds(10))
        .until(() -> {
          Message message = rabbitTemplate.receive(DLQ, 200);
          if (message != null
              && new String(message.getBody(), StandardCharsets.UTF_8).contains(marker)) {
            found.set(message);
          }
          return found.get() != null;
        });
    return found.get();
  }

  private String awaitMessage(String queue, String marker) {
    List<String> seen = new ArrayList<>();
    await()
        .atMost(Duration.ofSeconds(5))
        .until(() -> {
          Message message = rabbitTemplate.receive(queue, 200);
          if (message != null) {
            seen.add(new String(message.getBody(), StandardCharsets.UTF_8));
          }
          return seen.stream().anyMatch(body -> body.contains(marker));
        });
    return seen.stream().filter(body -> body.contains(marker)).findFirst().orElseThrow();
  }

  private static Message json(String body) {
    return MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
        .setContentType(MessageProperties.CONTENT_TYPE_JSON)
        .build();
  }

  private String outboxEvent(UUID cartId) {
    return jdbc.queryForObject(
        "select serialized_event from event_publication where serialized_event like ?",
        String.class,
        "%" + cartId + "%");
  }

  private Map<String, Object> outboxStatus(UUID cartId) {
    return jdbc.queryForMap(
        "select status, completion_date from event_publication where serialized_event like ?",
        "%" + cartId + "%");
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

  private Map<String, Object> latestAttempt(UUID cartId) {
    return jdbc.queryForMap(
        "select id, status, decline_reason, last_digits, pix_code, processed_at"
            + " from payment_attempt where cart_id = ? order by created_at desc limit 1",
        cartId);
  }

  private static String card(String number) {
    return """
    {"holderName": "Ana Souza", "number": "%s", "expiry": "12/28", "cvv": "%s"}\
    """
        .formatted(number, CVV);
  }

  /** CRC-16/CCITT-FALSE, calculado aqui de forma independente do código de produção. */
  private static String crc16(String data) {
    int crc = 0xFFFF;
    for (byte b : data.getBytes(StandardCharsets.UTF_8)) {
      for (int i = 0; i < 8; i++) {
        boolean bit = ((b >> (7 - i)) & 1) == 1;
        boolean c15 = ((crc >> 15) & 1) == 1;
        crc <<= 1;
        if (c15 ^ bit) {
          crc ^= 0x1021;
        }
      }
    }
    return "%04X".formatted(crc & 0xFFFF);
  }

  private static Api api(int port) {
    return new Api(RestTestClient.bindToServer().baseUrl("http://127.0.0.1:" + port).build());
  }

  /** Chamadas HTTP reais do frontend. */
  private record Api(RestTestClient client) {

    UUID preCheckout(String... slugs) {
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

    Response checkout(UUID cartId, String method, String cardJson, String simulation) {
      String body =
          """
          {"cartId": "%s", "paymentMethod": {"name": "%s"%s}}\
          """
              .formatted(cartId, method, cardJson == null ? "" : ", \"card\": " + cardJson);
      RestTestClient.RequestBodySpec request =
          client.post().uri("/operations/checkout").contentType(MediaType.APPLICATION_JSON);
      if (simulation != null) {
        request.header("X-Payment-Simulation", simulation);
      }
      return Response.of(request.body(body).exchange().returnResult(String.class));
    }

    Response status(UUID cartId) {
      return Response.of(
          client
              .get()
              .uri("/operations/checkout/{cartId}", cartId)
              .exchange()
              .returnResult(String.class));
    }

    /** Polling como o frontend faria, até sair de {@code PROCESSANDO}. */
    Response awaitResult(UUID cartId, Duration timeout) {
      AtomicReference<Response> last = new AtomicReference<>();
      await()
          .atMost(timeout)
          .pollInterval(Duration.ofMillis(100))
          .until(() -> {
            Response response = status(cartId);
            last.set(response);
            return !response.isProcessing();
          });
      return last.get();
    }
  }

  private record Response(int status, String body, String retryAfter) {

    static Response of(EntityExchangeResult<String> result) {
      return new Response(
          result.getStatus().value(),
          result.getResponseBody(),
          result.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER));
    }

    JsonNode json() {
      return JSON.readTree(body);
    }

    boolean isProcessing() {
      return status == 200 && "PROCESSANDO".equals(json().get("status").asString());
    }
  }

  /** Conta as entregas de cada tentativa ao caso de uso, sem mudar o comportamento. */
  static final class CountingProcessPayment implements ProcessPaymentUseCase {

    private final ProcessPaymentUseCase delegate;
    private final Map<UUID, AtomicInteger> counts = new ConcurrentHashMap<>();

    CountingProcessPayment(ProcessPaymentUseCase delegate) {
      this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    @Override
    public void process(PaymentRequested event) {
      counts.computeIfAbsent(event.attemptId(), id -> new AtomicInteger()).incrementAndGet();
      delegate.process(event);
    }

    int count(UUID attemptId) {
      AtomicInteger count = counts.get(attemptId);
      return count == null ? 0 : count.get();
    }
  }

  @TestConfiguration(proxyBeanMethods = false)
  static class CountingConfiguration {

    @Bean
    @Primary
    CountingProcessPayment countingProcessPayment(
        @Qualifier("processPaymentUseCase") ProcessPaymentUseCase delegate) {
      return new CountingProcessPayment(delegate);
    }
  }
}
