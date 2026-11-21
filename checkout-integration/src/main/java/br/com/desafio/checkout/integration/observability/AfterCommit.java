package br.com.desafio.checkout.integration.observability;

import java.util.Objects;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Executa uma ação só depois do commit da transação corrente (ou na hora, se não houver transação).
 * Métricas e logs de transição de estado não podem contar algo que um rollback desfez.
 */
public final class AfterCommit {

  private AfterCommit() {}

  public static void run(Runnable action) {
    Objects.requireNonNull(action, "action");
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      action.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            action.run();
          }
        });
  }
}
