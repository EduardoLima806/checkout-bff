package br.com.desafio.checkout.integration.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rabbitmq.client.Channel;
import java.util.HashMap;
import java.util.Map;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

class ListenerCorrelationAdviceTest {

  private final ListenerCorrelationAdvice advice = new ListenerCorrelationAdvice();

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  @Test
  void putsTheHeadersInTheMdcWhileTheListenerRuns() throws Throwable {
    Map<String, String> seen = new HashMap<>();
    MethodInvocation invocation =
        invocation(message("corr-1", "cart-1"), () -> seen.putAll(MDC.getCopyOfContextMap()));

    advice.invoke(invocation);

    assertThat(seen).containsEntry("correlationId", "corr-1").containsEntry("cartId", "cart-1");
    assertThat(MDC.get("correlationId")).isNull();
    assertThat(MDC.get("cartId")).isNull();
  }

  @Test
  void restoresThePreviousMdcEvenWhenTheListenerFails() throws Throwable {
    MDC.put("correlationId", "outer");
    MethodInvocation invocation =
        invocation(
            message("corr-2", null),
            () -> {
              throw new IllegalStateException("falhou");
            });

    assertThatIllegalStateException().isThrownBy(() -> advice.invoke(invocation));

    assertThat(MDC.get("correlationId")).isEqualTo("outer");
    assertThat(MDC.get("cartId")).isNull();
  }

  @Test
  void withoutAMessageItJustProceeds() throws Throwable {
    MethodInvocation invocation = mock(MethodInvocation.class);
    when(invocation.getArguments()).thenReturn(new Object[] {mock(Channel.class), "texto"});
    when(invocation.proceed()).thenReturn("ok");

    assertThat(advice.invoke(invocation)).isEqualTo("ok");
    assertThat(MDC.getCopyOfContextMap()).isNullOrEmpty();
  }

  private static Message message(String correlationId, String cartId) {
    MessageProperties properties = new MessageProperties();
    if (correlationId != null) {
      properties.setHeader("correlationId", correlationId);
    }
    if (cartId != null) {
      properties.setHeader("cartId", cartId);
    }
    return new Message(new byte[0], properties);
  }

  private static MethodInvocation invocation(Message message, Runnable listener) throws Throwable {
    MethodInvocation invocation = mock(MethodInvocation.class);
    when(invocation.getArguments()).thenReturn(new Object[] {mock(Channel.class), message});
    when(invocation.proceed())
        .thenAnswer(ignored -> {
          listener.run();
          return null;
        });
    return invocation;
  }
}
