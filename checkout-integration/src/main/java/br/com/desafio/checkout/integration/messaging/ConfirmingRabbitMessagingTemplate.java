package br.com.desafio.checkout.integration.messaging;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitMessagingTemplate;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;

/**
 * {@link RabbitMessagingTemplate} cujo envio só termina depois do <i>publisher confirm</i> do
 * broker.
 *
 * <p>É o {@code RabbitMessageOperations} que o Spring Modulith usa para externalizar eventos. No
 * modo padrão ({@code module-listener}) o Modulith marca a publicação como concluída logo depois do
 * {@code convertAndSend}, sem esperar o broker. Aqui, um nack, uma mensagem devolvida por não ter
 * rota ({@code mandatory}) ou a falta de confirmação no prazo lançam {@link AmqpException}. Com
 * isso a publicação fica pendente no registry e é republicada no restart, em vez de ser dada como
 * entregue.
 *
 * <p>Também acrescenta à mensagem os headers da configuração de externalização ({@code
 * EventExternalizationConfiguration#getHeadersFor}), como o {@code correlationId}. O Spring
 * Modulith 2.1.3 calcula esses headers mas não os repassa ao {@code convertAndSend}; aplicá-los
 * aqui é idempotente quando o Modulith passar a enviá-los.
 *
 * <p>Exige {@code spring.rabbitmq.publisher-confirm-type=correlated}, {@code
 * spring.rabbitmq.publisher-returns=true} e {@code spring.rabbitmq.template.mandatory=true}. A
 * construção falha se a connection factory não tiver confirms e returns ligados.
 */
public class ConfirmingRabbitMessagingTemplate extends RabbitMessagingTemplate {

  private final Duration confirmTimeout;
  private final Function<Object, Map<String, Object>> headersFor;

  public ConfirmingRabbitMessagingTemplate(RabbitTemplate rabbitTemplate, Duration confirmTimeout) {
    this(rabbitTemplate, confirmTimeout, payload -> Map.of());
  }

  /**
   * @param headersFor headers extras de cada payload (vazio quando não houver)
   */
  public ConfirmingRabbitMessagingTemplate(
      RabbitTemplate rabbitTemplate,
      Duration confirmTimeout,
      Function<Object, Map<String, Object>> headersFor) {
    super(Objects.requireNonNull(rabbitTemplate, "rabbitTemplate"));
    this.confirmTimeout = Objects.requireNonNull(confirmTimeout, "confirmTimeout");
    this.headersFor = Objects.requireNonNull(headersFor, "headersFor");
    ConnectionFactory connectionFactory = rabbitTemplate.getConnectionFactory();
    if (!connectionFactory.isPublisherConfirms() || !connectionFactory.isPublisherReturns()) {
      throw new IllegalStateException(
          "a externalização de eventos exige spring.rabbitmq.publisher-confirm-type=correlated"
              + " e spring.rabbitmq.publisher-returns=true");
    }
  }

  @Override
  protected void doSend(
      @Nullable String exchange, @Nullable String routingKey, Message<?> original) {
    Message<?> message = withExtraHeaders(original);
    if (message.getHeaders().get(AmqpHeaders.PUBLISH_CONFIRM_CORRELATION)
        instanceof CorrelationData) {
      // Quem chamou já trata a confirmação.
      super.doSend(exchange, routingKey, message);
      return;
    }
    CorrelationData correlation = new CorrelationData();
    super.doSend(
        exchange,
        routingKey,
        MessageBuilder.fromMessage(message)
            .setHeader(AmqpHeaders.PUBLISH_CONFIRM_CORRELATION, correlation)
            .build());
    awaitConfirm(correlation, exchange, routingKey);
  }

  private Message<?> withExtraHeaders(Message<?> message) {
    Map<String, Object> extra = headersFor.apply(message.getPayload());
    if (extra == null || extra.isEmpty()) {
      return message;
    }
    return MessageBuilder.fromMessage(message).copyHeadersIfAbsent(extra).build();
  }

  private void awaitConfirm(
      CorrelationData correlation, @Nullable String exchange, @Nullable String routingKey) {
    String destination = exchange + "/" + routingKey;
    CorrelationData.Confirm confirm;
    try {
      confirm = correlation.getFuture().get(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AmqpException("interrompido aguardando a confirmação do broker: " + destination, e);
    } catch (ExecutionException | TimeoutException e) {
      throw new AmqpException("broker não confirmou a mensagem para " + destination, e);
    }
    if (!confirm.ack()) {
      throw new AmqpException(
          "broker recusou (nack) a mensagem para " + destination + ": " + confirm.reason());
    }
    if (correlation.getReturned() != null) {
      throw new AmqpException(
          "mensagem para "
              + destination
              + " devolvida sem rota: "
              + correlation.getReturned().getReplyText());
    }
  }
}
