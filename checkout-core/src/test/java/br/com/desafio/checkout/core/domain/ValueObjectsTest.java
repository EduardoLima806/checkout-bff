package br.com.desafio.checkout.core.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ValueObjectsTest {

  @Test
  void cartIdParsesAndPrintsUuid() {
    UUID uuid = UUID.randomUUID();

    assertThat(CartId.of(uuid.toString())).isEqualTo(new CartId(uuid));
    assertThat(new CartId(uuid)).hasToString(uuid.toString());
    assertThat(CartId.newId()).isNotEqualTo(CartId.newId());
    assertThatNullPointerException().isThrownBy(() -> new CartId(null));
  }

  @Test
  void paymentAttemptIdPrintsUuid() {
    UUID uuid = UUID.randomUUID();

    assertThat(new PaymentAttemptId(uuid)).hasToString(uuid.toString());
    assertThat(PaymentAttemptId.newId()).isNotEqualTo(PaymentAttemptId.newId());
    assertThatNullPointerException().isThrownBy(() -> new PaymentAttemptId(null));
  }

  @Test
  void productSlugRejectsBlank() {
    assertThat(new ProductSlug("premium")).hasToString("premium");
    assertThatIllegalArgumentException().isThrownBy(() -> new ProductSlug(" "));
    assertThatNullPointerException().isThrownBy(() -> new ProductSlug(null));
  }

  @Test
  void paymentMethodRejectsBlankName() {
    assertThat(new PaymentMethod("Pix").name()).isEqualTo("Pix");
    assertThatIllegalArgumentException().isThrownBy(() -> new PaymentMethod(""));
  }

  @Test
  void cardSnapshotHasOnlyHolderAndLastDigits() {
    assertThat(CardSnapshot.class.getRecordComponents())
        .extracting(c -> c.getName())
        .containsExactly("holderName", "lastDigits");
  }

  @ParameterizedTest
  @CsvSource({
    "Maria Silva, 4242, true",
    "'   ', 4242, false",
    "Maria Silva, 424, false",
    "Maria Silva, 42a2, false",
    "Maria Silva, 42424, false"
  })
  void cardSnapshotValidity(String holder, String lastDigits, boolean valid) {
    assertThat(new CardSnapshot(holder, lastDigits).isValid()).isEqualTo(valid);
  }

  @Test
  void paymentStatusFinality() {
    assertThat(PaymentStatus.PROCESSANDO.isFinal()).isFalse();
    assertThat(PaymentStatus.APROVADO.isFinal()).isTrue();
    assertThat(PaymentStatus.RECUSADO.isFinal()).isTrue();
  }

  @Test
  void checkoutExceptionCarriesErrorAndOptionalCart() {
    CartId cartId = CartId.newId();

    CheckoutException withCart = new CheckoutException(BusinessError.CART_EXPIRED, cartId);
    CheckoutException withoutCart = new CheckoutException(BusinessError.INVALID_REQUEST);

    assertThat(withCart.error()).isEqualTo(BusinessError.CART_EXPIRED);
    assertThat(withCart.cartId()).contains(cartId);
    assertThat(withCart).hasMessageContaining(cartId.toString());
    assertThat(withoutCart.cartId()).isEmpty();
    assertThat(withoutCart).hasMessage("INVALID_REQUEST");
  }

  @Test
  void externalServiceUnavailableKeepsCause() {
    RuntimeException cause = new RuntimeException("timeout");

    var ex = new ExternalServiceUnavailableException("products", cause);

    assertThat(ex.service()).isEqualTo("products");
    assertThat(ex).hasCause(cause).hasMessageContaining("products");
  }
}
