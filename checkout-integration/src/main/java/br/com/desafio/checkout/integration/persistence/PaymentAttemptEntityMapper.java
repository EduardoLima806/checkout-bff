package br.com.desafio.checkout.integration.persistence;

import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;

/** Converte {@link PaymentAttempt} ↔ {@link PaymentAttemptEntity}. */
final class PaymentAttemptEntityMapper {

  private PaymentAttemptEntityMapper() {}

  static PaymentAttemptEntity toNewEntity(PaymentAttempt attempt) {
    return new PaymentAttemptEntity(
        attempt.id().value(),
        attempt.cartId().value(),
        attempt.method(),
        attempt.status(),
        attempt.amount().amount(),
        attempt.amount().currencyCode(),
        attempt.lastDigits().orElse(null),
        attempt.pixCode().orElse(null),
        attempt.declineReason().orElse(null),
        attempt.correlationId(),
        attempt.createdAt(),
        attempt.processedAt().orElse(null));
  }

  static PaymentAttempt toDomain(PaymentAttemptEntity entity) {
    return PaymentAttempt.restore(
        new PaymentAttemptId(entity.getId()),
        new CartId(entity.cartId()),
        entity.method(),
        entity.status(),
        CartEntityMapper.money(entity.amount(), entity.currency()),
        entity.lastDigits(),
        entity.pixCode(),
        entity.declineReason(),
        entity.correlationId(),
        entity.createdAt(),
        entity.processedAt());
  }
}
