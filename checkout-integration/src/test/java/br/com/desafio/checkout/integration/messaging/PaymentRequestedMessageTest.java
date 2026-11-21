package br.com.desafio.checkout.integration.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.events.Externalized;
import tools.jackson.databind.json.JsonMapper;

class PaymentRequestedMessageTest {

  static final PaymentRequested CARD_EVENT =
      new PaymentRequested(
          UUID.randomUUID(),
          UUID.randomUUID(),
          "Cartão de Crédito",
          new BigDecimal("39.90"),
          "BRL",
          "4242",
          SimulationHint.NONE,
          "corr-1");

  @Test
  void roundTripPreservesEveryField() {
    assertThat(PaymentRequestedMessage.from(CARD_EVENT).toEvent()).isEqualTo(CARD_EVENT);
  }

  @Test
  void pixEventHasNoLastDigits() {
    PaymentRequested pix =
        new PaymentRequested(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Pix",
            new BigDecimal("19.90"),
            "BRL",
            null,
            SimulationHint.DECLINE,
            "corr-2");

    PaymentRequestedMessage message = PaymentRequestedMessage.from(pix);

    assertThat(message.lastDigits()).isNull();
    assertThat(message.hint()).isEqualTo(SimulationHint.DECLINE);
    assertThat(message.toEvent()).isEqualTo(pix);
  }

  @Test
  void isExternalizedToThePaymentsExchangeWithThePaymentRequestedKey() {
    Externalized externalized = PaymentRequestedMessage.class.getAnnotation(Externalized.class);

    assertThat(externalized.value()).isEqualTo("checkout.payments::payment.requested");
  }

  @Test
  void jsonCarriesOnlyTheLastDigitsOfTheCard() {
    String json =
        JsonMapper.builder().build().writeValueAsString(PaymentRequestedMessage.from(CARD_EVENT));

    assertThat(json)
        .contains("\"lastDigits\":\"4242\"", "\"amount\":39.90", "\"hint\":\"NONE\"")
        .doesNotContainIgnoringCase("number")
        .doesNotContainIgnoringCase("cvv")
        .doesNotContainIgnoringCase("holder");
  }

  @Test
  void jsonRoundTrip() {
    JsonMapper mapper = JsonMapper.builder().build();
    PaymentRequestedMessage message = PaymentRequestedMessage.from(CARD_EVENT);

    assertThat(mapper.readValue(mapper.writeValueAsString(message), PaymentRequestedMessage.class))
        .isEqualTo(message);
  }

  @Test
  void messageWithMissingFieldsIsRejected() {
    PaymentRequestedMessage incomplete =
        new PaymentRequestedMessage(
            UUID.randomUUID(), null, "Pix", BigDecimal.ONE, "BRL", null, SimulationHint.NONE, "c");

    assertThatNullPointerException().isThrownBy(incomplete::toEvent).withMessage("cartId");
  }

  @Test
  void fromRequiresAnEvent() {
    assertThatNullPointerException().isThrownBy(() -> PaymentRequestedMessage.from(null));
  }
}
