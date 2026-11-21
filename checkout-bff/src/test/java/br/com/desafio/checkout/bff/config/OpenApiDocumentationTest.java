package br.com.desafio.checkout.bff.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.desafio.checkout.bff.MetricsTestConfiguration;
import br.com.desafio.checkout.bff.checkout.CheckoutController;
import br.com.desafio.checkout.bff.error.ErrorResponseFactory;
import br.com.desafio.checkout.bff.error.FrontendErrorCatalog;
import br.com.desafio.checkout.bff.precheckout.PreCheckoutController;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.port.in.CheckoutStatusQuery;
import br.com.desafio.checkout.core.port.in.PreCheckoutUseCase;
import br.com.desafio.checkout.core.port.in.StartCheckoutUseCase;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springdoc.webmvc.ui.SwaggerConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Documentação OpenAPI (PRD RF-41): os 3 endpoints do frontend, um exemplo para cada {@code
 * errorCode} do catálogo, com o status HTTP e o corpo reais, e o header {@code
 * X-Payment-Simulation}.
 */
@WebMvcTest(controllers = {PreCheckoutController.class, CheckoutController.class})
@ImportAutoConfiguration({
  SpringDocConfiguration.class,
  SpringDocConfigProperties.class,
  SpringDocWebMvcConfiguration.class,
  SwaggerConfig.class,
  SwaggerUiConfigProperties.class,
  SwaggerUiOAuthProperties.class
})
@Import({OpenApiConfiguration.class, OpenApiDocumentationTest.Config.class})
class OpenApiDocumentationTest {

  @TestConfiguration(proxyBeanMethods = false)
  @EnableConfigurationProperties(CheckoutProperties.class)
  @Import({ErrorResponseFactory.class, MetricsTestConfiguration.class})
  static class Config {

    @Bean
    Clock clock() {
      return Clock.systemUTC();
    }
  }

  static final String PRE_CHECKOUT = "/operations/pre-checkout";
  static final String CHECKOUT = "/operations/checkout";
  static final String STATUS = "/operations/checkout/{cartId}";

  @Autowired MockMvc mvc;
  @Autowired JsonMapper jsonMapper;
  @Autowired ErrorResponseFactory factory;

  @MockitoBean PreCheckoutUseCase preCheckout;
  @MockitoBean StartCheckoutUseCase startCheckout;
  @MockitoBean CheckoutStatusQuery checkoutStatus;

  JsonNode docs;

  @BeforeEach
  void loadDocs() throws Exception {
    String body =
        mvc.perform(get("/v3/api-docs"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    docs = jsonMapper.readTree(body);
  }

  @Test
  void documentsOnlyTheThreeFrontendEndpoints() {
    assertThat(fieldNames(docs.path("paths")))
        .containsExactlyInAnyOrder(PRE_CHECKOUT, CHECKOUT, STATUS);
    assertThat(docs.path("paths").path(PRE_CHECKOUT).has("post")).isTrue();
    assertThat(docs.path("paths").path(CHECKOUT).has("post")).isTrue();
    assertThat(docs.path("paths").path(STATUS).has("get")).isTrue();
  }

  @Test
  void everyErrorCodeOfTheCatalogAppearsAsAnExample() {
    Set<String> documented = new HashSet<>();
    for (JsonNode operation : operations()) {
      for (String code : fieldNames(operation.path("responses"))) {
        documented.addAll(fieldNames(errorExamples(operation, code)));
      }
    }

    assertThat(documented)
        .containsExactlyInAnyOrder(
            Arrays.stream(FrontendErrorCatalog.values())
                .map(FrontendErrorCatalog::errorCode)
                .toArray(String[]::new));
  }

  @Test
  void eachErrorExampleIsTheRealBodyUnderTheCatalogHttpStatus() {
    int checked = 0;
    for (JsonNode operation : operations()) {
      for (String code : fieldNames(operation.path("responses"))) {
        JsonNode examples = errorExamples(operation, code);
        for (String errorCode : fieldNames(examples)) {
          FrontendErrorCatalog entry = FrontendErrorCatalog.valueOf(errorCode);
          assertThat(code).isEqualTo(String.valueOf(entry.httpStatus().value()));

          JsonNode value = examples.path(errorCode).path("value");
          JsonNode expected = jsonMapper.valueToTree(factory.create(entry, cartIdOf(value)));
          assertThat(value).isEqualTo(expected);
          if (entry == FrontendErrorCatalog.PAYMENT_DECLINED) {
            assertThat(value.has("cartId")).as("recusa traz o cartId").isTrue();
          }
          checked++;
        }
      }
    }
    assertThat(checked).isGreaterThanOrEqualTo(FrontendErrorCatalog.values().length);
  }

  @Test
  void errorResponsesReferenceTheSharedErrorSchema() {
    JsonNode media =
        operation(STATUS, "get")
            .path("responses")
            .path("422")
            .path("content")
            .path("application/json");
    assertThat(media.path("schema").path("$ref").asString())
        .isEqualTo("#/components/schemas/ErrorResponse");
    JsonNode schema = docs.path("components").path("schemas").path("ErrorResponse");
    assertThat(fieldNames(schema.path("properties")))
        .contains("displayType", "errorCode", "cartId", "frontendError");
  }

  @Test
  void documentsTheSuccessStatusOfEachEndpoint() {
    assertThat(fieldNames(operation(PRE_CHECKOUT, "post").path("responses"))).contains("201");
    JsonNode accepted = operation(CHECKOUT, "post").path("responses").path("202");
    assertThat(fieldNames(accepted.path("headers"))).contains("Location", "Retry-After");
    JsonNode polling =
        operation(STATUS, "get")
            .path("responses")
            .path("200")
            .path("content")
            .path("application/json");
    assertThat(fieldNames(polling.path("examples")))
        .contains("processando", "aprovado-cartao", "aprovado-pix");
  }

  @Test
  void documentsTheDeclineSimulationHeader() {
    JsonNode header = null;
    for (JsonNode parameter : operation(CHECKOUT, "post").path("parameters")) {
      if ("X-Payment-Simulation".equals(parameter.path("name").asString())) {
        header = parameter;
      }
    }
    assertThat(header).as("X-Payment-Simulation documentado").isNotNull();
    assertThat(header.path("in").asString()).isEqualTo("header");
    assertThat(header.path("required").asBoolean(false)).isFalse();
    assertThat(header.path("schema").path("enum").get(0).asString()).isEqualTo("DECLINE");
    assertThat(header.path("description").asString()).contains("checkout.simulation.enabled");
  }

  @Test
  void requestBodiesHaveReadyToUseExamples() {
    assertThat(fieldNames(requestExamples(PRE_CHECKOUT))).contains("premium");
    assertThat(fieldNames(requestExamples(CHECKOUT)))
        .contains("cartao-aprovado", "cartao-recusado", "pix");
  }

  private JsonNode requestExamples(String path) {
    return operation(path, "post")
        .path("requestBody")
        .path("content")
        .path("application/json")
        .path("examples");
  }

  private static CartId cartIdOf(JsonNode value) {
    return value.has("cartId")
        ? new CartId(UUID.fromString(value.path("cartId").asString()))
        : null;
  }

  private JsonNode errorExamples(JsonNode operation, String responseCode) {
    JsonNode media =
        operation.path("responses").path(responseCode).path("content").path("application/json");
    boolean isError =
        "#/components/schemas/ErrorResponse".equals(media.path("schema").path("$ref").asString());
    return isError ? media.path("examples") : jsonMapper.createObjectNode();
  }

  private JsonNode operation(String path, String method) {
    return docs.path("paths").path(path).path(method);
  }

  private List<JsonNode> operations() {
    return List.of(
        operation(PRE_CHECKOUT, "post"), operation(CHECKOUT, "post"), operation(STATUS, "get"));
  }

  private static List<String> fieldNames(JsonNode node) {
    List<String> names = new ArrayList<>();
    if (node instanceof ObjectNode object) {
      object.propertyNames().forEach(names::add);
    }
    return names;
  }
}
