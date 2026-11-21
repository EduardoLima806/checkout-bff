package br.com.desafio.checkout.bff.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.desafio.checkout.bff.MetricsTestConfiguration;
import br.com.desafio.checkout.bff.error.ErrorResponseFactory;
import br.com.desafio.checkout.bff.precheckout.PreCheckoutController;
import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import br.com.desafio.checkout.core.port.in.PreCheckoutUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Métricas e log de transição do pré-checkout, medidos na escrita da resposta. */
@WebMvcTest(PreCheckoutController.class)
@Import({ErrorResponseFactory.class, MetricsTestConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class CheckoutMetricsAdviceTest {

  private static final String BODY = "{\"products\": [{\"slug\": \"premium\"}]}";

  @Autowired MockMvc mvc;
  @Autowired MeterRegistry registry;

  @MockitoBean PreCheckoutUseCase preCheckout;

  /** O contexto (e o registry) é reaproveitado entre os testes. */
  @BeforeEach
  void clearMetrics() {
    registry.clear();
  }

  @Test
  void successfulPreCheckoutIsCountedAndLoggedWithTheCartId(CapturedOutput output)
      throws Exception {
    Cart cart = cart();
    when(preCheckout.create(any())).thenReturn(cart);

    perform(BODY).andExpect(status().isCreated());

    assertThat(preCheckouts("success")).isEqualTo(1);
    assertThat(registry.find("checkout.errors").counter()).isNull();
    assertThat(output.getOut()).contains("Carrinho " + cart.id() + " criado");
  }

  @Test
  void businessErrorIsCountedAsOutcomeAndError() throws Exception {
    when(preCheckout.create(any()))
        .thenThrow(new CheckoutException(BusinessError.PRODUCT_NOT_FOUND));

    perform(BODY).andExpect(status().isUnprocessableContent());

    assertThat(preCheckouts("PRODUCT_NOT_FOUND")).isEqualTo(1);
    assertThat(errors("PRODUCT_NOT_FOUND")).isEqualTo(1);
  }

  @Test
  void upstreamFailureIsCountedAsServiceUnavailable() throws Exception {
    when(preCheckout.create(any()))
        .thenThrow(new ExternalServiceUnavailableException("products", new RuntimeException()));

    perform(BODY).andExpect(status().isServiceUnavailable());

    assertThat(preCheckouts("SERVICE_UNAVAILABLE")).isEqualTo(1);
    assertThat(errors("SERVICE_UNAVAILABLE")).isEqualTo(1);
  }

  @Test
  void validationFailureBeforeTheControllerIsAlsoCounted() throws Exception {
    perform("{\"products\": []}").andExpect(status().isBadRequest());

    assertThat(preCheckouts("INVALID_REQUEST")).isEqualTo(1);
    assertThat(errors("INVALID_REQUEST")).isEqualTo(1);
  }

  @Test
  void errorsOutsideThePreCheckoutDoNotCountAsPreCheckout() throws Exception {
    mvc.perform(
            post("/operations/inexistente").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().is4xxClientError());

    assertThat(registry.find("checkout.precheckout").counter()).isNull();
  }

  private org.springframework.test.web.servlet.ResultActions perform(String json) throws Exception {
    return mvc.perform(
        post(PreCheckoutController.PATH).contentType(MediaType.APPLICATION_JSON).content(json));
  }

  private double preCheckouts(String outcome) {
    return registry.get("checkout.precheckout").tag("outcome", outcome).counter().count();
  }

  private double errors(String errorCode) {
    return registry.get("checkout.errors").tag("errorCode", errorCode).counter().count();
  }

  private static Cart cart() {
    Product premium =
        new Product(
            new ProductSlug("premium"),
            "Premium",
            "Plano Premium",
            new Money(new BigDecimal("39.90"), Currency.getInstance("BRL")));
    return Cart.create(
        CartId.newId(), List.of(premium), List.of("Pix"), Instant.now(), Duration.ofMinutes(30));
  }
}
