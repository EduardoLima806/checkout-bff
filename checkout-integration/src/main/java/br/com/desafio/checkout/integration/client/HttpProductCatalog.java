package br.com.desafio.checkout.integration.client;

import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.port.out.ProductCatalog;
import java.util.List;
import java.util.Objects;

/** {@link ProductCatalog} sobre HTTP, com timeout, retry e circuit breaker. */
public class HttpProductCatalog implements ProductCatalog {

  private final ProductsHttpClient client;
  private final ResilientUpstream upstream;

  public HttpProductCatalog(ProductsHttpClient client, ResilientUpstream upstream) {
    this.client = Objects.requireNonNull(client, "client");
    this.upstream = Objects.requireNonNull(upstream, "upstream");
  }

  @Override
  public List<Product> findAll() {
    return upstream.execute(() -> UpstreamCatalogMapper.toProducts(client.listProducts()));
  }
}
