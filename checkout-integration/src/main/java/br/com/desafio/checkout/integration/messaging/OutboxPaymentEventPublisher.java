package br.com.desafio.checkout.integration.messaging;

import br.com.desafio.checkout.core.port.out.PaymentEventPublisher;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import br.com.desafio.checkout.integration.observability.AfterCommit;
import br.com.desafio.checkout.integration.observability.PaymentMetrics;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter de {@link PaymentEventPublisher} com outbox transacional (PRD RF-26, RF-27).
 *
 * <p>Publica um {@link PaymentRequestedMessage} como evento de aplicação. Com o Spring Modulith no
 * classpath, a publicação é gravada no registry ({@code event_publication}) na transação do caso de
 * uso, e o RabbitMQ só recebe a mensagem depois do commit, sem I/O remoto dentro da transação e sem
 * dual-write. Uma falha de envio deixa a publicação pendente, e ela é republicada no próximo
 * restart.
 *
 * <p>{@link Propagation#MANDATORY}: sem transação não existe outbox, então publicar fora de uma é
 * defeito.
 *
 * <p>Depois do commit, registra o log {@code INFO} "checkout iniciado" e incrementa {@code
 * checkout_payment_requested_total}: um checkout desfeito por rollback não conta.
 */
public class OutboxPaymentEventPublisher implements PaymentEventPublisher {

  private static final Logger LOG = LoggerFactory.getLogger(OutboxPaymentEventPublisher.class);

  private final ApplicationEventPublisher publisher;
  private final PaymentMetrics metrics;

  public OutboxPaymentEventPublisher(ApplicationEventPublisher publisher, PaymentMetrics metrics) {
    this.publisher = Objects.requireNonNull(publisher, "publisher");
    this.metrics = Objects.requireNonNull(metrics, "metrics");
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void publish(PaymentRequested event) {
    publisher.publishEvent(PaymentRequestedMessage.from(event));
    AfterCommit.run(() -> {
      LOG.info(
          "Checkout iniciado: tentativa {} do carrinho {} ({}) enviada ao processamento",
          event.attemptId(),
          event.cartId(),
          event.method());
      metrics.paymentRequested(event.method());
    });
  }
}
