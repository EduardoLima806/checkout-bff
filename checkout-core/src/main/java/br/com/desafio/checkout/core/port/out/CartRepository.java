package br.com.desafio.checkout.core.port.out;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import java.util.Optional;

/** Persistência de carrinhos. */
public interface CartRepository {

  Cart save(Cart cart);

  Optional<Cart> findById(CartId id);

  /** Busca com lock pessimista ({@code SELECT ... FOR UPDATE}); exige transação ativa. */
  Optional<Cart> findByIdForUpdate(CartId id);
}
