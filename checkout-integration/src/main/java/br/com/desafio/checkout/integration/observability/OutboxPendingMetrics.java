package br.com.desafio.checkout.integration.observability;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Gauge {@code checkout_outbox_pending}: publicações do outbox (registry do Spring Modulith) ainda
 * não entregues ao RabbitMQ. Cresce quando o broker está fora do ar; deve voltar a zero.
 *
 * <p>O {@code count} indexado ({@code completion_date}) roda num job agendado, e o gauge só lê o
 * último valor: o scrape nunca espera o banco. Com o banco fora do ar (ou o pool esgotado), um
 * scrape com I/O ficaria preso no timeout do pool (30 s), acima do timeout do Prometheus (10 s), e
 * todas as métricas sumiriam justo no incidente. Se a contagem falhar, o gauge fica sem valor
 * ({@code NaN}) até a próxima leitura bem-sucedida, e o health do {@code db} mostra a causa.
 */
public class OutboxPendingMetrics implements MeterBinder {

  static final String NAME = "checkout.outbox.pending";

  static final String COUNT_PENDING =
      "SELECT count(*) FROM event_publication WHERE completion_date IS NULL";

  private static final Logger LOG = LoggerFactory.getLogger(OutboxPendingMetrics.class);

  /** Intervalo de atualização do gauge, próximo do intervalo típico de scrape. */
  static final String REFRESH_INTERVAL = "15s";

  private final JdbcOperations jdbc;
  private volatile double pending = Double.NaN;

  public OutboxPendingMetrics(JdbcOperations jdbc) {
    this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
  }

  @Override
  public void bindTo(MeterRegistry registry) {
    Gauge.builder(NAME, this, OutboxPendingMetrics::pending)
        .description("Publicações do outbox ainda não entregues ao RabbitMQ")
        .register(registry);
  }

  double pending() {
    return pending;
  }

  /** Atualiza o valor lido pelo gauge; nunca roda na thread do scrape. */
  @Scheduled(fixedDelayString = REFRESH_INTERVAL)
  public void refresh() {
    try {
      Long count = jdbc.queryForObject(COUNT_PENDING, Long.class);
      pending = count == null ? 0 : count;
    } catch (DataAccessException e) {
      LOG.debug("Não foi possível contar as publicações pendentes do outbox: {}", e.toString());
      pending = Double.NaN;
    }
  }
}
