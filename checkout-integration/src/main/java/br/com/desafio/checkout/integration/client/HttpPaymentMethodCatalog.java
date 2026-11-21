package br.com.desafio.checkout.integration.client;

import br.com.desafio.checkout.core.domain.PaymentMethod;
import br.com.desafio.checkout.core.port.out.PaymentMethodCatalog;
import java.util.List;
import java.util.Objects;

/** {@link PaymentMethodCatalog} sobre HTTP, com timeout, retry e circuit breaker. */
public class HttpPaymentMethodCatalog implements PaymentMethodCatalog {

  private final PaymentMethodsHttpClient client;
  private final ResilientUpstream upstream;

  public HttpPaymentMethodCatalog(PaymentMethodsHttpClient client, ResilientUpstream upstream) {
    this.client = Objects.requireNonNull(client, "client");
    this.upstream = Objects.requireNonNull(upstream, "upstream");
  }

  @Override
  public List<PaymentMethod> findAvailable() {
    return upstream.execute(
        () -> UpstreamCatalogMapper.toPaymentMethods(client.listPaymentMethods()));
  }
}
