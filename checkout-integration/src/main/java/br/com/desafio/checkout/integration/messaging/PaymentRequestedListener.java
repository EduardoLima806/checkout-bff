package br.com.desafio.checkout.integration.messaging;

import br.com.desafio.checkout.core.port.in.ProcessPaymentUseCase;
import br.com.desafio.checkout.integration.observability.MessageCorrelation;
import java.util.Objects;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

/**
 * Consome {@code checkout.payment.requested} e delega ao {@link ProcessPaymentUseCase}.
 *
 * <p>Pode ser idempotente sem guardar nada além da própria tentativa, porque o caso de uso trava o
 * carrinho e só finaliza tentativas ainda {@code PROCESSANDO}: um reenvio é confirmado (ack) sem
 * alterar nada (PRD RF-27). Uma exceção dispara o retry do container ({@link
 * MessagingConfiguration#LISTENER_CONTAINER_FACTORY}); esgotadas as tentativas, a mensagem vai para
 * a DLQ.
 *
 * <p>O {@code correlationId} normalmente já está no MDC (header AMQP, via {@code
 * ListenerCorrelationAdvice}). Sem o header (ex.: mensagem publicada antes dele existir), o valor
 * do corpo é usado durante o processamento.
 */
public class PaymentRequestedListener {

  static final String ID = "paymentRequestedListener";

  private final ProcessPaymentUseCase processPayment;

  public PaymentRequestedListener(ProcessPaymentUseCase processPayment) {
    this.processPayment = Objects.requireNonNull(processPayment, "processPayment");
  }

  @RabbitListener(
      id = ID,
      queues = PaymentTopology.QUEUE,
      containerFactory = MessagingConfiguration.LISTENER_CONTAINER_FACTORY)
  public void onPaymentRequested(PaymentRequestedMessage message) {
    Objects.requireNonNull(message, "message");
    if (MDC.get(MessageCorrelation.CORRELATION_ID) != null || message.correlationId() == null) {
      processPayment.process(message.toEvent());
      return;
    }
    try (var ignored =
        MDC.putCloseable(MessageCorrelation.CORRELATION_ID, message.correlationId())) {
      processPayment.process(message.toEvent());
    }
  }
}
