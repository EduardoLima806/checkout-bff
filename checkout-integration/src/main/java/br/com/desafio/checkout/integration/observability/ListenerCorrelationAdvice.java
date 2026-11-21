package br.com.desafio.checkout.integration.observability;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;

/**
 * Primeiro elo do advice chain do listener de pagamento: copia os headers {@code correlationId} e
 * {@code cartId} da mensagem para o MDC antes do retry. Com isso, todo log do processamento (caso
 * de uso, gateway, cada nova tentativa e o envio à DLQ) sai com o mesmo {@code correlationId} da
 * requisição HTTP que originou o pagamento (PRD RF-43).
 *
 * <p>Ao final, o MDC volta ao estado anterior: as threads do container são reaproveitadas.
 */
public class ListenerCorrelationAdvice implements MethodInterceptor {

  private static final List<String> KEYS =
      List.of(MessageCorrelation.CORRELATION_ID, MessageCorrelation.CART_ID);

  @Override
  public @Nullable Object invoke(MethodInvocation invocation) throws Throwable {
    Message message = findMessage(invocation.getArguments());
    if (message == null) {
      return invocation.proceed();
    }
    Map<String, String> previous = new HashMap<>();
    for (String key : KEYS) {
      previous.put(key, MDC.get(key));
      Object value = message.getMessageProperties().getHeader(key);
      if (value != null) {
        MDC.put(key, value.toString());
      }
    }
    try {
      return invocation.proceed();
    } finally {
      previous.forEach((key, value) -> {
        if (value == null) {
          MDC.remove(key);
        } else {
          MDC.put(key, value);
        }
      });
    }
  }

  private static @Nullable Message findMessage(Object[] arguments) {
    for (Object argument : arguments) {
      if (argument instanceof Message message) {
        return message;
      }
    }
    return null;
  }
}
