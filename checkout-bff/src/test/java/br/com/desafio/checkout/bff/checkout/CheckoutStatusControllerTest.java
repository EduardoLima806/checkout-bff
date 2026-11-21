package br.com.desafio.checkout.bff.checkout;

import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CART_ID;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CREDIT;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PIX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.desafio.checkout.bff.error.ErrorResponseSchema;
import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.port.in.CheckoutStatusQuery;
import br.com.desafio.checkout.core.port.in.StartCheckoutUseCase;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Contrato do {@code GET /operations/checkout/{cartId}} (PRD RF-28 a RF-33): os cinco resultados
 * possíveis do polling.
 */
@WebMvcTest(CheckoutController.class)
@Import(CheckoutWebTestConfiguration.class)
class CheckoutStatusControllerTest {

  static final String URL = "/operations/checkout/{cartId}";

  @Autowired MockMvc mvc;

  @MockitoBean StartCheckoutUseCase startCheckout;
  @MockitoBean CheckoutStatusQuery checkoutStatus;

  // ---------------------------------------------------------------- PROCESSANDO (RF-28)

  @Test
  void processingAttemptAnswers200WithRetryAfter() throws Exception {
    when(checkoutStatus.get(new CartId(CART_ID))).thenReturn(StatusFixtures.processing(CREDIT));

    mvc.perform(get(URL, CART_ID))
        .andExpect(status().isOk())
        .andExpect(header().string("Retry-After", "1"))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(
            content()
                .json(
                    """
                    {"cartId": "%s", "status": "PROCESSANDO"}\
                    """
                        .formatted(CART_ID),
                    JsonCompareMode.STRICT));
  }

  // ---------------------------------------------------------------- APROVADO (RF-29, RF-30)

  @Test
  void approvedCardFollowsTheSuccessContractOfTheChallenge() throws Exception {
    when(checkoutStatus.get(new CartId(CART_ID)))
        .thenReturn(StatusFixtures.approvedCard(CREDIT, "4242"));

    MvcResult result =
        mvc.perform(get(URL, CART_ID))
            .andExpect(status().isOk())
            .andExpect(header().doesNotExist("Retry-After"))
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(
                content()
                    .json(
                        """
                        {
                          "cartId": "%s",
                          "status": "APROVADO",
                          "paidAt": "2026-11-20T12:00:01Z",
                          "payment": {
                            "method": "Cartão de Crédito",
                            "lastDigits": "4242",
                            "amount": 39.90,
                            "currency": "BRL"
                          },
                          "products": [
                            {"slug": "premium", "name": "Plano Premium", "price": 39.90}
                          ]
                        }
                        """
                            .formatted(CART_ID),
                        JsonCompareMode.STRICT))
            .andReturn();

    // Números com duas casas, como no exemplo do desafio.
    assertThat(body(result)).contains("\"amount\":39.90", "\"price\":39.90");
  }

  @Test
  void approvedPixReplacesLastDigitsWithThePixCode() throws Exception {
    when(checkoutStatus.get(new CartId(CART_ID))).thenReturn(StatusFixtures.approvedPix());

    mvc.perform(get(URL, CART_ID))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("APROVADO"))
        .andExpect(jsonPath("$.payment.method").value(PIX))
        .andExpect(jsonPath("$.payment.pixCode").value(StatusFixtures.PIX_CODE))
        .andExpect(jsonPath("$.payment.lastDigits").doesNotExist())
        .andExpect(jsonPath("$.payment.amount").value(39.90))
        .andExpect(jsonPath("$.payment.currency").value("BRL"));
  }

  // ---------------------------------------------------------------- erros (RF-31 a RF-33)

  @Test
  void declinedPaymentIsTheErrorExampleOfTheChallenge() throws Exception {
    when(checkoutStatus.get(new CartId(CART_ID)))
        .thenThrow(new CheckoutException(BusinessError.PAYMENT_DECLINED, new CartId(CART_ID)));

    MvcResult result =
        mvc.perform(get(URL, CART_ID))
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
                            "primaryButton": {"label": "Tentar novamente", "url": "RETRY"},
                            "secondaryButton": {
                              "label": "Trocar meio de pagamento",
                              "url": "/checkout/pagamento"
                            }
                          }
                        }
                        """
                            .formatted(CART_ID),
                        JsonCompareMode.STRICT))
            .andReturn();

    ErrorResponseSchema.assertValid(body(result));
  }

  @Test
  void unknownCartIsCartNotFound() throws Exception {
    when(checkoutStatus.get(new CartId(CART_ID)))
        .thenThrow(new CheckoutException(BusinessError.CART_NOT_FOUND, new CartId(CART_ID)));

    MvcResult result =
        mvc.perform(get(URL, CART_ID))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("CART_NOT_FOUND"))
            .andExpect(jsonPath("$.displayType").value("BLOCK"))
            .andExpect(jsonPath("$.frontendError.code").value("P-2002"))
            .andExpect(jsonPath("$.cartId").value(CART_ID.toString()))
            .andReturn();

    ErrorResponseSchema.assertValid(body(result));
  }

  @Test
  void cartWithoutCheckoutIsCheckoutNotStarted() throws Exception {
    when(checkoutStatus.get(new CartId(CART_ID)))
        .thenThrow(new CheckoutException(BusinessError.CHECKOUT_NOT_STARTED, new CartId(CART_ID)));

    MvcResult result =
        mvc.perform(get(URL, CART_ID))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("CHECKOUT_NOT_STARTED"))
            .andExpect(jsonPath("$.displayType").value("INTERVENTION"))
            .andExpect(jsonPath("$.frontendError.code").value("P-2008"))
            .andReturn();

    ErrorResponseSchema.assertValid(body(result));
  }

  @Test
  void cartIdThatIsNotAUuidIsInvalidRequest() throws Exception {
    MvcResult result =
        mvc.perform(get(URL, "nao-e-uuid"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"))
            .andReturn();

    ErrorResponseSchema.assertValid(body(result));
    verify(checkoutStatus, never()).get(any());
  }

  @Test
  void unexpectedFailureKeepsTheErrorContract() throws Exception {
    when(checkoutStatus.get(any())).thenThrow(new IllegalStateException("detalhe interno"));

    MvcResult result =
        mvc.perform(get(URL, CART_ID))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.errorCode").value("UNEXPECTED_ERROR"))
            .andReturn();

    ErrorResponseSchema.assertValid(body(result));
    ErrorResponseSchema.assertNoInternalDetails(body(result));
  }

  @Test
  void statusEndpointOnlyAnswersGet() throws Exception {
    mvc.perform(delete(URL, CART_ID))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
  }

  private static String body(MvcResult result) throws Exception {
    return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
