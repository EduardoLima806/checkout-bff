package br.com.desafio.checkout.bff.precheckout;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.bff.TestcontainersConfiguration;
import br.com.desafio.checkout.bff.error.ErrorResponseSchema;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.json.JsonAssert;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.util.TestSocketUtils;

/**
 * Pré-checkout de ponta a ponta: HTTP → core → serviços simulados do {@code external-mocks} (HTTP
 * real, com cache Redis) → PostgreSQL. Os clientes apontam para o próprio app, como em dev; por
 * isso a porta é fixada antes de o contexto subir.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
    properties = "mocks.enabled=true")
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PreCheckoutIT {

  /**
   * Porta escolhida só quando o contexto sobe (e não na carga da classe), para encurtar a janela em
   * que outro processo poderia ocupá-la. {@code clients.*.base-url} usa {@code ${server.port}}.
   */
  @DynamicPropertySource
  static void serverPort(DynamicPropertyRegistry registry) {
    int port = TestSocketUtils.findAvailableTcpPort(); // uma vez: o supplier é lido várias vezes
    registry.add("server.port", () -> port);
  }

  @Value("${local.server.port}")
  int port;

  @Autowired DataSource dataSource;

  private PreCheckoutApi api;

  @BeforeEach
  void setUp() {
    api = new PreCheckoutApi(port, dataSource);
  }

  @Test
  void singleProductRespondsWithTheChallengeContractAndPersistsTheCart() {
    PreCheckoutApi.Response response = api.preCheckout("{\"products\":[{\"slug\":\"premium\"}]}");

    assertThat(response.status()).isEqualTo(201);
    UUID cartId = response.cartId();
    JsonAssert.comparator(JsonCompareMode.STRICT)
        .assertIsMatch(
            """
            {
              "cartId": "%s",
              "products": [
                {
                  "slug": "premium",
                  "name": "Premium",
                  "description": "Todo o catálogo em até 2 telas simultâneas, com qualidade Full HD e sem anúncios.",
                  "price": 39.90,
                  "currency": "BRL"
                }
              ],
              "paymentMethods": [
                { "name": "Cartão de Crédito" },
                { "name": "Cartão de Débito" },
                { "name": "Pix" }
              ]
            }
            """
                .formatted(cartId),
            response.body());
    assertThat(response.body()).contains("\"price\":39.90,");

    Map<String, Object> cart = cartRow(cartId);
    assertThat(cart.get("status")).isEqualTo("OPEN");
    assertThat(cart.get("total_amount")).isEqualTo(new BigDecimal("39.90"));
    assertThat(cart.get("currency")).isEqualTo("BRL");
    assertThat(itemSlugs(cartId)).containsExactly("premium");
    assertThat(paymentMethods(cartId))
        .containsExactly("Cartão de Crédito", "Cartão de Débito", "Pix");
  }

  @Test
  void cartExpiresAfterTheConfiguredTtl() {
    UUID cartId = api.preCheckoutSlugs("basico").cartId();

    Map<String, Object> cart =
        api.jdbc()
            .queryForMap(
                "select extract(epoch from (expires_at - created_at))::bigint as ttl_seconds,"
                    + " created_at > now() - interval '1 minute' as created_now"
                    + " from cart where id = ?",
                cartId);
    assertThat(Duration.ofSeconds(((Number) cart.get("ttl_seconds")).longValue()))
        .isEqualTo(Duration.ofMinutes(30));
    assertThat(cart.get("created_now")).isEqualTo(true);
  }

  @Test
  void threeProductsKeepTheRequestOrderAndSumTheTotal() {
    PreCheckoutApi.Response response = api.preCheckoutSlugs("familia", "basico", "premium");

    assertThat(response.status()).isEqualTo(201);
    assertThat(response.json().get("products").valueStream().map(p -> p.get("slug").asString()))
        .containsExactly("familia", "basico", "premium");
    // Corpo bruto: o parser lê números como double e perderia a escala (39.90 → 39.9)
    assertThat(response.body())
        .containsSubsequence("\"price\":59.90,", "\"price\":19.90,", "\"price\":39.90,");

    UUID cartId = response.cartId();
    assertThat(cartRow(cartId).get("total_amount")).isEqualTo(new BigDecimal("119.70"));
    assertThat(itemSlugs(cartId)).containsExactly("familia", "basico", "premium");
  }

  @Test
  void eachPreCheckoutCreatesANewCart() {
    UUID first = api.preCheckoutSlugs("premium").cartId();
    UUID second = api.preCheckoutSlugs("premium").cartId();

    assertThat(first).isNotEqualTo(second);
  }

  @Test
  void unknownSlugIsProductNotFoundAndCreatesNoCart() {
    long before = api.cartCount();

    PreCheckoutApi.Response response = api.preCheckoutSlugs("premium", "inexistente");

    assertThat(response.status()).isEqualTo(422);
    assertThat(response.json().get("errorCode").asString()).isEqualTo("PRODUCT_NOT_FOUND");
    assertThat(response.json().has("cartId")).isFalse();
    ErrorResponseSchema.assertValid(response.body());
    assertThat(api.cartCount()).isEqualTo(before);
  }

  @Test
  void emptyListIsInvalidRequestAndCreatesNoCart() {
    long before = api.cartCount();

    PreCheckoutApi.Response response = api.preCheckout("{\"products\": []}");

    assertInvalidRequest(response);
    assertThat(api.cartCount()).isEqualTo(before);
  }

  @Test
  void duplicatedSlugIsInvalidRequestAndCreatesNoCart() {
    long before = api.cartCount();

    PreCheckoutApi.Response response = api.preCheckoutSlugs("premium", "basico", "premium");

    assertInvalidRequest(response);
    assertThat(api.cartCount()).isEqualTo(before);
  }

  private static void assertInvalidRequest(PreCheckoutApi.Response response) {
    assertThat(response.status()).isEqualTo(400);
    assertThat(response.json().get("errorCode").asString()).isEqualTo("INVALID_REQUEST");
    assertThat(response.json().get("displayType").asString()).isEqualTo("INTERVENTION");
    ErrorResponseSchema.assertValid(response.body());
  }

  private Map<String, Object> cartRow(UUID cartId) {
    return api.jdbc()
        .queryForMap(
            "select status, total_amount, trim(currency) as currency from cart where id = ?",
            cartId);
  }

  private List<String> itemSlugs(UUID cartId) {
    return api.jdbc()
        .queryForList(
            "select slug from cart_item where cart_id = ? order by position", String.class, cartId);
  }

  private List<String> paymentMethods(UUID cartId) {
    return api.jdbc()
        .queryForList(
            "select name from cart_payment_method where cart_id = ? order by position",
            String.class,
            cartId);
  }
}
