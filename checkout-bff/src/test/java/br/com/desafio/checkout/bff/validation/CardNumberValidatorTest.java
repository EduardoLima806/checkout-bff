package br.com.desafio.checkout.bff.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CardNumberValidatorTest {

  /** Exemplo do PDF do desafio: falha no Luhn. */
  static final String PDF_EXAMPLE = "4111111111114242";

  private final CardNumberValidator luhnOn =
      new CardNumberValidator(TestValidators.properties(true));
  private final CardNumberValidator luhnOff =
      new CardNumberValidator(TestValidators.properties(false));

  @ParameterizedTest
  @ValueSource(
      strings = {
        "4242424242424242", // aprova na simulação
        "4000000000000002", // recusa na simulação (final 0002)
        "5555555555554444",
        "378282246310005", // 15 dígitos
        "4111111111111111"
      })
  void luhnValidNumbersPassWithTheCheckOn(String number) {
    assertThat(luhnOn.isValid(number, null)).isTrue();
    assertThat(luhnOff.isValid(number, null)).isTrue();
  }

  @Test
  void challengeExampleFailsWithLuhnOnAndPassesWithLuhnOff() {
    assertThat(luhnOn.isValid(PDF_EXAMPLE, null)).isFalse();
    assertThat(luhnOff.isValid(PDF_EXAMPLE, null)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"4242424242424241", "4000000000000001", "1234567890123"})
  void luhnInvalidNumbersFailOnlyWithTheCheckOn(String number) {
    assertThat(luhnOn.isValid(number, null)).isFalse();
    assertThat(luhnOff.isValid(number, null)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "",
        "   ",
        "4242 4242 4242 4242",
        "4242-4242-4242-4242",
        "42424242424a4242",
        "42424242424", // 11 dígitos
        "42424242424242424242", // 20 dígitos
        "４２４２４２４２４２４２４２４２" // dígitos de largura total
      })
  void malformedNumbersFailRegardlessOfTheFlag(String number) {
    assertThat(luhnOn.isValid(number, null)).isFalse();
    assertThat(luhnOff.isValid(number, null)).isFalse();
  }

  @Test
  void nullIsLeftToNotBlank() {
    assertThat(luhnOn.isValid(null, null)).isTrue();
  }

  @Test
  void requiresTheProperties() {
    assertThatNullPointerException().isThrownBy(() -> new CardNumberValidator(null));
  }

  @Test
  void luhnAlgorithm() {
    assertThat(CardNumberValidator.passesLuhn("79927398713")).isTrue();
    assertThat(CardNumberValidator.passesLuhn("79927398710")).isFalse();
    assertThat(CardNumberValidator.passesLuhn("0")).isTrue();
  }
}
