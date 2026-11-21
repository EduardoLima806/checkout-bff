package br.com.desafio.checkout.bff.observability;

import java.util.Objects;
import org.slf4j.MDC;

/**
 * Campos de correlação no MDC, presentes em todo log estruturado (ECS) da requisição. Os mesmos
 * nomes são usados pelo listener de pagamento ({@code
 * integration.observability.MessageCorrelation}), para que a requisição HTTP e o processamento
 * assíncrono sejam filtrados pelo mesmo campo.
 *
 * <p>O {@link CorrelationIdFilter} limpa os dois campos ao fim de cada requisição.
 */
public final class LogContext {

  public static final String CORRELATION_ID = "correlationId";
  public static final String CART_ID = "cartId";

  private LogContext() {}

  public static void cartId(Object cartId) {
    MDC.put(CART_ID, Objects.requireNonNull(cartId, "cartId").toString());
  }
}
