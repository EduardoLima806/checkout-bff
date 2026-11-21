package br.com.desafio.checkout.bff.checkout;

import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.APPROVED_PAN;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CREDIT;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CVV;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.card;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.request;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CardRequestTest {

  @Test
  void toStringMasksEverythingButTheLastFourDigits() {
    String text = card().toString();

    assertThat(text)
        .isEqualTo("CardRequest[holderName=***, number=************4242, expiry=***, cvv=***]")
        .doesNotContain(APPROVED_PAN, "424242424242", CVV, "Ana Souza", "12/28");
  }

  @Test
  void enclosingRequestsInheritTheMask() {
    String text = request(CREDIT, card()).toString();

    assertThat(text).contains("************4242").doesNotContain(APPROVED_PAN, "cvv=" + CVV);
  }

  @Test
  void toStringDoesNotLeakShortOrMissingNumbers() {
    assertThat(new CardRequest(null, null, null, null).toString())
        .isEqualTo("CardRequest[holderName=***, number=***, expiry=***, cvv=***]");
    assertThat(new CardRequest("A", "123", "12/28", "123").toString()).contains("number=***");
  }

  @Test
  void lastDigitsAreTheFinalFourCharacters() {
    assertThat(card().lastDigits()).isEqualTo("4242");
    assertThat(card("4000000000000002").lastDigits()).isEqualTo("0002");
    assertThat(card("123").lastDigits()).isNull();
    assertThat(card(null).lastDigits()).isNull();
  }
}
