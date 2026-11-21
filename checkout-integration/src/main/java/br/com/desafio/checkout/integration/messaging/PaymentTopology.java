package br.com.desafio.checkout.integration.messaging;

/**
 * Topologia RabbitMQ do pagamento (techspec → Integration Points → RabbitMQ).
 *
 * <pre>
 * checkout.payments (topic) --payment.requested--> checkout.payment.requested (durável)
 *                                                          | rejeitada após as tentativas
 *                                                          v
 * checkout.payments.dlx (direct) --payment.requested--> checkout.payment.requested.dlq
 * </pre>
 */
public final class PaymentTopology {

  public static final String EXCHANGE = "checkout.payments";
  public static final String ROUTING_KEY = "payment.requested";
  public static final String QUEUE = "checkout.payment.requested";
  public static final String DEAD_LETTER_EXCHANGE = "checkout.payments.dlx";
  public static final String DEAD_LETTER_QUEUE = "checkout.payment.requested.dlq";

  /** Destino no formato do {@code @Externalized} do Spring Modulith: {@code exchange::chave}. */
  public static final String EXTERNALIZATION_TARGET = EXCHANGE + "::" + ROUTING_KEY;

  private PaymentTopology() {}
}
