package br.com.desafio.checkout.bff.checkout;

import br.com.desafio.checkout.core.domain.CardSnapshot;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.in.CheckoutStatus;
import br.com.desafio.checkout.core.port.in.StartCheckoutCommand;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/**
 * Conversão entre os DTOs do checkout e o core. Não contém regra de negócio.
 *
 * <p>É aqui que o PAN e o CVV são descartados: do {@link CardRequest} só passam o titular e os
 * últimos 4 dígitos ({@link CardSnapshot}).
 */
final class CheckoutMapper {

  static final String DECLINE = "DECLINE";

  private CheckoutMapper() {}

  /**
   * O request já foi validado pelo Bean Validation.
   *
   * @param correlationId id de correlação da requisição, levado ao evento de pagamento; {@code
   *     null} faz o caso de uso usar o id da tentativa
   */
  static StartCheckoutCommand toCommand(
      CheckoutRequest request, SimulationHint hint, String correlationId) {
    PaymentMethodRequest method = request.paymentMethod();
    return new StartCheckoutCommand(
        new CartId(request.cartId()),
        method.name(),
        Optional.ofNullable(method.card()).map(CheckoutMapper::toSnapshot),
        hint,
        correlationId);
  }

  static CardSnapshot toSnapshot(CardRequest card) {
    return new CardSnapshot(card.holderName(), card.lastDigits());
  }

  /**
   * Header {@code X-Payment-Simulation}: só {@code DECLINE} (sem diferenciar caixa) e só com a
   * simulação ligada; qualquer outro caso é ignorado.
   */
  static SimulationHint toHint(String header, boolean simulationEnabled) {
    return simulationEnabled && header != null && DECLINE.equalsIgnoreCase(header.strip())
        ? SimulationHint.DECLINE
        : SimulationHint.NONE;
  }

  static CheckoutProcessingResponse toProcessing(PaymentAttempt attempt) {
    return new CheckoutProcessingResponse(attempt.cartId().value(), attempt.status().name());
  }

  /**
   * Resposta do polling: {@code PROCESSANDO} ou o contrato de sucesso. A recusa nunca chega aqui: o
   * {@code CheckoutStatusQuery} a devolve como {@code PAYMENT_DECLINED}.
   *
   * @throws IllegalStateException se receber uma tentativa recusada (defeito)
   */
  static CheckoutStatusResponse toStatusResponse(CheckoutStatus status) {
    PaymentAttempt attempt = status.attempt();
    return switch (attempt.status()) {
      case PROCESSANDO -> toProcessing(attempt);
      case APROVADO -> toSuccess(status.cart(), attempt);
      case RECUSADO ->
          throw new IllegalStateException(
              "tentativa recusada " + attempt.id() + " não tem resposta de sucesso");
    };
  }

  /**
   * {@code paidAt} sai com precisão de segundos, como no exemplo do desafio; {@code lastDigits} só
   * no cartão e {@code pixCode} só no Pix (RF-30).
   */
  static CheckoutSuccessResponse toSuccess(Cart cart, PaymentAttempt attempt) {
    Instant paidAt =
        attempt
            .processedAt()
            .orElseThrow(
                () -> new IllegalStateException("tentativa aprovada " + attempt.id() + " sem data"))
            .truncatedTo(ChronoUnit.SECONDS);
    String pixCode = attempt.pixCode().orElse(null);
    String lastDigits = pixCode == null ? attempt.lastDigits().orElse(null) : null;
    return new CheckoutSuccessResponse(
        cart.id().value(),
        attempt.status().name(),
        paidAt,
        new CheckoutSuccessResponse.Payment(
            attempt.method(),
            lastDigits,
            pixCode,
            attempt.amount().amount(),
            attempt.amount().currencyCode()),
        cart.items().stream().map(CheckoutMapper::toProduct).toList());
  }

  private static CheckoutSuccessResponse.ProductResponse toProduct(Product product) {
    return new CheckoutSuccessResponse.ProductResponse(
        product.slug().value(), product.name(), product.price().amount());
  }
}
