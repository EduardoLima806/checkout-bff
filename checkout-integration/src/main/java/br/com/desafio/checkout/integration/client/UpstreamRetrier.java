package br.com.desafio.checkout.integration.client;

import java.util.function.Supplier;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

/**
 * Retry nativo do Spring Framework 7. Repete apenas falhas transitórias: timeout ou conexão
 * recusada ({@link ResourceAccessException}) e respostas 5xx ({@link HttpServerErrorException}).
 * Esgotadas as tentativas, a última exceção é propagada.
 *
 * <p>Precisa ser um bean (proxy) para o {@code @Retryable} ter efeito.
 */
public class UpstreamRetrier {

  @Retryable(
      includes = {ResourceAccessException.class, HttpServerErrorException.class},
      maxRetriesString =
          "${clients.retry.max-retries:" + ClientsProperties.Retry.DEFAULT_MAX_RETRIES + "}",
      delayString = "${clients.retry.delay:" + ClientsProperties.Retry.DEFAULT_DELAY + "}")
  public <T> T call(Supplier<T> call) {
    return call.get();
  }
}
