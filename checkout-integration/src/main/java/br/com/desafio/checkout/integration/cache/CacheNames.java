package br.com.desafio.checkout.integration.cache;

/**
 * Nomes e chaves dos caches de catálogo. No Redis as entradas ficam em {@code products::all} e
 * {@code paymentMethods::all}.
 */
public final class CacheNames {

  public static final String PRODUCTS = "products";
  public static final String PAYMENT_METHODS = "paymentMethods";

  /** Chave única (SpEL literal): os catálogos são pequenos e cacheados inteiros. */
  static final String ALL = "'all'";

  private CacheNames() {}
}
