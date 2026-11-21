package br.com.desafio.checkout.core.domain;

import static br.com.desafio.checkout.core.Fixtures.ALL_METHODS;
import static br.com.desafio.checkout.core.Fixtures.BASICO;
import static br.com.desafio.checkout.core.Fixtures.FAMILIA;
import static br.com.desafio.checkout.core.Fixtures.NOW;
import static br.com.desafio.checkout.core.Fixtures.PREMIUM;
import static br.com.desafio.checkout.core.Fixtures.TTL;
import static br.com.desafio.checkout.core.Fixtures.cart;
import static br.com.desafio.checkout.core.Fixtures.openCart;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CartTest {

  @Test
  void createComputesTotalAndExpiration() {
    CartId id = CartId.newId();

    Cart cart = Cart.create(id, List.of(BASICO, PREMIUM, FAMILIA), ALL_METHODS, NOW, TTL);

    assertThat(cart.id()).isEqualTo(id);
    assertThat(cart.status()).isEqualTo(CartStatus.OPEN);
    assertThat(cart.total()).isEqualTo(Money.of("119.70", "BRL"));
    assertThat(cart.createdAt()).isEqualTo(NOW);
    assertThat(cart.expiresAt()).isEqualTo(NOW.plus(TTL));
    assertThat(cart.items()).containsExactly(BASICO, PREMIUM, FAMILIA);
    assertThat(cart.allowedMethods()).isEqualTo(ALL_METHODS);
    assertThat(cart.version()).isZero();
  }

  @Test
  void collectionsAreDefensiveCopies() {
    List<Product> items = new ArrayList<>(List.of(PREMIUM));

    Cart cart = Cart.create(CartId.newId(), items, ALL_METHODS, NOW, TTL);
    items.add(BASICO);

    assertThat(cart.items()).containsExactly(PREMIUM);
    assertThatThrownBy(() -> cart.items().add(BASICO))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void rejectsInvalidCreation() {
    CartId id = CartId.newId();
    assertThatIllegalArgumentException()
        .isThrownBy(() -> Cart.create(id, List.of(), ALL_METHODS, NOW, TTL));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            Cart.restore(
                id, List.of(PREMIUM), ALL_METHODS, PREMIUM.price(), CartStatus.OPEN, NOW, NOW, 0L));
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            Cart.restore(
                id,
                List.of(),
                ALL_METHODS,
                PREMIUM.price(),
                CartStatus.OPEN,
                NOW,
                NOW.plus(TTL),
                0L));
  }

  @Test
  void expirationIsInclusiveOfExpiresAt() {
    Cart cart = openCart();

    assertThat(cart.isExpired(NOW.plus(TTL).minusMillis(1))).isFalse();
    assertThat(cart.isExpired(NOW.plus(TTL))).isTrue();
  }

  @Test
  void allowsOnlyMethodsFromPreCheckout() {
    Cart cart = Cart.create(CartId.newId(), List.of(PREMIUM), List.of("Pix"), NOW, TTL);

    assertThat(cart.allows("Pix")).isTrue();
    assertThat(cart.allows("Cartão de Crédito")).isFalse();
  }

  @Test
  void validTransitionsOpenProcessingPaid() {
    Cart cart = openCart();

    cart.startProcessing();
    assertThat(cart.status()).isEqualTo(CartStatus.PROCESSING);
    cart.markPaid();
    assertThat(cart.status()).isEqualTo(CartStatus.PAID);
  }

  @Test
  void declineReopensCartForNewAttempt() {
    Cart cart = openCart();
    cart.startProcessing();

    cart.reopen();

    assertThat(cart.status()).isEqualTo(CartStatus.OPEN);
    cart.startProcessing();
    assertThat(cart.status()).isEqualTo(CartStatus.PROCESSING);
  }

  @Test
  void invalidTransitionsThrow() {
    Cart open = openCart();
    assertThatIllegalStateException().isThrownBy(open::markPaid);
    assertThatIllegalStateException().isThrownBy(open::reopen);

    Cart processing = cart(CartStatus.PROCESSING, NOW.plus(TTL));
    assertThatIllegalStateException().isThrownBy(processing::startProcessing);

    Cart paid = cart(CartStatus.PAID, NOW.plus(TTL));
    assertThatIllegalStateException().isThrownBy(paid::startProcessing);
    assertThatIllegalStateException().isThrownBy(paid::markPaid);
    assertThatIllegalStateException().isThrownBy(paid::reopen);
    assertThat(paid.status()).isEqualTo(CartStatus.PAID);
  }

  @Test
  void ensureCheckoutCanStartOnOpenValidCart() {
    assertThatCode(() -> openCart().ensureCheckoutCanStart(NOW)).doesNotThrowAnyException();
  }

  @Test
  void ensureCheckoutCanStartRejectsExpiredCart() {
    Cart cart = cart(CartStatus.OPEN, NOW);

    assertThatThrownBy(() -> cart.ensureCheckoutCanStart(NOW))
        .isInstanceOfSatisfying(
            CheckoutException.class,
            ex -> {
              assertThat(ex.error()).isEqualTo(BusinessError.CART_EXPIRED);
              assertThat(ex.cartId()).contains(cart.id());
            });
  }

  @Test
  void stateTakesPrecedenceOverExpiration() {
    Cart paidAndExpired = cart(CartStatus.PAID, NOW.minusSeconds(1));
    Cart processingAndExpired = cart(CartStatus.PROCESSING, NOW.minusSeconds(1));

    assertThatThrownBy(() -> paidAndExpired.ensureCheckoutCanStart(NOW))
        .extracting(ex -> ((CheckoutException) ex).error())
        .isEqualTo(BusinessError.CART_ALREADY_PAID);
    assertThatThrownBy(() -> processingAndExpired.ensureCheckoutCanStart(NOW))
        .extracting(ex -> ((CheckoutException) ex).error())
        .isEqualTo(BusinessError.PAYMENT_IN_PROGRESS);
  }

  @Test
  void restoreKeepsPersistedState() {
    Cart cart = cart(CartStatus.PROCESSING, NOW.plus(TTL));

    assertThat(cart.status()).isEqualTo(CartStatus.PROCESSING);
    assertThat(cart.version()).isEqualTo(3L);
    assertThat(cart.total()).isEqualTo(PREMIUM.price());
  }
}
