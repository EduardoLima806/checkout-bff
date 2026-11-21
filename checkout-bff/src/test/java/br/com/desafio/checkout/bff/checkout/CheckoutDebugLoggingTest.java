package br.com.desafio.checkout.bff.checkout;

import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.APPROVED_PAN;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CREDIT;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PDF_PAN;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PIX;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.body;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.cardJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.port.in.CheckoutStatusQuery;
import br.com.desafio.checkout.core.port.in.StartCheckoutUseCase;
import java.util.regex.Pattern;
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
import org.springframework.test.web.servlet.ResultActions;

/**
 * Mesmo com o Spring MVC em DEBUG (diagnóstico em produção), PAN e CVV não podem chegar ao log: os
 * resolvers de exceção ficam fixos em INFO no {@code application.yml}.
 */
@WebMvcTest(
    controllers = CheckoutController.class,
    properties = "logging.level.org.springframework.web=DEBUG")
@Import(CheckoutWebTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class CheckoutDebugLoggingTest {

  /** Valores improváveis em qualquer outra linha de log. */
  private static final String CVV = "7319";

  private static final String HOLDER = "Zulmira Quaresma";

  @Autowired MockMvc mvc;

  @MockitoBean StartCheckoutUseCase startCheckout;

  // GET do polling; coberto pelo CheckoutStatusControllerTest
  @MockitoBean CheckoutStatusQuery checkoutStatus;

  @Test
  void cardDataNeverReachesTheLogsAtDebugLevel(CapturedOutput output) throws Exception {
    when(startCheckout.start(any()))
        .thenThrow(
            new CheckoutException(
                BusinessError.CART_NOT_FOUND, new CartId(CheckoutFixtures.CART_ID)));

    perform(body(CREDIT, cardJson(HOLDER, PDF_PAN, "12/28", CVV)))
        .andExpect(status().isUnprocessableContent()); // Luhn
    perform(body(CREDIT, cardJson(HOLDER, APPROVED_PAN, "10/26", CVV)))
        .andExpect(status().isUnprocessableContent()); // vencido
    perform(body(PIX, cardJson(HOLDER, APPROVED_PAN, "12/28", CVV)))
        .andExpect(status().isBadRequest()); // Pix com cartão
    perform(body(CREDIT, cardJson(HOLDER, APPROVED_PAN, "12/28", CVV)))
        .andExpect(status().isNotFound()); // passa na validação, erro de negócio
    perform(body(CREDIT, cardJson(HOLDER, APPROVED_PAN, "12/28", CVV)).replace("}}", ""))
        .andExpect(status().isBadRequest()); // JSON truncado

    assertThat(output.getAll())
        .as("o DEBUG do Spring MVC precisa estar ativo para o teste valer")
        .contains("DEBUG");
    assertThat(output.getAll()).doesNotContain(PDF_PAN, APPROVED_PAN, HOLDER);
    // CVV como valor isolado: os timestamps do log JSON (ECS) têm microssegundos e podem conter
    // quaisquer 4 dígitos seguidos.
    assertThat(
            Pattern.compile("(?<![0-9A-Za-z])" + CVV + "(?![0-9A-Za-z])").matcher(output.getAll()))
        .as("CVV no log")
        .matches(matcher -> !matcher.find());
  }

  private ResultActions perform(String json) throws Exception {
    return mvc.perform(
        post(CheckoutControllerTest.URL).contentType(MediaType.APPLICATION_JSON).content(json));
  }
}
