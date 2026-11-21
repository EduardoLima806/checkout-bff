package br.com.desafio.checkout.integration.scheduling;

import br.com.desafio.checkout.core.port.in.ExpireStuckPaymentUseCase;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.integration.observability.PaymentMetrics;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Jobs agendados do checkout. Cada um tem sua flag {@code enabled}, desligável em testes que
 * manipulam o relógio ou o estado do outbox.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties({
  StuckPaymentSweeperProperties.class,
  OutboxResubmissionProperties.class
})
public class SchedulingConfiguration {

  @Bean
  @ConditionalOnProperty(
      prefix = "checkout.payment.sweeper",
      name = "enabled",
      havingValue = "true",
      matchIfMissing = true)
  StuckPaymentSweeper stuckPaymentSweeper(
      PaymentAttemptRepository attempts,
      ExpireStuckPaymentUseCase expireStuckPayment,
      Clock clock,
      StuckPaymentSweeperProperties properties,
      PaymentMetrics metrics) {
    return new StuckPaymentSweeper(attempts, expireStuckPayment, clock, properties, metrics);
  }

  @Bean
  @ConditionalOnProperty(
      prefix = "checkout.payment.outbox",
      name = "enabled",
      havingValue = "true",
      matchIfMissing = true)
  OutboxResubmitter outboxResubmitter(
      IncompleteEventPublications incompletePublications, OutboxResubmissionProperties properties) {
    return new OutboxResubmitter(incompletePublications, properties);
  }
}
