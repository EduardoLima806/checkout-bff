package br.com.desafio.checkout.integration.persistence;

import static br.com.desafio.checkout.integration.persistence.PersistenceFixtures.newCart;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CartStatus;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.IllegalTransactionStateException;

class JpaCartRepositoryIT extends PersistenceITSupport {

  @Test
  void savesAndReadsCartWithItemsAndPaymentMethodsInOrder() {
    Cart cart = newCart();

    Cart saved = cartRepository.save(cart);
    Cart read = cartRepository.findById(cart.id()).orElseThrow();

    assertThat(saved).usingRecursiveComparison().isEqualTo(cart);
    assertThat(read).usingRecursiveComparison().isEqualTo(cart);
    assertThat(read.items()).extracting(p -> p.slug().value()).containsExactly("premium", "basico");
    assertThat(read.allowedMethods())
        .containsExactly("Cartão de Crédito", "Cartão de Débito", "Pix");
  }

  @Test
  void moneyIsPersistedAndReadWithExactScaleTwo() {
    Cart cart = newCart();
    cartRepository.save(cart);

    Cart read = cartRepository.findById(cart.id()).orElseThrow();

    // BigDecimal.equals compara a escala: 59.80 ≠ 59.8
    assertThat(read.total().amount()).isEqualTo(new BigDecimal("59.80"));
    assertThat(read.items().getFirst().price().amount()).isEqualTo(new BigDecimal("39.90"));
    assertThat(
            jdbc.queryForObject(
                "select total_amount::text from cart where id = ?",
                String.class,
                cart.id().value()))
        .isEqualTo("59.80");
    assertThat(
            jdbc.queryForList(
                "select unit_price::text from cart_item where cart_id = ? order by position",
                String.class,
                cart.id().value()))
        .containsExactly("39.90", "19.90");
  }

  @Test
  void statusChangeUnderLockIsPersistedAndBumpsTheVersion() {
    Cart cart = newCart();
    cartRepository.save(cart);

    Cart updated =
        tx.execute(status -> {
          Cart locked = cartRepository.findByIdForUpdate(cart.id()).orElseThrow();
          locked.startProcessing();
          return cartRepository.save(locked);
        });

    assertThat(updated.status()).isEqualTo(CartStatus.PROCESSING);
    assertThat(updated.version()).isEqualTo(1L);
    Cart read = cartRepository.findById(cart.id()).orElseThrow();
    assertThat(read.status()).isEqualTo(CartStatus.PROCESSING);
    assertThat(read.version()).isEqualTo(1L);
    assertThat(read.items()).hasSize(2);
    assertThat(read.allowedMethods()).hasSize(3);
  }

  @Test
  void staleVersionIsRejectedInsteadOfOverwritten() {
    Cart cart = newCart();
    cartRepository.save(cart);
    Cart stale =
        Cart.restore(
            cart.id(),
            cart.items(),
            cart.allowedMethods(),
            cart.total(),
            CartStatus.PAID,
            cart.createdAt(),
            cart.expiresAt(),
            5L);

    assertThatThrownBy(() -> cartRepository.save(stale))
        .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    assertThat(cartRepository.findById(cart.id()).orElseThrow().status())
        .isEqualTo(CartStatus.OPEN);
  }

  @Test
  void unknownCartIsEmpty() {
    CartId unknown = CartId.newId();

    assertThat(cartRepository.findById(unknown)).isEmpty();
    Optional<Cart> locked = tx.execute(status -> cartRepository.findByIdForUpdate(unknown));
    assertThat(locked).isEmpty();
  }

  @Test
  void findByIdForUpdateRequiresAnActiveTransaction() {
    Cart cart = newCart();
    cartRepository.save(cart);

    assertThatThrownBy(() -> cartRepository.findByIdForUpdate(cart.id()))
        .isInstanceOf(IllegalTransactionStateException.class);
  }

  @Test
  void findByIdForUpdateBlocksASecondTransactionUntilTheFirstCommits() throws Exception {
    Cart cart = newCart();
    cartRepository.save(cart);
    CountDownLatch firstHoldsLock = new CountDownLatch(1);
    CountDownLatch releaseFirst = new CountDownLatch(1);

    try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
      Future<?> first =
          pool.submit(() ->
              tx.executeWithoutResult(status -> {
                Cart locked = cartRepository.findByIdForUpdate(cart.id()).orElseThrow();
                firstHoldsLock.countDown();
                await(releaseFirst);
                locked.startProcessing();
                cartRepository.save(locked);
              }));
      await(firstHoldsLock);

      Future<CartStatus> second =
          pool.submit(() ->
              tx.execute(
                  status -> cartRepository.findByIdForUpdate(cart.id()).orElseThrow().status()));

      // Enquanto a primeira segura o lock, a segunda fica bloqueada no SELECT ... FOR UPDATE...
      assertThatThrownBy(() -> second.get(700, TimeUnit.MILLISECONDS))
          .isInstanceOf(TimeoutException.class);
      // ...mas uma leitura comum (MVCC) não espera e ainda vê o estado anterior.
      assertThat(cartRepository.findById(cart.id()).orElseThrow().status())
          .isEqualTo(CartStatus.OPEN);

      releaseFirst.countDown();
      first.get(10, TimeUnit.SECONDS);

      // Liberada, a segunda transação enxerga o que a primeira gravou.
      assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo(CartStatus.PROCESSING);
    }
  }
}
