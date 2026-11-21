package br.com.desafio.checkout.integration.cache;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.CacheErrorHandler;

/**
 * Falha do cache (ex.: Redis fora do ar) nunca derruba a requisição: registra um {@code WARN} e a
 * operação segue direto no serviço de origem.
 */
public class TolerantCacheErrorHandler implements CacheErrorHandler {

  private static final Logger log = LoggerFactory.getLogger(TolerantCacheErrorHandler.class);

  @Override
  public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
    warn("leitura", cache, key, exception);
  }

  @Override
  public void handleCachePutError(
      RuntimeException exception, Cache cache, Object key, @Nullable Object value) {
    warn("escrita", cache, key, exception);
  }

  @Override
  public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
    warn("remoção", cache, key, exception);
  }

  @Override
  public void handleCacheClearError(RuntimeException exception, Cache cache) {
    warn("limpeza", cache, "*", exception);
  }

  private static void warn(String operation, Cache cache, Object key, RuntimeException e) {
    log.warn(
        "Falha na {} do cache '{}' (chave '{}'); seguindo sem cache: {}",
        operation,
        cache.getName(),
        key,
        e.toString());
    log.debug("Detalhe da falha de cache", e);
  }
}
