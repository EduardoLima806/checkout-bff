package br.com.desafio.checkout.integration.scheduling;

import java.time.Duration;
import java.util.Objects;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Reenvia, com a aplicação no ar, as publicações do outbox que não foram concluídas (ex.: RabbitMQ
 * fora do ar por alguns segundos no commit do checkout).
 *
 * <p>No Spring Modulith 2.1 a publicação que falha só seria reenviada no próximo restart. Até lá a
 * tentativa ficaria em {@code PROCESSANDO} e, após 2 min, a varredura a recusaria por {@code
 * TIMEOUT}: uma falha de infraestrutura apareceria ao assinante como pagamento recusado.
 *
 * <p>Só reenvia publicações mais antigas que {@code older-than}, para não disputar com uma entrega
 * em andamento. Um eventual envio duplicado é inofensivo: o consumidor é idempotente (PRD RF-27).
 */
public class OutboxResubmitter {

  private final IncompleteEventPublications incompletePublications;
  private final Duration olderThan;

  public OutboxResubmitter(
      IncompleteEventPublications incompletePublications, OutboxResubmissionProperties properties) {
    this.incompletePublications =
        Objects.requireNonNull(incompletePublications, "incompletePublications");
    this.olderThan = Objects.requireNonNull(properties, "properties").olderThan();
  }

  @Scheduled(
      fixedDelayString =
          "${checkout.payment.outbox.interval:"
              + OutboxResubmissionProperties.DEFAULT_INTERVAL
              + "}",
      initialDelayString =
          "${checkout.payment.outbox.interval:"
              + OutboxResubmissionProperties.DEFAULT_INTERVAL
              + "}")
  public void resubmit() {
    incompletePublications.resubmitIncompletePublicationsOlderThan(olderThan);
  }
}
