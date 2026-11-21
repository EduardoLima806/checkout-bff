package br.com.desafio.checkout.bff.checkout;

import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.APPROVED_PAN;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CART_ID;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CREDIT;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CVV;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.DEBIT;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PDF_PAN;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PIX;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.body;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.cardJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.desafio.checkout.bff.error.ErrorResponseSchema;
import br.com.desafio.checkout.bff.observability.CorrelationIdFilter;
import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.CardSnapshot;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.in.CheckoutStatusQuery;
import br.com.desafio.checkout.core.port.in.StartCheckoutCommand;
import br.com.desafio.checkout.core.port.in.StartCheckoutUseCase;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Currency;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Contrato do {@code POST /operations/checkout} com os padrões de configuração (Luhn ligado,
 * simulação desligada). Todos os erros síncronos são validados contra o JSON Schema de {@code
 * ErrorResponse}.
 */
@WebMvcTest(CheckoutController.class)
@Import(CheckoutWebTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class CheckoutControllerTest {

  static final String URL = "/operations/checkout";

  @Autowired MockMvc mvc;

  @MockitoBean StartCheckoutUseCase startCheckout;

  // GET do polling; coberto pelo CheckoutStatusControllerTest
  @MockitoBean CheckoutStatusQuery checkoutStatus;

  // ---------------------------------------------------------------- sucesso (RF-18)

  @Test
  void cardCheckoutIsAcceptedWithLocationAndRetryAfter() throws Exception {
    when(startCheckout.start(any())).thenReturn(attempt(CREDIT, "4242"));

    perform(body(CREDIT, cardJson(APPROVED_PAN)))
        .andExpect(status().isAccepted())
        .andExpect(header().string("Location", "/operations/checkout/" + CART_ID))
        .andExpect(header().string("Retry-After", "1"))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(
            content()
                .json(
                    """
                    {"cartId": "%s", "status": "PROCESSANDO"}\
                    """
                        .formatted(CART_ID),
                    JsonCompareMode.STRICT));

    StartCheckoutCommand command = captureCommand();
    assertThat(command.cartId()).isEqualTo(new CartId(CART_ID));
    assertThat(command.methodName()).isEqualTo(CREDIT);
    assertThat(command.card()).contains(new CardSnapshot("Ana Souza", "4242"));
    assertThat(command.hint()).isEqualTo(SimulationHint.NONE);
  }

  @Test
  void correlationIdFromTheHeaderGoesToTheCommandAndBackInTheResponse() throws Exception {
    when(startCheckout.start(any())).thenReturn(attempt(PIX, null));

    mvc.perform(
            post(URL)
                .contentType(MediaType.APPLICATION_JSON)
                .header(CorrelationIdFilter.HEADER, "front-42")
                .content(body(PIX, null)))
        .andExpect(status().isAccepted())
        .andExpect(header().string(CorrelationIdFilter.HEADER, "front-42"));

    assertThat(captureCommand().correlationId()).isEqualTo("front-42");
  }

  @Test
  void generatedCorrelationIdGoesToTheCommand() throws Exception {
    when(startCheckout.start(any())).thenReturn(attempt(PIX, null));

    String returned =
        perform(body(PIX, null))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getHeader(CorrelationIdFilter.HEADER);

    assertThat(returned).isNotBlank();
    assertThat(captureCommand().correlationId()).isEqualTo(returned);
  }

  @Test
  void debitCheckoutIsAccepted() throws Exception {
    when(startCheckout.start(any())).thenReturn(attempt(DEBIT, "0002"));

    perform(body(DEBIT, cardJson("4000000000000002"))).andExpect(status().isAccepted());

    assertThat(captureCommand().card()).contains(new CardSnapshot("Ana Souza", "0002"));
  }

  @Test
  void pixCheckoutIsAcceptedWithoutCard() throws Exception {
    when(startCheckout.start(any())).thenReturn(attempt(PIX, null));

    perform(body(PIX, null))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("PROCESSANDO"));

    assertThat(captureCommand().card()).isEmpty();
  }

  @Test
  void simulationHeaderIsIgnoredWhileTheFlagIsOff() throws Exception {
    when(startCheckout.start(any())).thenReturn(attempt(PIX, null));

    mvc.perform(
            post(URL)
                .contentType(MediaType.APPLICATION_JSON)
                .header(CheckoutController.SIMULATION_HEADER, "DECLINE")
                .content(body(PIX, null)))
        .andExpect(status().isAccepted());

    assertThat(captureCommand().hint()).isEqualTo(SimulationHint.NONE);
  }

  // ---------------------------------------------------------------- INVALID_REQUEST (400)

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "[]",
        "{\"cartId\": \"" + "3f2c8a3e-6d1b-4c4e-9b8f-1a2b3c4d5e6f" + "\"}",
        "{\"paymentMethod\": {\"name\": \"Pix\"}}",
        "{\"cartId\": \"nao-e-uuid\", \"paymentMethod\": {\"name\": \"Pix\"}}",
        "{\"cartId\": 123, \"paymentMethod\": {\"name\": \"Pix\"}}",
        "{\"cartId\": \"3f2c8a3e-6d1b-4c4e-9b8f-1a2b3c4d5e6f\", \"paymentMethod\": {}}",
        "{\"cartId\": \"3f2c8a3e-6d1b-4c4e-9b8f-1a2b3c4d5e6f\", \"paymentMethod\": {\"name\": \"\"}}",
        "{\"cartId\": \"3f2c8a3e-6d1b-4c4e-9b8f-1a2b3c4d5e6f\", \"paymentMethod\": \"Pix\"}",
        "{\"cartId\": \"3f2c8a3e-6d1b-4c4e-9b8f-1a2b3c4d5e6f\", \"paymentMethod\": {\"name\": \"Pix\"}",
      })
  void malformedRequestsAreInvalidRequest(String json) throws Exception {
    assertInvalidRequest(perform(json));
  }

  @Test
  void pixWithCardIsInvalidRequest() throws Exception {
    assertInvalidRequest(perform(body(PIX, cardJson(APPROVED_PAN))));
  }

  @Test
  void pixWithAnInvalidCardIsStillInvalidRequest() throws Exception {
    assertInvalidRequest(perform(body(PIX, cardJson("123"))));
  }

  @Test
  void missingBodyIsInvalidRequest() throws Exception {
    assertInvalidRequest(mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)));
  }

  @Test
  void onlyPostIsAccepted() throws Exception {
    mvc.perform(get(URL))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
  }

  // ---------------------------------------------------------------- INVALID_CARD_DATA (422)

  static Stream<Arguments> invalidCards() {
    return Stream.of(
        Arguments.of("PDF com Luhn ligado", CREDIT, cardJson(PDF_PAN)),
        Arguments.of("Luhn inválido", CREDIT, cardJson("4242424242424241")),
        Arguments.of("número com espaços", CREDIT, cardJson("4242 4242 4242 4242")),
        Arguments.of("número curto", CREDIT, cardJson("42424242")),
        Arguments.of("vencido", CREDIT, cardJson("Ana Souza", APPROVED_PAN, "10/26", CVV)),
        Arguments.of("validade malformada", CREDIT, cardJson("Ana", APPROVED_PAN, "1228", CVV)),
        Arguments.of("CVV curto", CREDIT, cardJson("Ana", APPROVED_PAN, "12/28", "12")),
        Arguments.of("CVV longo", CREDIT, cardJson("Ana", APPROVED_PAN, "12/28", "12345")),
        Arguments.of("titular vazio", CREDIT, cardJson(" ", APPROVED_PAN, "12/28", CVV)),
        Arguments.of("titular ausente", DEBIT, cardJson(null, APPROVED_PAN, "12/28", CVV)),
        Arguments.of("tudo ausente", DEBIT, "{}"),
        Arguments.of("crédito sem cartão", CREDIT, null),
        Arguments.of("débito com card null", DEBIT, "null"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("invalidCards")
  void invalidCardDataIsRejectedBeforeTheUseCase(String scenario, String method, String card)
      throws Exception {
    MvcResult result =
        perform(body(method, card))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.errorCode").value("INVALID_CARD_DATA"))
            .andExpect(jsonPath("$.displayType").value("INTERVENTION"))
            .andExpect(jsonPath("$.frontendError.code").value("P-2005"))
            .andReturn();

    assertErrorContract(result);
    verify(startCheckout, never()).start(any());
  }

  @Test
  void cardErrorMixedWithRequestErrorIsInvalidRequest() throws Exception {
    String json =
        "{\"paymentMethod\": {\"name\": \"%s\", \"card\": %s}}".formatted(CREDIT, cardJson("1"));

    assertInvalidRequest(perform(json));
  }

  // ---------------------------------------------------------------- regras do core (RF-10..17)

  static Stream<Arguments> businessErrors() {
    return Stream.of(
        Arguments.of(BusinessError.CART_NOT_FOUND, 404, "BLOCK", "P-2002"),
        Arguments.of(BusinessError.CART_EXPIRED, 410, "BLOCK", "P-2003"),
        Arguments.of(BusinessError.PAYMENT_METHOD_NOT_ALLOWED, 422, "INTERVENTION", "P-2004"),
        Arguments.of(BusinessError.INVALID_CARD_DATA, 422, "INTERVENTION", "P-2005"),
        Arguments.of(BusinessError.INVALID_REQUEST, 400, "INTERVENTION", "P-1000"),
        Arguments.of(BusinessError.CART_ALREADY_PAID, 409, "BLOCK", "P-2006"),
        Arguments.of(BusinessError.PAYMENT_IN_PROGRESS, 409, "INTERVENTION", "P-2007"));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("businessErrors")
  void businessRulesFromTheCoreUseTheErrorContract(
      BusinessError error, int httpStatus, String displayType, String code) throws Exception {
    when(startCheckout.start(any())).thenThrow(new CheckoutException(error, new CartId(CART_ID)));

    MvcResult result =
        perform(body(CREDIT, cardJson(APPROVED_PAN)))
            .andExpect(status().is(httpStatus))
            .andExpect(jsonPath("$.errorCode").value(error.name()))
            .andExpect(jsonPath("$.displayType").value(displayType))
            .andExpect(jsonPath("$.frontendError.code").value(code))
            .andExpect(jsonPath("$.cartId").value(CART_ID.toString()))
            .andReturn();

    assertErrorContract(result);
  }

  @Test
  void unexpectedFailureKeepsTheErrorContract() throws Exception {
    when(startCheckout.start(any())).thenThrow(new IllegalStateException("detalhe interno"));

    MvcResult result =
        perform(body(CREDIT, cardJson(APPROVED_PAN)))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.errorCode").value("UNEXPECTED_ERROR"))
            .andReturn();

    assertErrorContract(result);
  }

  // ---------------------------------------------------------------- dados sensíveis

  @Test
  void panAndCvvNeverReachTheLogs(CapturedOutput output) throws Exception {
    when(startCheckout.start(any()))
        .thenThrow(new CheckoutException(BusinessError.CART_NOT_FOUND, new CartId(CART_ID)));
    String validCard = cardJson("Ana Souza", APPROVED_PAN, "12/28", "4321");
    String expiredCard = cardJson("Ana Souza", APPROVED_PAN, "10/26", "4321");

    perform(body(CREDIT, validCard));
    perform(body(CREDIT, expiredCard));
    perform(body(PIX, validCard));
    perform(body(CREDIT, validCard).replace("}}", "")); // JSON truncado

    assertThat(output.getAll()).doesNotContain(APPROVED_PAN, "4321", "Ana Souza");
  }

  // ---------------------------------------------------------------- apoio

  private ResultActions perform(String json) throws Exception {
    return mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(json));
  }

  private StartCheckoutCommand captureCommand() {
    ArgumentCaptor<StartCheckoutCommand> captor =
        ArgumentCaptor.forClass(StartCheckoutCommand.class);
    verify(startCheckout).start(captor.capture());
    return captor.getValue();
  }

  private void assertInvalidRequest(ResultActions actions) throws Exception {
    MvcResult result =
        actions
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.displayType").value("INTERVENTION"))
            .andExpect(jsonPath("$.frontendError.code").value("P-1000"))
            .andExpect(jsonPath("$.cartId").doesNotExist())
            .andReturn();
    assertErrorContract(result);
    verify(startCheckout, never()).start(any());
  }

  private static void assertErrorContract(MvcResult result) throws Exception {
    String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    ErrorResponseSchema.assertValid(body);
    ErrorResponseSchema.assertNoInternalDetails(body);
  }

  static PaymentAttempt attempt(String method, String lastDigits) {
    return PaymentAttempt.start(
        PaymentAttemptId.newId(),
        new CartId(CART_ID),
        method,
        new Money(new BigDecimal("39.90"), Currency.getInstance("BRL")),
        lastDigits,
        "corr",
        Instant.parse("2026-11-20T12:00:00Z"));
  }
}
