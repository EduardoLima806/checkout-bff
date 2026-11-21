package br.com.desafio.checkout.core.port.in;

import br.com.desafio.checkout.core.domain.CardSnapshot;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.SimulationHint;
import java.util.Objects;
import java.util.Optional;

/**
 * Pedido de checkout. O cartão chega apenas como {@link CardSnapshot} (titular e últimos 4
 * dígitos): o core nunca recebe PAN nem CVV.
 *
 * @param correlationId identificador de correlação da requisição; quando {@code null}, o caso de
 *     uso usa o id da tentativa
 */
public record StartCheckoutCommand(
    CartId cartId,
    String methodName,
    Optional<CardSnapshot> card,
    SimulationHint hint,
    String correlationId) {

  public StartCheckoutCommand {
    Objects.requireNonNull(cartId, "cartId");
    Objects.requireNonNull(methodName, "methodName");
    Objects.requireNonNull(card, "card");
    Objects.requireNonNull(hint, "hint");
  }

  public StartCheckoutCommand(
      CartId cartId, String methodName, Optional<CardSnapshot> card, SimulationHint hint) {
    this(cartId, methodName, card, hint, null);
  }
}
