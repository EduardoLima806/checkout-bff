package br.com.desafio.checkout.integration.messaging;

import static br.com.desafio.checkout.integration.messaging.PaymentRequestedMessageTest.CARD_EVENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import br.com.desafio.checkout.core.port.in.ProcessPaymentUseCase;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import br.com.desafio.checkout.integration.observability.MessageCorrelation;
import br.com.desafio.checkout.integration.observability.PaymentMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Os adapters finos da mensageria: publicador (outbox), listener e recoverer da DLQ. */
@ExtendWith(OutputCaptureExtension.class)
class PaymentAdaptersTest {

  // ---------------------------------------------------------------- publicador

  @Test
  void publisherPublishesTheExternalizedMessage() {
    ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

    new OutboxPaymentEventPublisher(events, new PaymentMetrics(new SimpleMeterRegistry()))
        .publish(CARD_EVENT);

    verify(events).publishEvent(PaymentRequestedMessage.from(CARD_EVENT));
  }

  @Test
  void publisherCountsTheRequestAndLogsTheTransition(CapturedOutput output) {
    SimpleMeterRegistry registry = new SimpleMeterRegistry();

    new OutboxPaymentEventPublisher(
            mock(ApplicationEventPublisher.class), new PaymentMetrics(registry))
        .publish(CARD_EVENT);

    assertThat(
            registry
                .get("checkout.payment.requested")
                .tag("method", "CREDIT_CARD")
                .counter()
                .count())
        .isEqualTo(1);
    assertThat(output.getOut()).contains("Checkout iniciado", CARD_EVENT.attemptId().toString());
  }

  @Test
  void publisherRequiresTheCallersTransaction() throws Exception {
    Method publish = OutboxPaymentEventPublisher.class.getMethod("publish", PaymentRequested.class);

    assertThat(publish.getAnnotation(Transactional.class).propagation())
        .isEqualTo(Propagation.MANDATORY);
  }

  // ---------------------------------------------------------------- listener

  @Test
  void listenerDelegatesTheEventToTheUseCase() {
    ProcessPaymentUseCase useCase = mock(ProcessPaymentUseCase.class);

    new PaymentRequestedListener(useCase)
        .onPaymentRequested(PaymentRequestedMessage.from(CARD_EVENT));

    verify(useCase).process(CARD_EVENT);
  }

  @Test
  void listenerUsesTheBodyCorrelationIdWhenTheHeaderIsMissing() {
    ProcessPaymentUseCase useCase = mock(ProcessPaymentUseCase.class);
    AtomicReference<String> seen = new AtomicReference<>();
    doAnswer(
            invocation -> {
              seen.set(MDC.get(MessageCorrelation.CORRELATION_ID));
              return null;
            })
        .when(useCase)
        .process(CARD_EVENT);

    new PaymentRequestedListener(useCase)
        .onPaymentRequested(PaymentRequestedMessage.from(CARD_EVENT));

    assertThat(seen).hasValue(CARD_EVENT.correlationId());
    assertThat(MDC.get(MessageCorrelation.CORRELATION_ID)).isNull();
  }

  @Test
  void listenerKeepsTheCorrelationIdAlreadyInTheMdc() {
    ProcessPaymentUseCase useCase = mock(ProcessPaymentUseCase.class);
    AtomicReference<String> seen = new AtomicReference<>();
    doAnswer(
            invocation -> {
              seen.set(MDC.get(MessageCorrelation.CORRELATION_ID));
              return null;
            })
        .when(useCase)
        .process(CARD_EVENT);

    try (var ignored = MDC.putCloseable(MessageCorrelation.CORRELATION_ID, "from-header")) {
      new PaymentRequestedListener(useCase)
          .onPaymentRequested(PaymentRequestedMessage.from(CARD_EVENT));
    }

    assertThat(seen).hasValue("from-header");
  }

  @Test
  void listenerConsumesThePaymentQueueWithTheRetryingFactory() throws Exception {
    RabbitListener listener =
        PaymentRequestedListener.class
            .getMethod("onPaymentRequested", PaymentRequestedMessage.class)
            .getAnnotation(RabbitListener.class);

    assertThat(listener.queues()).containsExactly(PaymentTopology.QUEUE);
    assertThat(listener.containerFactory())
        .isEqualTo(MessagingConfiguration.LISTENER_CONTAINER_FACTORY);
  }

  @Test
  void listenerRejectsANullMessage() {
    PaymentRequestedListener listener =
        new PaymentRequestedListener(mock(ProcessPaymentUseCase.class));

    assertThatNullPointerException().isThrownBy(() -> listener.onPaymentRequested(null));
  }

  // ---------------------------------------------------------------- DLQ

  @Test
  void recovererRejectsWithoutRequeueAndLogsAnError(CapturedOutput output) {
    MessageProperties properties = new MessageProperties();
    properties.setMessageId("msg-1");
    properties.setConsumerQueue(PaymentTopology.QUEUE);
    Message message = new Message("{\"lastDigits\":\"4242\"}".getBytes(), properties);
    IllegalStateException cause = new IllegalStateException("carrinho não existe");

    assertThatThrownBy(() -> new DeadLetterRecoverer().recover(message, cause))
        .isInstanceOf(ListenerExecutionFailedException.class)
        .cause()
        .isInstanceOf(AmqpRejectAndDontRequeueException.class)
        .hasCause(cause);

    assertThat(output.getAll())
        .contains("ERROR", "msg-1", PaymentTopology.QUEUE, "enviada à DLQ")
        .doesNotContain("lastDigits");
  }
}
