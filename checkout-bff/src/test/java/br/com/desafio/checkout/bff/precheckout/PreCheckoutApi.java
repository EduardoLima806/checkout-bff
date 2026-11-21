package br.com.desafio.checkout.bff.precheckout;

import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Apoio dos testes de integração: chamadas HTTP reais ao pré-checkout e leitura do banco. */
final class PreCheckoutApi {

  static final String URL = "/operations/pre-checkout";

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final RestTestClient client;
  private final JdbcTemplate jdbc;

  PreCheckoutApi(int port, DataSource dataSource) {
    this.client = RestTestClient.bindToServer().baseUrl("http://127.0.0.1:" + port).build();
    this.jdbc = new JdbcTemplate(dataSource);
  }

  Response preCheckout(String json) {
    EntityExchangeResult<String> result =
        client
            .post()
            .uri(URL)
            .contentType(MediaType.APPLICATION_JSON)
            .body(json)
            .exchange()
            .returnResult(String.class);
    return new Response(result.getStatus().value(), result.getResponseBody());
  }

  Response preCheckoutSlugs(String... slugs) {
    StringBuilder json = new StringBuilder("{\"products\": [");
    for (int i = 0; i < slugs.length; i++) {
      json.append(i == 0 ? "" : ", ").append("{\"slug\": \"").append(slugs[i]).append("\"}");
    }
    return preCheckout(json.append("]}").toString());
  }

  long cartCount() {
    Long count = jdbc.queryForObject("select count(*) from cart", Long.class);
    return count == null ? 0 : count;
  }

  JdbcTemplate jdbc() {
    return jdbc;
  }

  record Response(int status, String body) {

    JsonNode json() {
      return JSON.readTree(body);
    }

    UUID cartId() {
      return UUID.fromString(json().get("cartId").asString());
    }
  }
}
