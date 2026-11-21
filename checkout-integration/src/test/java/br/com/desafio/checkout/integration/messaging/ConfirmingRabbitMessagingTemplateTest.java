package br.com.desafio.checkout.integration.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Map;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.amqp.support.converter.SimpleMessageConverter;
import org.springframework.messaging.support.MessageBuilder;

class ConfirmingRabbitMessagingTemplateTest {

  private static final String EXCHANGE = PaymentTopology.EXCHANGE;
  private static final String KEY = PaymentTopology.ROUTING_KEY;

  private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
  private final ConnectionFactory connectionFactory = mock(ConnectionFactory.class);
  private ConfirmingRabbitMessagingTemplate template;

  @BeforeEach
  void setUp() {
    when(rabbitTemplate.getConnectionFactory()).thenReturn(connectionFactory);
    when(rabbitTemplate.getMessageConverter()).thenReturn(new SimpleMessageConverter());
    when(connectionFactory.isPublisherConfirms()).thenReturn(true);
    when(connectionFactory.isPublisherReturns()).thenReturn(true);
    template = new ConfirmingRabbitMessagingTemplate(rabbitTemplate, Duration.ofMillis(200));
    template.afterPropertiesSet();
  }

  @AfterEach
  void clearInterruptFlag() {
    Thread.interrupted();
  }

  @Test
  void returnsOnceTheBrokerAcks() {
    brokerAnswers(correlation -> correlation.getFuture().complete(confirm(true, null)));

    assertThatCode(() -> template.convertAndSend(EXCHANGE, KEY, "evento"))
        .doesNotThrowAnyException();

    verify(rabbitTemplate)
        .send(eq(EXCHANGE), eq(KEY), any(Message.class), any(CorrelationData.class));
  }

  @Test
  void addsTheConfiguredHeadersWithoutOverridingTheCallers() {
    brokerAnswers(correlation -> correlation.getFuture().complete(confirm(true, null)));
    ConfirmingRabbitMessagingTemplate withHeaders =
        new ConfirmingRabbitMessagingTemplate(
            rabbitTemplate,
            Duration.ofMillis(200),
            payload -> Map.of("correlationId", "corr-" + payload, "cartId", "do-payload"));
    withHeaders.afterPropertiesSet();

    withHeaders.convertAndSend(EXCHANGE, KEY, "evento", Map.of("cartId", "do-chamador"));

    ArgumentCaptor<Message> sent = ArgumentCaptor.forClass(Message.class);
    verify(rabbitTemplate).send(eq(EXCHANGE), eq(KEY), sent.capture(), any(CorrelationData.class));
    MessageProperties properties = sent.getValue().getMessageProperties();
    assertThat((String) properties.getHeader("correlationId")).isEqualTo("corr-evento");
    assertThat((String) properties.getHeader("cartId")).isEqualTo("do-chamador");
  }

  @Test
  void nackFails() {
    brokerAnswers(correlation -> correlation.getFuture().complete(confirm(false, "disco cheio")));

    assertThatThrownBy(() -> template.convertAndSend(EXCHANGE, KEY, "evento"))
        .isInstanceOf(AmqpException.class)
        .hasMessageContaining("nack")
        .hasMessageContaining("disco cheio");
  }

  @Test
  void unroutableMessageFails() {
    brokerAnswers(correlation -> {
      correlation.setReturned(
          new ReturnedMessage(
              new Message(new byte[0], new MessageProperties()), 312, "NO_ROUTE", EXCHANGE, KEY));
      correlation.getFuture().complete(confirm(true, null));
    });

    assertThatThrownBy(() -> template.convertAndSend(EXCHANGE, KEY, "evento"))
        .isInstanceOf(AmqpException.class)
        .hasMessageContaining("NO_ROUTE");
  }

  @Test
  void missingConfirmFailsAfterTheTimeout() {
    brokerAnswers(correlation -> {});

    assertThatThrownBy(() -> template.convertAndSend(EXCHANGE, KEY, "evento"))
        .isInstanceOf(AmqpException.class)
        .hasMessageContaining("não confirmou");
  }

  @Test
  void interruptionWhileWaitingKeepsTheInterruptFlag() {
    brokerAnswers(correlation -> Thread.currentThread().interrupt());

    assertThatThrownBy(() -> template.convertAndSend(EXCHANGE, KEY, "evento"))
        .isInstanceOf(AmqpException.class)
        .hasMessageContaining("interrompido");
    assertThat(Thread.currentThread().isInterrupted()).isTrue();
  }

  @Test
  void correlationProvidedByTheCallerIsNotAwaited() {
    CorrelationData callerCorrelation = new CorrelationData();

    template.send(
        EXCHANGE,
        KEY,
        MessageBuilder.withPayload("evento")
            .setHeader(AmqpHeaders.PUBLISH_CONFIRM_CORRELATION, callerCorrelation)
            .build());

    verify(rabbitTemplate).send(eq(EXCHANGE), eq(KEY), any(Message.class), same(callerCorrelation));
  }

  @Test
  void requiresPublisherConfirms() {
    when(connectionFactory.isPublisherConfirms()).thenReturn(false);

    assertThatIllegalStateException()
        .isThrownBy(
            () -> new ConfirmingRabbitMessagingTemplate(rabbitTemplate, Duration.ofSeconds(1)))
        .withMessageContaining("publisher-confirm-type=correlated");
  }

  @Test
  void requiresPublisherReturns() {
    when(connectionFactory.isPublisherReturns()).thenReturn(false);

    assertThatIllegalStateException()
        .isThrownBy(
            () -> new ConfirmingRabbitMessagingTemplate(rabbitTemplate, Duration.ofSeconds(1)))
        .withMessageContaining("publisher-returns=true");
  }

  private void brokerAnswers(Consumer<CorrelationData> broker) {
    doAnswer(
            invocation -> {
              broker.accept(invocation.getArgument(3));
              return null;
            })
        .when(rabbitTemplate)
        .send(eq(EXCHANGE), eq(KEY), any(Message.class), any(CorrelationData.class));
  }

  private static CorrelationData.Confirm confirm(boolean ack, String reason) {
    return new CorrelationData.Confirm(ack, reason);
  }
}
