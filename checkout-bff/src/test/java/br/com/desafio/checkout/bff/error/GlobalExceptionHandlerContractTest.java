package br.com.desafio.checkout.bff.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.desafio.checkout.bff.MetricsTestConfiguration;
import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Teste de contrato do erro unificado: para cada código do catálogo, o status HTTP é o do PRD
 * (RF-37) e o corpo valida contra {@code error-response.schema.json}, sem detalhes internos.
 */
@WebMvcTest(controllers = GlobalExceptionHandlerContractTest.ErrorScenarioController.class)
@Import({
  ErrorResponseFactory.class,
  MetricsTestConfiguration.class,
  GlobalExceptionHandlerContractTest.ErrorScenarioController.class
})
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerContractTest {

  static final String CART_ID = "3f2c8a3e-6d1b-4c4e-9b8f-1a2b3c4d5e6f";
  private static final String PAN = "4242424242424242";

  private static final String VALID_CARD =
      """
      {"holderName": "Ana Souza", "number": "%s", "cvv": "123"}\
      """
          .formatted(PAN);

  @Autowired MockMvc mvc;

  // ---------------------------------------------------------------- 12 códigos do catálogo

  /** Uma requisição que produz cada código do catálogo pelo caminho real de cada exceção. */
  static final Map<FrontendErrorCatalog, RequestBuilder> SCENARIOS =
      Map.ofEntries(
          Map.entry(
              FrontendErrorCatalog.INVALID_REQUEST,
              checkout("{\"paymentMethod\": {\"name\": \"Pix\"}}")),
          Map.entry(
              FrontendErrorCatalog.PAYMENT_DECLINED, business(BusinessError.PAYMENT_DECLINED)),
          Map.entry(
              FrontendErrorCatalog.PRODUCT_NOT_FOUND, business(BusinessError.PRODUCT_NOT_FOUND)),
          Map.entry(FrontendErrorCatalog.CART_NOT_FOUND, business(BusinessError.CART_NOT_FOUND)),
          Map.entry(FrontendErrorCatalog.CART_EXPIRED, business(BusinessError.CART_EXPIRED)),
          Map.entry(
              FrontendErrorCatalog.PAYMENT_METHOD_NOT_ALLOWED,
              business(BusinessError.PAYMENT_METHOD_NOT_ALLOWED)),
          Map.entry(
              FrontendErrorCatalog.INVALID_CARD_DATA,
              checkout(cardRequest("{\"holderName\": \"\", \"number\": \"123\", \"cvv\": \"1\"}"))),
          Map.entry(
              FrontendErrorCatalog.CART_ALREADY_PAID, business(BusinessError.CART_ALREADY_PAID)),
          Map.entry(
              FrontendErrorCatalog.PAYMENT_IN_PROGRESS,
              business(BusinessError.PAYMENT_IN_PROGRESS)),
          Map.entry(
              FrontendErrorCatalog.CHECKOUT_NOT_STARTED,
              business(BusinessError.CHECKOUT_NOT_STARTED)),
          Map.entry(FrontendErrorCatalog.SERVICE_UNAVAILABLE, get("/test/unavailable")),
          Map.entry(FrontendErrorCatalog.UNEXPECTED_ERROR, get("/test/unexpected")));

  static Stream<Arguments> catalogScenarios() {
    return Arrays.stream(FrontendErrorCatalog.values())
        .map(entry -> Arguments.of(entry, SCENARIOS.get(entry)));
  }

  @Test
  void everyCatalogEntryHasAContractScenario() {
    assertThat(SCENARIOS.keySet()).containsExactlyInAnyOrder(FrontendErrorCatalog.values());
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("catalogScenarios")
  void everyCatalogCodeRespondsWithItsStatusAndTheUnifiedSchema(
      FrontendErrorCatalog entry, RequestBuilder request) throws Exception {
    MvcResult result =
        mvc.perform(request)
            .andExpect(status().is(entry.httpStatus().value()))
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.errorCode").value(entry.errorCode()))
            .andExpect(jsonPath("$.displayType").value(entry.displayType().name()))
            .andExpect(jsonPath("$.frontendError.code").value(entry.code()))
            .andReturn();

    String body = body(result);
    ErrorResponseSchema.assertValid(body);
    ErrorResponseSchema.assertNoInternalDetails(body);
  }

  // ---------------------------------------------------------------- CheckoutException

  @ParameterizedTest
  @EnumSource(BusinessError.class)
  void everyBusinessErrorKeepsTheCartIdAndTheSchema(BusinessError error) throws Exception {
    FrontendErrorCatalog entry = BusinessErrorMapper.toCatalog(error);

    MvcResult result =
        mvc.perform(business(error))
            .andExpect(status().is(entry.httpStatus().value()))
            .andExpect(jsonPath("$.errorCode").value(error.name()))
            .andExpect(jsonPath("$.cartId").value(CART_ID))
            .andReturn();

    ErrorResponseSchema.assertValid(body(result));
  }

  @Test
  void businessErrorWithoutCartOmitsCartId() throws Exception {
    mvc.perform(get("/test/business/PRODUCT_NOT_FOUND/no-cart"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.cartId").doesNotExist());
  }

  @Test
  void paymentDeclinedMatchesTheChallengeExample() throws Exception {
    mvc.perform(business(BusinessError.PAYMENT_DECLINED))
        .andExpect(status().isUnprocessableContent())
        .andExpect(
            content()
                .json(
                    """
                    {
                      "displayType": "BLOCK",
                      "errorCode": "PAYMENT_DECLINED",
                      "cartId": "%s",
                      "frontendError": {
                        "code": "P-1001",
                        "title": "Pagamento não aprovado",
                        "description": "Não foi possível concluir o pagamento. Tente novamente ou escolha outro meio.",
                        "primaryButton": { "label": "Tentar novamente", "url": "RETRY" },
                        "secondaryButton": {
                          "label": "Trocar meio de pagamento",
                          "url": "/checkout/pagamento"
                        }
                      }
                    }
                    """
                        .formatted(CART_ID),
                    org.springframework.test.json.JsonCompareMode.STRICT));
  }

  // ---------------------------------------------------------------- validação e JSON malformado

  @Test
  void malformedJsonIsInvalidRequest() throws Exception {
    assertInvalidRequest(checkout("{\"cartId\": \"" + CART_ID + "\", "));
  }

  @Test
  void wrongJsonTypeIsInvalidRequest() throws Exception {
    assertInvalidRequest(checkout("{\"cartId\": \"" + CART_ID + "\", \"paymentMethod\": 42}"));
  }

  @Test
  void emptyBodyIsInvalidRequest() throws Exception {
    assertInvalidRequest(post("/test/checkout").contentType(MediaType.APPLICATION_JSON));
  }

  @Test
  void violationsOnlyInsideCardAreInvalidCardData() throws Exception {
    mvc.perform(checkout(cardRequest("{\"holderName\": \"Ana\", \"number\": \"" + PAN + "\"}")))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.errorCode").value("INVALID_CARD_DATA"))
        .andExpect(jsonPath("$.frontendError.secondaryButton.url").value("/checkout/pagamento"));
  }

  @Test
  void cardViolationsMixedWithOtherFieldsAreInvalidRequest() throws Exception {
    String body =
        """
        {"paymentMethod": {"name": "Cartão de Crédito", "card": {"number": "x"}}}\
        """;
    assertInvalidRequest(checkout(body));
  }

  @Test
  void validRequestPassesThrough() throws Exception {
    mvc.perform(checkout(cardRequest(VALID_CARD))).andExpect(status().isNoContent());
  }

  @Test
  void classLevelViolationIsInvalidRequest() throws Exception {
    String body =
        """
        {"cartId": "%s", "paymentMethod": {"name": "Pix", "card": %s}}\
        """
            .formatted(CART_ID, VALID_CARD);
    assertInvalidRequest(checkout(body));
  }

  // ---------------------------------------------------------------- validação de método (Spring 7)

  @Test
  void methodValidationWithOnlyCardViolationsIsInvalidCardData() throws Exception {
    MvcResult result =
        mvc.perform(
                methodValidated(
                    cardRequest("{\"holderName\": \"\", \"number\": \"1\", \"cvv\": \"1\"}")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CARD_DATA"))
            .andReturn();
    ErrorResponseSchema.assertValid(body(result));
  }

  @Test
  void methodValidationWithNonCardBodyViolationIsInvalidRequest() throws Exception {
    assertInvalidRequest(methodValidated("{\"paymentMethod\": {\"name\": \"Pix\"}}"));
  }

  @Test
  void methodValidationWithClassLevelViolationIsInvalidRequest() throws Exception {
    assertInvalidRequest(
        methodValidated(
            """
            {"cartId": "%s", "paymentMethod": {"name": "Pix", "card": %s}}\
            """
                .formatted(CART_ID, VALID_CARD)));
  }

  @Test
  void methodValidationWithInvalidParameterIsInvalidRequest() throws Exception {
    assertInvalidRequest(methodValidated(cardRequest(VALID_CARD)).header("X-Channel", "too-long"));
  }

  @Test
  void methodValidationWithValidRequestPassesThrough() throws Exception {
    mvc.perform(methodValidated(cardRequest(VALID_CARD)).header("X-Channel", "web"))
        .andExpect(status().isNoContent());
  }

  // ---------------------------------------------------------------- erros do Spring MVC

  @Test
  void invalidPathVariableIsInvalidRequest() throws Exception {
    assertInvalidRequest(get("/test/carts/not-a-uuid"));
  }

  @Test
  void unsupportedMethodIsInvalidRequest() throws Exception {
    assertInvalidRequest(post("/test/unexpected"));
  }

  @Test
  void unsupportedMediaTypeIsInvalidRequest() throws Exception {
    assertInvalidRequest(post("/test/checkout").contentType(MediaType.TEXT_PLAIN).content("x"));
  }

  @Test
  void unknownRouteIsInvalidRequest() throws Exception {
    assertInvalidRequest(get("/test/does-not-exist"));
  }

  // ---------------------------------------------------------------- vazamento de dados

  @Test
  void unexpectedErrorHidesExceptionDetails() throws Exception {
    MvcResult result = mvc.perform(get("/test/unexpected")).andReturn();

    assertThat(body(result)).doesNotContain("segredo", "IllegalStateException");
  }

  @Test
  void cardDataIsNeverLogged(CapturedOutput output) throws Exception {
    mvc.perform(checkout("{\"paymentMethod\": {\"card\": {\"number\": " + PAN + "x"));
    mvc.perform(checkout(cardRequest("{\"holderName\": \"\", \"number\": \"" + PAN + "\"}")));

    assertThat(output.getAll()).doesNotContain(PAN);
  }

  // ---------------------------------------------------------------- apoio

  private void assertInvalidRequest(RequestBuilder request) throws Exception {
    MvcResult result =
        mvc.perform(request)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.displayType").value("INTERVENTION"))
            .andReturn();
    ErrorResponseSchema.assertValid(body(result));
    ErrorResponseSchema.assertNoInternalDetails(body(result));
  }

  private static String body(MvcResult result) throws Exception {
    return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
  }

  private static RequestBuilder business(BusinessError error) {
    return get("/test/business/{error}", error.name());
  }

  private static MockHttpServletRequestBuilder methodValidated(String json) {
    return post("/test/checkout-method-validation")
        .contentType(MediaType.APPLICATION_JSON)
        .content(json);
  }

  private static RequestBuilder checkout(String json) {
    return post("/test/checkout").contentType(MediaType.APPLICATION_JSON).content(json);
  }

  private static String cardRequest(String card) {
    return """
    {"cartId": "%s", "paymentMethod": {"name": "Cartão de Crédito", "card": %s}}\
    """
        .formatted(CART_ID, card);
  }

  // ---------------------------------------------------------------- controller de teste

  @CardOnlyForCards
  record TestCheckoutRequest(
      @NotNull UUID cartId, @Valid @NotNull TestPaymentMethod paymentMethod) {}

  /** Restrição de classe (erro global, sem campo): Pix não aceita cartão. */
  @Target(ElementType.TYPE)
  @Retention(RetentionPolicy.RUNTIME)
  @Constraint(validatedBy = CardOnlyForCardsValidator.class)
  @interface CardOnlyForCards {
    String message() default "Pix não aceita cartão";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
  }

  static class CardOnlyForCardsValidator
      implements ConstraintValidator<CardOnlyForCards, TestCheckoutRequest> {
    @Override
    public boolean isValid(TestCheckoutRequest request, ConstraintValidatorContext context) {
      return request.paymentMethod() == null
          || !"Pix".equals(request.paymentMethod().name())
          || request.paymentMethod().card() == null;
    }
  }

  record TestPaymentMethod(@NotBlank String name, @Valid TestCard card) {}

  record TestCard(
      @NotBlank String holderName,
      @NotNull @Pattern(regexp = "\\d{13,19}") String number,
      @NotNull @Pattern(regexp = "\\d{3,4}") String cvv) {

    @Override
    public String toString() {
      return "TestCard[****]";
    }
  }

  @RestController
  static class ErrorScenarioController {

    @GetMapping("/test/business/{error}")
    void business(@PathVariable BusinessError error) {
      throw new CheckoutException(error, CartId.of(CART_ID));
    }

    @GetMapping("/test/business/{error}/no-cart")
    void businessWithoutCart(@PathVariable BusinessError error) {
      throw new CheckoutException(error);
    }

    @GetMapping("/test/unavailable")
    void unavailable() {
      throw new ExternalServiceUnavailableException(
          "products", new SocketTimeoutException("Read timed out"));
    }

    @GetMapping("/test/unexpected")
    void unexpected() {
      throw new IllegalStateException("segredo interno em br.com.desafio.Internal");
    }

    @GetMapping("/test/carts/{cartId}")
    void cart(@PathVariable UUID cartId) {}

    @PostMapping("/test/checkout")
    ResponseEntity<Void> checkout(@Valid @RequestBody TestCheckoutRequest request) {
      return ResponseEntity.noContent().build();
    }

    /**
     * Uma restrição direta em parâmetro liga a validação de método do Spring 7: os erros do corpo
     * chegam como {@code HandlerMethodValidationException}, não {@code
     * MethodArgumentNotValidException}.
     */
    @PostMapping("/test/checkout-method-validation")
    ResponseEntity<Void> checkoutWithMethodValidation(
        @Valid @RequestBody TestCheckoutRequest request,
        @RequestHeader(value = "X-Channel", required = false) @Size(max = 5) String channel) {
      return ResponseEntity.noContent().build();
    }
  }
}
