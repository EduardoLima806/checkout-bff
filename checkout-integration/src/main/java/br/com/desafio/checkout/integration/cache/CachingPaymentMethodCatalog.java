package br.com.desafio.checkout.integration.cache;

import br.com.desafio.checkout.core.domain.PaymentMethod;
import br.com.desafio.checkout.core.port.out.PaymentMethodCatalog;
import java.util.List;
import java.util.Objects;
import org.springframework.cache.annotation.Cacheable;

/** Decorator que guarda os meios de pagamento no cache {@code paymentMethods::all}. */
public class CachingPaymentMethodCatalog implements PaymentMethodCatalog {

  private final PaymentMethodCatalog delegate;

  public CachingPaymentMethodCatalog(PaymentMethodCatalog delegate) {
    this.delegate = Objects.requireNonNull(delegate, "delegate");
  }

  @Override
  @Cacheable(cacheNames = CacheNames.PAYMENT_METHODS, key = CacheNames.ALL, sync = true)
  public List<PaymentMethod> findAvailable() {
    return delegate.findAvailable();
  }
}
