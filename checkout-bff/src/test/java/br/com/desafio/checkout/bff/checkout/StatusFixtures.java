package br.com.desafio.checkout.bff.checkout;

import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.CART_ID;
import static br.com.desafio.checkout.bff.checkout.CheckoutFixtures.PIX;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CartStatus;
import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import br.com.desafio.checkout.core.port.in.CheckoutStatus;
import java.time.Instant;
import java.util.List;

/** Carrinho e tentativas prontos para os testes do polling. */
final class StatusFixtures {

  static final Instant CREATED_AT = Instant.parse("2026-11-20T12:00:00Z");

  /** Com frações de segundo: a resposta deve truncá-las. */
  static final Instant PROCESSED_AT = Instant.parse("2026-11-20T12:00:01.734512Z");

  static final String PIX_CODE = "00020101021226500014br.gov.bcb.pix6304ABCD";
  static final Money AMOUNT = Money.of("39.90", "BRL");

  static final Product PREMIUM =
      new Product(
          new ProductSlug("premium"),
          "Plano Premium",
          "Assinatura mensal com catálogo completo",
          AMOUNT);

  private StatusFixtures() {}

  static Cart cart(CartStatus status) {
    return Cart.restore(
        new CartId(CART_ID),
        List.of(PREMIUM),
        List.of("Cartão de Crédito", "Cartão de Débito", PIX),
        AMOUNT,
        status,
        CREATED_AT.minusSeconds(60),
        CREATED_AT.plusSeconds(1_800),
        2L);
  }

  static CheckoutStatus processing(String method) {
    return new CheckoutStatus(
        cart(CartStatus.PROCESSING),
        PaymentAttempt.start(
            PaymentAttemptId.newId(),
            new CartId(CART_ID),
            method,
            AMOUNT,
            PIX.equals(method) ? null : "4242",
            "corr",
            CREATED_AT));
  }

  static CheckoutStatus approvedCard(String method, String lastDigits) {
    return new CheckoutStatus(
        cart(CartStatus.PAID), attempt(method, lastDigits, null, PaymentStatus.APROVADO));
  }

  static CheckoutStatus approvedPix() {
    return new CheckoutStatus(
        cart(CartStatus.PAID), attempt(PIX, null, PIX_CODE, PaymentStatus.APROVADO));
  }

  static PaymentAttempt attempt(
      String method, String lastDigits, String pixCode, PaymentStatus status) {
    return PaymentAttempt.restore(
        PaymentAttemptId.newId(),
        new CartId(CART_ID),
        method,
        status,
        AMOUNT,
        lastDigits,
        pixCode,
        status == PaymentStatus.RECUSADO ? DeclineReason.CARD_DECLINED : null,
        "corr",
        CREATED_AT,
        PROCESSED_AT);
  }
}
