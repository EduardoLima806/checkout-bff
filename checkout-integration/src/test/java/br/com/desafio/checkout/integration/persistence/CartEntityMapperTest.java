package br.com.desafio.checkout.integration.persistence;

import static br.com.desafio.checkout.integration.persistence.PersistenceFixtures.restoredCart;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartStatus;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.test.util.ReflectionTestUtils;

class CartEntityMapperTest {

  @ParameterizedTest
  @EnumSource(CartStatus.class)
  void roundTripKeepsEveryField(CartStatus status) {
    Cart original = restoredCart(status, 7L);
    CartEntity entity = CartEntityMapper.toNewEntity(original);
    setVersion(entity, 7L);

    Cart restored = CartEntityMapper.toDomain(entity);

    assertThat(restored).usingRecursiveComparison().isEqualTo(original);
  }

  @Test
  void newEntityCopiesColumnsAndLeavesVersionToHibernate() {
    Cart cart = PersistenceFixtures.newCart();

    CartEntity entity = CartEntityMapper.toNewEntity(cart);

    assertThat(entity.id()).isEqualTo(cart.id().value());
    assertThat(entity.status()).isEqualTo(CartStatus.OPEN);
    assertThat(entity.totalAmount()).isEqualTo(new BigDecimal("59.80"));
    assertThat(entity.currency()).isEqualTo("BRL");
    assertThat(entity.version()).isNull();
    assertThat(entity.items())
        .extracting(CartItemEmbeddable::slug, CartItemEmbeddable::unitPrice)
        .containsExactly(
            tuple("premium", new BigDecimal("39.90")), tuple("basico", new BigDecimal("19.90")));
    assertThat(entity.allowedMethods()).containsExactlyElementsOf(cart.allowedMethods());
  }

  @Test
  void unpersistedEntityMapsToVersionZero() {
    Cart cart = PersistenceFixtures.newCart();

    assertThat(CartEntityMapper.toDomain(CartEntityMapper.toNewEntity(cart)).version()).isZero();
  }

  @Test
  void currencyPaddedByCharColumnIsStripped() {
    assertThat(CartEntityMapper.money(new BigDecimal("1.00"), "BRL ").currencyCode())
        .isEqualTo("BRL");
  }

  private static void setVersion(CartEntity entity, long version) {
    ReflectionTestUtils.setField(entity, "version", version);
  }
}
