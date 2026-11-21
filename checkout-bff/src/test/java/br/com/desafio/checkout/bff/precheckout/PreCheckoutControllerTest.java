package br.com.desafio.checkout.bff.precheckout;

import static br.com.desafio.checkout.bff.precheckout.PreCheckoutMapperTest.BASICO;
import static br.com.desafio.checkout.bff.precheckout.PreCheckoutMapperTest.CART_ID;
import static br.com.desafio.checkout.bff.precheckout.PreCheckoutMapperTest.PREMIUM;
import static br.com.desafio.checkout.bff.precheckout.PreCheckoutMapperTest.cart;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.desafio.checkout.bff.MetricsTestConfiguration;
import br.com.desafio.checkout.bff.error.ErrorResponseFactory;
import br.com.desafio.checkout.bff.error.ErrorResponseSchema;
import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException;
import br.com.desafio.checkout.core.domain.ProductSlug;
import br.com.desafio.checkout.core.port.in.PreCheckoutUseCase;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(PreCheckoutController.class)
@Import({ErrorResponseFactory.class, MetricsTestConfiguration.class})
class PreCheckoutControllerTest {

  private static final String URL = "/operations/pre-checkout";

  @Autowired MockMvc mvc;

  @MockitoBean PreCheckoutUseCase preCheckout;

  // ---------------------------------------------------------------- sucesso

  @Test
  void createsTheCartAndRespondsWithTheChallengeContract() throws Exception {
    when(preCheckout.create(List.of(new ProductSlug("premium")))).thenReturn(cart(PREMIUM));

    MvcResult result =
        perform("{\"products\": [{\"slug\": \"premium\"}]}")
            .andExpect(status().isCreated())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(
                content()
                    .json(
                        """
                        {
                          "cartId": "%s",
                          "products": [
                            {
                              "slug": "premium",
                              "name": "Plano Premium",
                              "description": "Assinatura mensal com catálogo completo",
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
                            .formatted(CART_ID),
                        JsonCompareMode.STRICT))
            .andReturn();

    // Preço como número com duas casas, nunca string ou 39.9
    assertThat(body(result)).contains("\"price\":39.90,");
  }

  @Test
  void passesTheSlugsInTheRequestOrder() throws Exception {
    List<ProductSlug> slugs = List.of(new ProductSlug("premium"), new ProductSlug("basico"));
    when(preCheckout.create(slugs)).thenReturn(cart(PREMIUM, BASICO));

    perform("{\"products\": [{\"slug\": \"premium\"}, {\"slug\": \"basico\"}]}")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.products[0].slug").value("premium"))
        .andExpect(jsonPath("$.products[1].slug").value("basico"))
        .andExpect(jsonPath("$.products.length()").value(2));

    verify(preCheckout).create(slugs);
  }

  @Test
  void ignoresUnknownRequestFields() throws Exception {
    when(preCheckout.create(any())).thenReturn(cart(PREMIUM));

    perform("{\"products\": [{\"slug\": \"premium\", \"quantity\": 2}], \"coupon\": \"X\"}")
        .andExpect(status().isCreated());
  }

  // ---------------------------------------------------------------- INVALID_REQUEST (RF-07)

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"products\": []}",
        "{}",
        "{\"products\": null}",
        "{\"products\": [null]}",
        "{\"products\": [{}]}",
        "{\"products\": [{\"slug\": \"\"}]}",
        "{\"products\": [{\"slug\": \"   \"}]}",
        "{\"products\": [{\"slug\": \" premium \"}]}",
        "{\"products\": [{\"slug\": \"premium\"}, {\"slug\": \"premium\"}]}",
        "{\"products\": [{\"slug\": \"premium\"}, {\"slug\": \"basico\"}, {\"slug\": \"premium\"}]}",
        "{\"products\": \"premium\"}",
        "{\"products\": [{\"slug\": \"premium\"}",
        "[]"
      })
  void invalidRequestsAreRejectedBeforeTheUseCase(String json) throws Exception {
    MvcResult result =
        perform(json)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.displayType").value("INTERVENTION"))
            .andExpect(jsonPath("$.frontendError.code").value("P-1000"))
            .andExpect(jsonPath("$.cartId").doesNotExist())
            .andReturn();

    assertErrorContract(result);
    verify(preCheckout, never()).create(any());
  }

  @Test
  void slugLongerThanTheColumnIsInvalidRequest() throws Exception {
    perform("{\"products\": [{\"slug\": \"" + "x".repeat(65) + "\"}]}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));

    verify(preCheckout, never()).create(any());
  }

  @Test
  void missingBodyIsInvalidRequest() throws Exception {
    MvcResult result =
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"))
            .andReturn();

    assertErrorContract(result);
  }

  // ---------------------------------------------------------------- erros do caso de uso

  @Test
  void unknownSlugIsProductNotFound() throws Exception {
    when(preCheckout.create(any()))
        .thenThrow(new CheckoutException(BusinessError.PRODUCT_NOT_FOUND));

    MvcResult result =
        perform("{\"products\": [{\"slug\": \"inexistente\"}]}")
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_NOT_FOUND"))
            .andExpect(jsonPath("$.displayType").value("BLOCK"))
            .andExpect(jsonPath("$.frontendError.code").value("P-2001"))
            .andExpect(jsonPath("$.frontendError.primaryButton.url").value("/planos"))
            .andExpect(jsonPath("$.cartId").doesNotExist())
            .andReturn();

    assertErrorContract(result);
  }

  @Test
  void upstreamUnavailableIsServiceUnavailable() throws Exception {
    when(preCheckout.create(any()))
        .thenThrow(
            new ExternalServiceUnavailableException(
                "products", new SocketTimeoutException("Read timed out")));

    MvcResult result =
        perform("{\"products\": [{\"slug\": \"premium\"}]}")
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"))
            .andExpect(jsonPath("$.displayType").value("BLOCK"))
            .andExpect(jsonPath("$.frontendError.code").value("P-9001"))
            .andReturn();

    assertErrorContract(result);
  }

  @Test
  void unexpectedFailureKeepsTheErrorContract() throws Exception {
    when(preCheckout.create(any())).thenThrow(new IllegalStateException("detalhe interno"));

    MvcResult result =
        perform("{\"products\": [{\"slug\": \"premium\"}]}")
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.errorCode").value("UNEXPECTED_ERROR"))
            .andReturn();

    assertErrorContract(result);
  }

  @Test
  void onlyPostIsAccepted() throws Exception {
    mvc.perform(get(URL))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("INVALID_REQUEST"));
  }

  // ---------------------------------------------------------------- apoio

  private ResultActions perform(String json) throws Exception {
    return mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(json));
  }

  private static void assertErrorContract(MvcResult result) throws Exception {
    String body = body(result);
    ErrorResponseSchema.assertValid(body);
    ErrorResponseSchema.assertNoInternalDetails(body);
  }

  private static String body(MvcResult result) throws Exception {
    return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
  }
}
