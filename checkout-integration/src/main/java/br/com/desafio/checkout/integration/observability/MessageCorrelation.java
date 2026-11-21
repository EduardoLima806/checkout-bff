package br.com.desafio.checkout.integration.observability;

/**
 * Chaves de correlação usadas nos headers AMQP e no MDC dos logs. Os mesmos nomes do MDC do BFF
 * ({@code bff.observability.LogContext}): os logs da requisição HTTP e do listener são filtrados
 * pelo mesmo campo.
 */
public final class MessageCorrelation {

  public static final String CORRELATION_ID = "correlationId";
  public static final String CART_ID = "cartId";

  private MessageCorrelation() {}
}
