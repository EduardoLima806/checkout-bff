package br.com.desafio.checkout.core.interleaving;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.core.application.ProcessPaymentService;
import br.com.desafio.checkout.core.interleaving.Execution.Run;
import br.com.desafio.checkout.core.interleaving.InMemoryDatabase.CartLock;
import br.com.desafio.checkout.core.interleaving.InterleavingExplorer.Report;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class InterleavingCheckerTest {

  private static final CheckoutScenario LOST_RESPONSES =
      new CheckoutScenario(2, 2, CartLock.PESSIMISTIC);
  private static final CheckoutScenario NO_FAULTS =
      new CheckoutScenario(2, 0, CartLock.PESSIMISTIC);
  private static final CheckoutScenario BROKEN_LOCK = new CheckoutScenario(2, 0, CartLock.BROKEN);

  /** O caso de uso loga cada evento ignorado: seriam milhares de linhas. */
  private static final Logger SERVICE_LOG = Logger.getLogger(ProcessPaymentService.class.getName());

  @BeforeAll
  static void silenceServiceLog() {
    SERVICE_LOG.setLevel(Level.OFF);
  }

  @AfterAll
  static void restoreServiceLog() {
    SERVICE_LOG.setLevel(null);
  }

  /**
   * Defeito conhecido e ainda não corrigido. Quando a correção entrar, este teste deve passar a
   * exigir zero violações.
   */
  @Test
  void findsTheDoubleChargeAfterADeadLetteredPayment() {
    Report report = InterleavingExplorer.exploreAll(LOST_RESPONSES);
    print("Respostas perdidas", report);

    assertThat(report.complete()).isTrue();
    Run run =
        report.counterexamples().stream()
            .filter(found -> found.violation().orElseThrow().endsWith(": A1 (na DLQ), A2"))
            .findFirst()
            .orElseThrow();
    assertThat(String.join("\n", run.trace()))
        .containsSubsequence(
            "A1 COBRADA",
            "A1 já cobrada, sem nova cobrança",
            "A1 na DLQ",
            "finalizar A1 como RECUSADO(TIMEOUT)",
            "gravar carrinho OPEN",
            "gravar A2 PROCESSANDO",
            "A2 COBRADA");
  }

  @Test
  void replayingAnOrderingGivesTheSameTrace() {
    Report report = InterleavingExplorer.exploreUntilViolation(LOST_RESPONSES);
    Run found = report.counterexamples().iterator().next();

    for (int i = 0; i < 20; i++) {
      assertThat(InterleavingExplorer.replay(LOST_RESPONSES, found.schedule())).isEqualTo(found);
    }
  }

  @Test
  void findsNothingWithoutFaults() {
    Report report = InterleavingExplorer.exploreAll(NO_FAULTS);
    print("Sem falhas", report);

    assertThat(report.complete()).isTrue();
    assertThat(report.violations()).isZero();
  }

  /** Mesmo cenário do teste anterior; a única diferença é o lock do carrinho. */
  @Test
  void findsAViolationWhenTheCartLockIsBroken() {
    Report report = InterleavingExplorer.exploreUntilViolation(BROKEN_LOCK);
    print("Lock do carrinho quebrado", report);

    assertThat(report.violations()).isPositive();
  }

  private static void print(String title, Report report) {
    System.out.println("== " + title + ": " + report.describe());
  }
}
