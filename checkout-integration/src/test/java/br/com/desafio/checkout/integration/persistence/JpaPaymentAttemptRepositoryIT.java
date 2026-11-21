package br.com.desafio.checkout.integration.persistence;

import static br.com.desafio.checkout.integration.persistence.PersistenceFixtures.NOW;
import static br.com.desafio.checkout.integration.persistence.PersistenceFixtures.cardAttempt;
import static br.com.desafio.checkout.integration.persistence.PersistenceFixtures.newCart;
import static br.com.desafio.checkout.integration.persistence.PersistenceFixtures.pixAttempt;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CartStatus;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class JpaPaymentAttemptRepositoryIT extends PersistenceITSupport {

  private CartId cartId;

  @BeforeEach
  void persistCart() {
    Cart cart = newCart();
    cartRepository.save(cart);
    cartId = cart.id();
  }

  @Test
  void savesAndReadsTheLatestAttemptWithEveryField() {
    PaymentAttempt attempt = cardAttempt(cartId);

    PaymentAttempt saved = attemptRepository.save(attempt);
    PaymentAttempt read = attemptRepository.findLatestByCart(cartId).orElseThrow();

    assertThat(saved).usingRecursiveComparison().isEqualTo(attempt);
    assertThat(read).usingRecursiveComparison().isEqualTo(attempt);
    assertThat(read.amount().amount()).isEqualTo(new BigDecimal("59.80"));
    assertThat(read.lastDigits()).contains("4242");
  }

  @Test
  void noAttemptMeansEmpty() {
    assertThat(attemptRepository.findLatestByCart(cartId)).isEmpty();
  }

  @Test
  void secondProcessingAttemptForTheSameCartFailsWithPaymentInProgress() {
    attemptRepository.save(cardAttempt(cartId));

    assertThatThrownBy(() -> attemptRepository.save(pixAttempt(cartId, NOW.plusSeconds(5))))
        .isInstanceOfSatisfying(
            CheckoutException.class,
            e -> {
              assertThat(e.error()).isEqualTo(BusinessError.PAYMENT_IN_PROGRESS);
              assertThat(e.cartId()).contains(cartId);
            });
    assertThat(countAttempts()).isEqualTo(1);
  }

  @Test
  void approvedAttemptAlsoBlocksANewAttempt() {
    PaymentAttempt first = attemptRepository.save(cardAttempt(cartId));
    attemptRepository.finalizeIfProcessing(first.id(), PaymentOutcome.approved(NOW));

    assertThatThrownBy(() -> attemptRepository.save(pixAttempt(cartId, NOW.plusSeconds(5))))
        .isInstanceOfSatisfying(
            CheckoutException.class,
            e -> assertThat(e.error()).isEqualTo(BusinessError.PAYMENT_IN_PROGRESS));
  }

  @Test
  void declinedAttemptAllowsANewAttemptOnTheSameCart() {
    PaymentAttempt first = attemptRepository.save(cardAttempt(cartId));
    attemptRepository.finalizeIfProcessing(
        first.id(), PaymentOutcome.declined(DeclineReason.CARD_DECLINED, NOW.plusSeconds(2)));

    PaymentAttempt retry = attemptRepository.save(pixAttempt(cartId, NOW.plusSeconds(10)));

    assertThat(attemptRepository.findLatestByCart(cartId).orElseThrow().id()).isEqualTo(retry.id());
    assertThat(countAttempts()).isEqualTo(2);
  }

  @Test
  void concurrentInsertsLetExactlyOneAttemptThrough() throws Exception {
    int contenders = 8;
    CountDownLatch start = new CountDownLatch(1);
    List<Future<PaymentAttempt>> results = new ArrayList<>();

    try (ExecutorService pool = Executors.newFixedThreadPool(contenders)) {
      for (int i = 0; i < contenders; i++) {
        Callable<PaymentAttempt> insert =
            () -> {
              await(start);
              return attemptRepository.save(cardAttempt(cartId));
            };
        results.add(pool.submit(insert));
      }
      start.countDown();

      int succeeded = 0;
      int inProgress = 0;
      for (Future<PaymentAttempt> result : results) {
        try {
          result.get(10, TimeUnit.SECONDS);
          succeeded++;
        } catch (ExecutionException e) {
          assertThat(e.getCause())
              .isInstanceOfSatisfying(
                  CheckoutException.class,
                  ce -> assertThat(ce.error()).isEqualTo(BusinessError.PAYMENT_IN_PROGRESS));
          inProgress++;
        }
      }

      assertThat(succeeded).isEqualTo(1);
      assertThat(inProgress).isEqualTo(contenders - 1);
    }
    assertThat(countAttempts()).isEqualTo(1);
  }

  @Test
  void finalizeIfProcessingOnlyAppliesTheFirstOutcome() {
    PaymentAttempt attempt = attemptRepository.save(pixAttempt(cartId, NOW));
    Instant approvedAt = NOW.plusSeconds(1);

    boolean first =
        attemptRepository.finalizeIfProcessing(
            attempt.id(), PaymentOutcome.approvedPix("000201PIX", approvedAt));
    boolean second =
        attemptRepository.finalizeIfProcessing(
            attempt.id(),
            PaymentOutcome.declined(DeclineReason.PIX_DECLINED, approvedAt.plusSeconds(5)));

    assertThat(first).isTrue();
    assertThat(second).isFalse();
    PaymentAttempt read = attemptRepository.findLatestByCart(cartId).orElseThrow();
    assertThat(read.status()).isEqualTo(PaymentStatus.APROVADO);
    assertThat(read.pixCode()).contains("000201PIX");
    assertThat(read.declineReason()).isEmpty();
    assertThat(read.processedAt()).contains(approvedAt);
  }

  @Test
  void finalizeIfProcessingOnUnknownAttemptChangesNothing() {
    assertThat(
            attemptRepository.finalizeIfProcessing(
                PaymentAttemptId.newId(), PaymentOutcome.approved(NOW)))
        .isFalse();
  }

  @Test
  void readsInTheSameTransactionSeeTheFinalizedState() {
    PaymentAttempt attempt = attemptRepository.save(cardAttempt(cartId));

    PaymentStatus statusAfterFinalize =
        tx.execute(status -> {
          attemptRepository.findLatestByCart(cartId).orElseThrow(); // fica no contexto
          attemptRepository.finalizeIfProcessing(
              attempt.id(), PaymentOutcome.declined(DeclineReason.CARD_DECLINED, NOW));
          return attemptRepository.findLatestByCart(cartId).orElseThrow().status();
        });

    assertThat(statusAfterFinalize).isEqualTo(PaymentStatus.RECUSADO);
  }

  @Test
  void savingAnExistingAttemptUpdatesItsResult() {
    PaymentAttempt attempt = attemptRepository.save(cardAttempt(cartId));
    attempt.finish(PaymentOutcome.declined(DeclineReason.TIMEOUT, NOW.plusSeconds(120)));

    attemptRepository.save(attempt);

    PaymentAttempt read = attemptRepository.findLatestByCart(cartId).orElseThrow();
    assertThat(read).usingRecursiveComparison().isEqualTo(attempt);
    assertThat(countAttempts()).isEqualTo(1);
  }

  @Test
  void otherIntegrityViolationsAreNotDisguisedAsPaymentInProgress() {
    PaymentAttempt orphan = cardAttempt(CartId.newId());

    assertThatThrownBy(() -> attemptRepository.save(orphan))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void processingSequenceLockFinalizeAndSaveCartInOneTransaction() {
    // Mesma sequência do ProcessPaymentService: o finalizeIfProcessing limpa o contexto de
    // persistência (o carrinho travado fica destacado) e o save do carrinho precisa continuar
    // funcionando na mesma transação.
    PaymentAttempt attempt = attemptRepository.save(cardAttempt(cartId));
    tx.executeWithoutResult(status -> {
      Cart cart = cartRepository.findByIdForUpdate(cartId).orElseThrow();
      cart.startProcessing();
      cartRepository.save(cart);
    });

    tx.executeWithoutResult(status -> {
      Cart cart = cartRepository.findByIdForUpdate(cartId).orElseThrow();
      assertThat(attemptRepository.finalizeIfProcessing(attempt.id(), PaymentOutcome.approved(NOW)))
          .isTrue();
      cart.markPaid();
      cartRepository.save(cart);
    });

    assertThat(cartRepository.findById(cartId).orElseThrow().status()).isEqualTo(CartStatus.PAID);
    assertThat(attemptRepository.findLatestByCart(cartId).orElseThrow().status())
        .isEqualTo(PaymentStatus.APROVADO);
  }

  @Test
  void longCorrelationIdFromTheClientIsAccepted() {
    PaymentAttempt attempt =
        PaymentAttempt.start(
            PaymentAttemptId.newId(),
            cartId,
            "Pix",
            Money.of("59.80", "BRL"),
            null,
            "x".repeat(1_000),
            NOW);

    assertThat(attemptRepository.save(attempt).correlationId()).hasSize(1_000);
  }

  // ---------------------------------------------------------------- varredura de tentativas presas

  @Test
  void findsOnlyProcessingAttemptsCreatedBeforeTheCutoffOldestFirst() {
    PaymentAttempt newestStuck = attemptRepository.save(pixAttempt(cartId, NOW.minusSeconds(200)));
    PaymentAttempt oldestStuck =
        attemptRepository.save(pixAttempt(persistedCart(), NOW.minusSeconds(900)));
    attemptRepository.save(pixAttempt(persistedCart(), NOW.minusSeconds(60))); // recente
    PaymentAttempt finalized =
        attemptRepository.save(pixAttempt(persistedCart(), NOW.minusSeconds(600)));
    attemptRepository.finalizeIfProcessing(finalized.id(), PaymentOutcome.approved(NOW));

    List<PaymentAttempt> stuck =
        attemptRepository.findProcessingCreatedBefore(NOW.minusSeconds(120), 10);

    assertThat(stuck)
        .extracting(PaymentAttempt::id)
        .containsExactly(oldestStuck.id(), newestStuck.id());
    assertThat(stuck).allMatch(attempt -> attempt.status() == PaymentStatus.PROCESSANDO);
  }

  @Test
  void cutoffIsExclusiveAndTheLimitIsHonoured() {
    attemptRepository.save(pixAttempt(cartId, NOW.minusSeconds(300)));
    attemptRepository.save(pixAttempt(persistedCart(), NOW.minusSeconds(400)));
    attemptRepository.save(pixAttempt(persistedCart(), NOW.minusSeconds(120)));

    assertThat(attemptRepository.findProcessingCreatedBefore(NOW.minusSeconds(120), 1))
        .singleElement()
        .extracting(PaymentAttempt::createdAt)
        .isEqualTo(NOW.minusSeconds(400));
    assertThat(attemptRepository.findProcessingCreatedBefore(NOW.minusSeconds(120), 10)).hasSize(2);
  }

  @Test
  void nonPositiveLimitIsRejected() {
    assertThatThrownBy(() -> attemptRepository.findProcessingCreatedBefore(NOW, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void sweeperQueryUsesThePartialIndexDefinition() {
    String definition =
        jdbc.queryForObject(
            "select indexdef from pg_indexes where indexname = 'ix_attempt_processing_created'",
            String.class);

    assertThat(definition).contains("(created_at)").contains("WHERE").contains("PROCESSANDO");
  }

  private CartId persistedCart() {
    Cart cart = newCart();
    cartRepository.save(cart);
    return cart.id();
  }

  private int countAttempts() {
    return jdbc.queryForObject(
        "select count(*) from payment_attempt where cart_id = ?", Integer.class, cartId.value());
  }
}
