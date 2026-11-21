package br.com.desafio.checkout.bff.checkout;

import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CREDIT;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PDF_PAN;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PIX;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.body;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.cardJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.desafio.checkout.core.domain.CardSnapshot;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.in.CheckoutStatusQuery;
import br.com.desafio.checkout.core.port.in.StartCheckoutCommand;
import br.com.desafio.checkout.core.port.in.StartCheckoutUseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Checkout com as flags invertidas: Luhn desligado e simulação ligada (como em {@code dev}). */
@WebMvcTest(
    controllers = CheckoutController.class,
    properties = {"checkout.card.luhn-check-enabled=false", "checkout.simulation.enabled=true"})
@Import(CheckoutWebTestConfiguration.class)
class CheckoutControllerFlagsTest {

  @Autowired MockMvc mvc;

  @MockitoBean StartCheckoutUseCase startCheckout;

  // GET do polling; coberto pelo CheckoutStatusControllerTest
  @MockitoBean CheckoutStatusQuery checkoutStatus;

  @Test
  void challengeExampleCardIsAcceptedWithLuhnOff() throws Exception {
    when(startCheckout.start(any())).thenReturn(CheckoutControllerTest.attempt(CREDIT, "4242"));

    mvc.perform(
            post(CheckoutControllerTest.URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(CREDIT, cardJson(PDF_PAN))))
        .andExpect(status().isAccepted());

    assertThat(captureCommand().card()).contains(new CardSnapshot("Ana Souza", "4242"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"DECLINE", "decline"})
  void declineHeaderBecomesTheSimulationHint(String header) throws Exception {
    when(startCheckout.start(any())).thenReturn(CheckoutControllerTest.attempt(PIX, null));

    pix(header).andExpect(status().isAccepted());

    assertThat(captureCommand().hint()).isEqualTo(SimulationHint.DECLINE);
  }

  @Test
  void unknownHeaderValueIsIgnored() throws Exception {
    when(startCheckout.start(any())).thenReturn(CheckoutControllerTest.attempt(PIX, null));

    pix("APPROVE").andExpect(status().isAccepted());

    assertThat(captureCommand().hint()).isEqualTo(SimulationHint.NONE);
  }

  @Test
  void missingHeaderMeansNoSimulation() throws Exception {
    when(startCheckout.start(any())).thenReturn(CheckoutControllerTest.attempt(PIX, null));

    mvc.perform(
            post(CheckoutControllerTest.URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(PIX, null)))
        .andExpect(status().isAccepted());

    assertThat(captureCommand().hint()).isEqualTo(SimulationHint.NONE);
  }

  private ResultActions pix(String header) throws Exception {
    return mvc.perform(
        post(CheckoutControllerTest.URL)
            .contentType(MediaType.APPLICATION_JSON)
            .header(CheckoutController.SIMULATION_HEADER, header)
            .content(body(PIX, null)));
  }

  private StartCheckoutCommand captureCommand() {
    ArgumentCaptor<StartCheckoutCommand> captor =
        ArgumentCaptor.forClass(StartCheckoutCommand.class);
    verify(startCheckout).start(captor.capture());
    return captor.getValue();
  }
}
