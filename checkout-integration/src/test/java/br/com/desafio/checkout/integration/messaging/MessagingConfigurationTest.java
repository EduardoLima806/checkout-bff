package br.com.desafio.checkout.integration.messaging;

import static br.com.desafio.checkout.integration.messaging.PaymentRequestedMessageTest.CARD_EVENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;

import br.com.desafio.checkout.integration.observability.ListenerCorrelationAdvice;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.amqp.autoconfigure.RabbitProperties;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.modulith.events.EventExternalizationConfiguration;
import org.springframework.modulith.events.RoutingTarget;

class MessagingConfigurationTest {

  private final MessagingConfiguration configuration = new MessagingConfiguration();

  @Test
  void declaresExchangeDurableQueueDeadLetterExchangeAndDeadLetterQueue() {
    Declarables topology = configuration.paymentTopology();

    TopicExchange exchange = single(topology.getDeclarablesByType(TopicExchange.class));
    DirectExchange dlx = single(topology.getDeclarablesByType(DirectExchange.class));
    assertThat(exchange.getName()).isEqualTo("checkout.payments");
    assertThat(exchange.isDurable()).isTrue();
    assertThat(dlx.getName()).isEqualTo("checkout.payments.dlx");
    assertThat(dlx.isDurable()).isTrue();

    Map<String, Queue> queues =
        topology.getDeclarablesByType(Queue.class).stream()
            .collect(Collectors.toMap(Queue::getName, q -> q));
    Queue queue = queues.get("checkout.payment.requested");
    Queue dlq = queues.get("checkout.payment.requested.dlq");
    assertThat(queue.isDurable()).isTrue();
    assertThat(queue.isAutoDelete()).isFalse();
    assertThat(queue.getArguments())
        .containsEntry("x-dead-letter-exchange", "checkout.payments.dlx")
        .containsEntry("x-dead-letter-routing-key", "payment.requested");
    assertThat(dlq.isDurable()).isTrue();

    assertThat(topology.getDeclarablesByType(Binding.class))
        .extracting(Binding::getExchange, Binding::getDestination, Binding::getRoutingKey)
        .containsExactlyInAnyOrder(
            tuple("checkout.payments", "checkout.payment.requested", "payment.requested"),
            tuple("checkout.payments.dlx", "checkout.payment.requested.dlq", "payment.requested"));
  }

  @Test
  void externalizesThePaymentMessageThroughItsAnnotation() {
    EventExternalizationConfiguration externalization =
        configuration.eventExternalizationConfiguration();
    PaymentRequestedMessage message = PaymentRequestedMessage.from(CARD_EVENT);

    assertThat(externalization.supports(message)).isTrue();
    RoutingTarget target = externalization.determineTarget(message);
    assertThat(target.getTarget()).isEqualTo("checkout.payments");
    assertThat(target.getKey()).isEqualTo("payment.requested");
  }

  @Test
  void sendsTheCorrelationAsAmqpHeaders() {
    EventExternalizationConfiguration externalization =
        configuration.eventExternalizationConfiguration();
    PaymentRequestedMessage message = PaymentRequestedMessage.from(CARD_EVENT);

    assertThat(externalization.getHeadersFor(message))
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                "correlationId",
                CARD_EVENT.correlationId(),
                "cartId",
                CARD_EVENT.cartId().toString()));
  }

  @Test
  void doesNotExternalizeOtherEvents() {
    EventExternalizationConfiguration externalization =
        configuration.eventExternalizationConfiguration();

    assertThat(externalization.supports(CARD_EVENT)).isFalse();
    assertThat(externalization.supports("texto")).isFalse();
  }

  @Test
  void listenerFactoryHasRetryAndNeverRequeues() {
    SimpleRabbitListenerContainerFactory factory =
        configuration.paymentListenerContainerFactory(
            new SimpleRabbitListenerContainerFactoryConfigurer(new RabbitProperties()),
            mock(ConnectionFactory.class),
            new PaymentMessagingProperties(
                3, Duration.ofMillis(200), 2.0, Duration.ofSeconds(2), Duration.ofSeconds(5)));

    // correlação no MDC primeiro, depois o retry
    assertThat(factory.getAdviceChain()).hasSize(2);
    assertThat(factory.getAdviceChain()[0]).isInstanceOf(ListenerCorrelationAdvice.class);
    assertThat(factory).extracting("defaultRequeueRejected").isEqualTo(Boolean.FALSE);
  }

  private static <T> T single(List<T> items) {
    assertThat(items).hasSize(1);
    return items.getFirst();
  }
}
