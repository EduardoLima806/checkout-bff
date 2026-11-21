package br.com.desafio.checkout.integration.persistence;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.port.out.CartRepository;
import java.util.Objects;
import java.util.Optional;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter JPA de {@link CartRepository}. Recebe e devolve apenas objetos do domínio.
 *
 * <p>Na atualização só o {@code status} muda (itens e meios são snapshot imutável). A versão do
 * domínio precisa bater com a do banco: se outra transação alterou o carrinho no meio do caminho, a
 * gravação falha com {@link ObjectOptimisticLockingFailureException} em vez de sobrescrever.
 */
public class JpaCartRepository implements CartRepository {

  private final CartEntityRepository carts;

  JpaCartRepository(CartEntityRepository carts) {
    this.carts = Objects.requireNonNull(carts, "carts");
  }

  @Override
  @Transactional
  public Cart save(Cart cart) {
    Objects.requireNonNull(cart, "cart");
    CartEntity entity =
        carts
            .findById(cart.id().value())
            .map(existing -> applyChanges(existing, cart))
            .orElseGet(() -> CartEntityMapper.toNewEntity(cart));
    return CartEntityMapper.toDomain(carts.saveAndFlush(entity));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Cart> findById(CartId id) {
    Objects.requireNonNull(id, "id");
    return carts.findById(id.value()).map(CartEntityMapper::toDomain);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Optional<Cart> findByIdForUpdate(CartId id) {
    Objects.requireNonNull(id, "id");
    return carts.findByIdForUpdate(id.value()).map(CartEntityMapper::toDomain);
  }

  private static CartEntity applyChanges(CartEntity existing, Cart cart) {
    if (existing.version() == null || existing.version() != cart.version()) {
      throw new ObjectOptimisticLockingFailureException(CartEntity.class, cart.id().value());
    }
    existing.changeStatus(cart.status());
    return existing;
  }
}
