package br.com.desafio.checkout.core.application;

import static br.com.desafio.checkout.core.Fixtures.ALL_METHODS;
import static br.com.desafio.checkout.core.Fixtures.BASICO;
import static br.com.desafio.checkout.core.Fixtures.CLOCK;
import static br.com.desafio.checkout.core.Fixtures.FAMILIA;
import static br.com.desafio.checkout.core.Fixtures.NOW;
import static br.com.desafio.checkout.core.Fixtures.PREMIUM;
import static br.com.desafio.checkout.core.Fixtures.TTL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartStatus;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException;
import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentMethod;
import br.com.desafio.checkout.core.domain.ProductSlug;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentMethodCatalog;
import br.com.desafio.checkout.core.port.out.ProductCatalog;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PreCheckoutServiceTest {

  @Mock private ProductCatalog productCatalog;
  @Mock private PaymentMethodCatalog paymentMethodCatalog;
  @Mock private CartRepository cartRepository;

  private PreCheckoutService service;

  @BeforeEach
  void setUp() {
    service =
        new PreCheckoutService(productCatalog, paymentMethodCatalog, cartRepository, CLOCK, TTL);
  }

  private static List<ProductSlug> slugs(String... values) {
    return Arrays.stream(values).map(ProductSlug::new).toList();
  }

  @Test
  void createsCartWithRequestedProductsInRequestOrder() {
    when(productCatalog.findAll()).thenReturn(List.of(BASICO, PREMIUM, FAMILIA));
    when(paymentMethodCatalog.findAvailable())
        .thenReturn(ALL_METHODS.stream().map(PaymentMethod::new).toList());
    when(cartRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    Cart cart = service.create(slugs("familia", "basico"));

    assertThat(cart.items()).containsExactly(FAMILIA, BASICO);
    assertThat(cart.total()).isEqualTo(Money.of("79.80", "BRL"));
    assertThat(cart.allowedMethods()).isEqualTo(ALL_METHODS);
    assertThat(cart.status()).isEqualTo(CartStatus.OPEN);
    assertThat(cart.createdAt()).isEqualTo(NOW);
    assertThat(cart.expiresAt()).isEqualTo(NOW.plus(TTL));
    verify(cartRepository).save(cart);
  }

  @Test
  void unknownSlugIsProductNotFoundAndCreatesNoCart() {
    when(productCatalog.findAll()).thenReturn(List.of(BASICO, PREMIUM));

    assertThatThrownBy(() -> service.create(slugs("premium", "inexistente")))
        .isInstanceOfSatisfying(
            CheckoutException.class,
            ex -> {
              assertThat(ex.error()).isEqualTo(BusinessError.PRODUCT_NOT_FOUND);
              assertThat(ex.cartId()).isEmpty();
            });
    verify(cartRepository, never()).save(any());
  }

  @Test
  void emptyListIsInvalidRequest() {
    assertThatThrownBy(() -> service.create(List.of()))
        .extracting(ex -> ((CheckoutException) ex).error())
        .isEqualTo(BusinessError.INVALID_REQUEST);
    assertThatThrownBy(() -> service.create(null))
        .extracting(ex -> ((CheckoutException) ex).error())
        .isEqualTo(BusinessError.INVALID_REQUEST);
    verifyNoInteractions(productCatalog, paymentMethodCatalog, cartRepository);
  }

  @Test
  void duplicatedSlugsAreInvalidRequest() {
    assertThatThrownBy(() -> service.create(slugs("premium", "premium")))
        .extracting(ex -> ((CheckoutException) ex).error())
        .isEqualTo(BusinessError.INVALID_REQUEST);
    verifyNoInteractions(productCatalog, paymentMethodCatalog, cartRepository);
  }

  @Test
  void upstreamFailurePropagates() {
    when(productCatalog.findAll())
        .thenThrow(new ExternalServiceUnavailableException("products", new RuntimeException()));

    assertThatThrownBy(() -> service.create(slugs("premium")))
        .isInstanceOf(ExternalServiceUnavailableException.class);
    verify(cartRepository, never()).save(any());
  }

  @Test
  void rejectsNonPositiveTtl() {
    assertThatIllegalArgumentException()
        .isThrownBy(() ->
            new PreCheckoutService(
                productCatalog, paymentMethodCatalog, cartRepository, CLOCK, Duration.ZERO));
  }
}
