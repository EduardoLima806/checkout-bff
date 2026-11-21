package br.com.desafio.checkout.integration.cache;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cache.concurrent.ConcurrentMapCache;

@ExtendWith(OutputCaptureExtension.class)
class TolerantCacheErrorHandlerTest {

  private final TolerantCacheErrorHandler handler = new TolerantCacheErrorHandler();
  private final ConcurrentMapCache cache = new ConcurrentMapCache(CacheNames.PRODUCTS);
  private final RuntimeException failure = new IllegalStateException("redis fora do ar");

  @Test
  void swallowsEveryCacheFailureLoggingAWarning(CapturedOutput output) {
    handler.handleCacheGetError(failure, cache, "all");
    handler.handleCachePutError(failure, cache, "all", "valor");
    handler.handleCacheEvictError(failure, cache, "all");
    handler.handleCacheClearError(failure, cache);

    assertThat(output.getOut())
        .contains("Falha na leitura do cache 'products' (chave 'all')")
        .contains("Falha na escrita do cache 'products'")
        .contains("Falha na remoção do cache 'products'")
        .contains("Falha na limpeza do cache 'products' (chave '*')")
        .contains("redis fora do ar")
        .doesNotContain("valor");
  }
}
