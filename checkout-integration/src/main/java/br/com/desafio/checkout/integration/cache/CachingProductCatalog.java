package br.com.desafio.checkout.integration.cache;

import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.port.out.ProductCatalog;
import java.util.List;
import java.util.Objects;
import org.springframework.cache.annotation.Cacheable;

/** Decorator que guarda o catálogo de produtos inteiro no cache {@code products::all}. */
public class CachingProductCatalog implements ProductCatalog {

  private final ProductCatalog delegate;

  public CachingProductCatalog(ProductCatalog delegate) {
    this.delegate = Objects.requireNonNull(delegate, "delegate");
  }

  @Override
  @Cacheable(cacheNames = CacheNames.PRODUCTS, key = CacheNames.ALL, sync = true)
  public List<Product> findAll() {
    return delegate.findAll();
  }
}
