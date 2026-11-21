package br.com.desafio.checkout.core.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class PaymentMethodTypeTest {

  @ParameterizedTest
  @CsvSource({
    "Cartão de Crédito, CREDIT_CARD, true",
    "cartao de credito, CREDIT_CARD, true",
    "Cartão de Débito, DEBIT_CARD, true",
    "' PIX ', PIX, false"
  })
  void resolvesKnownNames(String name, PaymentMethodType expected, boolean requiresCard) {
    assertThat(PaymentMethodType.fromName(name)).contains(expected);
    assertThat(expected.requiresCard()).isEqualTo(requiresCard);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"Boleto", ""})
  void unknownNamesAreEmpty(String name) {
    assertThat(PaymentMethodType.fromName(name)).isEmpty();
  }
}
