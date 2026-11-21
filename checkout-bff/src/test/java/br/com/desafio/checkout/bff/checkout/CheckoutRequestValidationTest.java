package br.com.desafio.checkout.bff.checkout;

import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CLOCK;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CREDIT;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.DEBIT;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PDF_PAN;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PIX;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.card;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.request;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.bff.validation.TestValidators;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Bean Validation do corpo do checkout. O caminho de cada violação importa: em {@code
 * paymentMethod.card...} vira {@code INVALID_CARD_DATA}; nos demais, {@code INVALID_REQUEST}.
 */
class CheckoutRequestValidationTest {

  private final Validator luhnOn = TestValidators.validator(true, CLOCK);
  private final Validator luhnOff = TestValidators.validator(false, CLOCK);

  @ParameterizedTest
  @ValueSource(strings = {CREDIT, DEBIT, "cartão de crédito"})
  void validCardRequestHasNoViolations(String method) {
    assertThat(luhnOn.validate(request(method, card()))).isEmpty();
  }

  @Test
  void pixWithoutCardHasNoViolations() {
    assertThat(luhnOn.validate(request(PIX, null))).isEmpty();
  }

  @Test
  void unknownMethodIsLeftToTheCore() {
    // PAYMENT_METHOD_NOT_ALLOWED vem do core, que conhece os meios do carrinho
    assertThat(luhnOn.validate(request("Boleto", null))).isEmpty();
    assertThat(luhnOn.validate(request("Boleto", card()))).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {CREDIT, DEBIT})
  void cardMethodWithoutCardIsACardViolation(String method) {
    assertThat(paths(luhnOn.validate(request(method, null)))).containsExactly("paymentMethod.card");
  }

  @Test
  void pixWithCardIsAViolationOfTheMethodNotOfTheCard() {
    assertThat(paths(luhnOn.validate(request(PIX, card())))).containsExactly("paymentMethod");
  }

  @Test
  void challengeExampleCardDependsOnTheLuhnFlag() {
    CheckoutRequest pdfExample = request(CREDIT, card(PDF_PAN));

    assertThat(paths(luhnOn.validate(pdfExample))).containsExactly("paymentMethod.card.number");
    assertThat(luhnOff.validate(pdfExample)).isEmpty();
  }

  static Stream<Arguments> invalidCards() {
    return Stream.of(
        Arguments.of(new CardRequest(null, "4242424242424242", "12/28", "123"), "holderName"),
        Arguments.of(new CardRequest("  ", "4242424242424242", "12/28", "123"), "holderName"),
        Arguments.of(
            new CardRequest("x".repeat(129), "4242424242424242", "12/28", "123"), "holderName"),
        Arguments.of(new CardRequest("Ana", null, "12/28", "123"), "number"),
        Arguments.of(new CardRequest("Ana", "4242 4242 4242 4242", "12/28", "123"), "number"),
        Arguments.of(new CardRequest("Ana", "4242424242424242", null, "123"), "expiry"),
        Arguments.of(new CardRequest("Ana", "4242424242424242", "10/26", "123"), "expiry"),
        Arguments.of(new CardRequest("Ana", "4242424242424242", "13/28", "123"), "expiry"),
        Arguments.of(new CardRequest("Ana", "4242424242424242", "12/28", null), "cvv"),
        Arguments.of(new CardRequest("Ana", "4242424242424242", "12/28", "12"), "cvv"),
        Arguments.of(new CardRequest("Ana", "4242424242424242", "12/28", "12345"), "cvv"),
        Arguments.of(new CardRequest("Ana", "4242424242424242", "12/28", "12a"), "cvv"));
  }

  @ParameterizedTest
  @MethodSource("invalidCards")
  void eachInvalidCardFieldIsReportedUnderTheCardPath(CardRequest card, String field) {
    assertThat(paths(luhnOn.validate(request(CREDIT, card))))
        .containsOnly("paymentMethod.card." + field);
  }

  @ParameterizedTest
  @ValueSource(strings = {"123", "1234"})
  void cvvAcceptsThreeOrFourDigits(String cvv) {
    CardRequest card = new CardRequest("Ana", "4242424242424242", "12/28", cvv);
    assertThat(luhnOn.validate(request(CREDIT, card))).isEmpty();
  }

  @Test
  void currentMonthExpiryIsAccepted() {
    CardRequest card = new CardRequest("Ana", "4242424242424242", "11/26", "123");
    assertThat(luhnOn.validate(request(CREDIT, card))).isEmpty();
  }

  @Test
  void missingCartIdAndMethodAreRequestViolations() {
    assertThat(paths(luhnOn.validate(new CheckoutRequest(null, null))))
        .containsExactlyInAnyOrder("cartId", "paymentMethod");
    assertThat(
            paths(
                luhnOn.validate(
                    new CheckoutRequest(
                        CheckoutFixtures.CART_ID, new PaymentMethodRequest(" ", null)))))
        .containsExactly("paymentMethod.name");
  }

  @Test
  void methodNameLongerThanTheColumnIsARequestViolation() {
    assertThat(paths(luhnOn.validate(request("x".repeat(65), null))))
        .containsExactly("paymentMethod.name");
  }

  private static Set<String> paths(Set<ConstraintViolation<CheckoutRequest>> violations) {
    return violations.stream().map(v -> v.getPropertyPath().toString()).collect(Collectors.toSet());
  }
}
