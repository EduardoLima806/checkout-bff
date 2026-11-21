package br.com.desafio.checkout.integration.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcOperations;

class OutboxPendingMetricsTest {

  private final JdbcOperations jdbc = mock(JdbcOperations.class);
  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
  private final OutboxPendingMetrics metrics = new OutboxPendingMetrics(jdbc);

  @Test
  void gaugeReportsTheLastRefreshedCount() {
    when(jdbc.queryForObject(OutboxPendingMetrics.COUNT_PENDING, Long.class)).thenReturn(3L);
    metrics.bindTo(registry);

    metrics.refresh();

    assertThat(gauge()).isEqualTo(3);
  }

  @Test
  void scrapeNeverQueriesTheDatabase() {
    metrics.bindTo(registry);

    assertThat(gauge()).isNaN();
    verifyNoInteractions(jdbc);
  }

  @Test
  void databaseFailureLeavesTheGaugeWithoutValueUntilTheNextSuccessfulRefresh() {
    when(jdbc.queryForObject(OutboxPendingMetrics.COUNT_PENDING, Long.class))
        .thenReturn(2L)
        .thenThrow(new DataAccessResourceFailureException("banco fora"))
        .thenReturn(0L);
    metrics.bindTo(registry);

    metrics.refresh();
    assertThat(gauge()).isEqualTo(2);
    metrics.refresh();
    assertThat(gauge()).isNaN();
    metrics.refresh();
    assertThat(gauge()).isZero();
  }

  private double gauge() {
    return registry.get("checkout.outbox.pending").gauge().value();
  }
}
