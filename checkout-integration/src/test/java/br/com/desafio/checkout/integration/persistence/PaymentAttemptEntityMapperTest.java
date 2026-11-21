package br.com.desafio.checkout.integration.persistence;

import static br.com.desafio.checkout.integration.persistence.PersistenceFixtures.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class PaymentAttemptEntityMapperTest {

  static Stream<PaymentAttempt> attempts() {
    CartId cartId = CartId.newId();
    PaymentAttempt processing = PersistenceFixtures.cardAttempt(cartId);
    PaymentAttempt approvedCard = PersistenceFixtures.cardAttempt(cartId);
    approvedCard.finish(PaymentOutcome.approved(NOW.plusSeconds(2)));
    PaymentAttempt declinedCard = PersistenceFixtures.cardAttempt(cartId);
    declinedCard.finish(PaymentOutcome.declined(DeclineReason.CARD_DECLINED, NOW.plusSeconds(2)));
    PaymentAttempt approvedPix = PersistenceFixtures.pixAttempt(cartId, NOW);
    approvedPix.finish(PaymentOutcome.approvedPix("000201...6304ABCD", NOW.plusSeconds(2)));
    PaymentAttempt declinedPix = PersistenceFixtures.pixAttempt(cartId, NOW);
    declinedPix.finish(PaymentOutcome.declined(DeclineReason.PIX_DECLINED, NOW.plusSeconds(2)));
    return Stream.of(processing, approvedCard, declinedCard, approvedPix, declinedPix);
  }

  @ParameterizedTest
  @MethodSource("attempts")
  void roundTripKeepsEveryField(PaymentAttempt original) {
    PaymentAttemptEntity entity = PaymentAttemptEntityMapper.toNewEntity(original);

    PaymentAttempt restored = PaymentAttemptEntityMapper.toDomain(entity);

    assertThat(restored).usingRecursiveComparison().isEqualTo(original);
  }

  @Test
  void newEntityIsMarkedNewUntilPersistedOrLoaded() {
    PaymentAttemptEntity entity =
        PaymentAttemptEntityMapper.toNewEntity(PersistenceFixtures.cardAttempt(CartId.newId()));
    assertThat(entity.isNew()).isTrue();

    entity.markNotNew();

    assertThat(entity.isNew()).isFalse();
  }

  @Test
  void onlyTheLastFourDigitsReachTheEntity() {
    PaymentAttempt attempt = PersistenceFixtures.cardAttempt(CartId.newId());

    PaymentAttemptEntity entity = PaymentAttemptEntityMapper.toNewEntity(attempt);

    assertThat(entity.lastDigits()).isEqualTo("4242");
    assertThat(entity.pixCode()).isNull();
    assertThat(entity.declineReason()).isNull();
    assertThat(entity.processedAt()).isNull();
  }
}
