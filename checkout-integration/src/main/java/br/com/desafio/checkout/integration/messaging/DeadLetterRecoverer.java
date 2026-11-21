package br.com.desafio.checkout.integration.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;

/**
 * Esgotadas as tentativas, registra a falha em {@code ERROR} e rejeita a mensagem sem reenfileirar:
 * o broker a encaminha para a DLX e dali para a DLQ.
 *
 * <p>O log traz só os metadados da mensagem, não o corpo. O corpo não tem dados sensíveis, mas pode
 * ser grande ou malformado.
 */
final class DeadLetterRecoverer implements MessageRecoverer {

  private static final Logger LOG = LoggerFactory.getLogger(DeadLetterRecoverer.class);

  @Override
  public void recover(Message message, Throwable cause) {
    MessageProperties properties = message.getMessageProperties();
    LOG.error(
        "Mensagem {} da fila {} enviada à DLQ após esgotar as tentativas",
        properties.getMessageId(),
        properties.getConsumerQueue(),
        cause);
    throw new ListenerExecutionFailedException(
        "tentativas esgotadas; mensagem rejeitada para a DLQ",
        new AmqpRejectAndDontRequeueException(cause),
        message);
  }
}
