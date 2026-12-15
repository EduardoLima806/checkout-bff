package br.com.desafio.checkout.core.interleaving;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.core.Fixtures;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartStatus;
import br.com.desafio.checkout.core.interleaving.Execution.Run;
import br.com.desafio.checkout.core.interleaving.InMemoryDatabase.CartLock;
import br.com.desafio.checkout.core.port.out.CartRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** O verificador só vale se commit, rollback e lock em memória forem de verdade. */
class InMemoryDatabaseTest {

  private final Execution execution = new Execution();
  private final InMemoryDatabase database =
      new InMemoryDatabase(execution, CartLock.PESSIMISTIC, event -> {});
  private final CartRepository carts = database.cartRepository();
  private final Cart cart = Fixtures.openCart();

  @BeforeEach
  void seed() {
    database.seed(cart);
  }

  @Test
  void commitPublishesTheWrites() {
    execution.spawn("a", () -> database.inTransaction(this::startProcessing));

    runFirstEnabled();

    assertThat(database.committedCart(cart.id()).status()).isEqualTo(CartStatus.PROCESSING);
  }

  @Test
  void rollbackDiscardsTheWrites() {
    execution.spawn(
        "a",
        () -> {
          try {
            database.inTransaction(() -> {
              startProcessing();
              throw new IllegalStateException("falha depois de gravar");
            });
          } catch (IllegalStateException expected) {
            execution.note("falhou");
          }
        });

    Run run = runFirstEnabled();

    assertThat(run.trace()).last().isEqualTo("a: rollback → falhou");
    assertThat(database.committedCart(cart.id()).status()).isEqualTo(CartStatus.OPEN);
  }

  @Test
  void changesToAReadCartDoNotLeakWithoutSave() {
    execution.spawn(
        "a",
        () ->
            database.inTransaction(() -> {
              carts.findByIdForUpdate(cart.id()).orElseThrow().startProcessing();
              return null;
            }));

    runFirstEnabled();

    assertThat(database.committedCart(cart.id()).status()).isEqualTo(CartStatus.OPEN);
  }

  @Test
  void uncommittedWritesAreInvisibleAndTheLockBlocksUntilCommit() {
    List<CartStatus> seen = new ArrayList<>();
    execution.spawn("a", () -> database.inTransaction(this::startProcessing));
    execution.spawn("leitor", () -> seen.add(carts.findById(cart.id()).orElseThrow().status()));
    execution.spawn(
        "b",
        () ->
            database.inTransaction(
                () -> seen.add(carts.findByIdForUpdate(cart.id()).orElseThrow().status())));

    // a trava e grava; leitor lê antes do commit; b é preferido, mas só anda depois do commit.
    List<String> preferred = List.of("a", "a", "leitor");
    int[] depth = {0};
    Run run =
        execution.run(
            options -> {
              String wanted = depth[0] < preferred.size() ? preferred.get(depth[0]) : "b";
              depth[0]++;
              return Math.max(0, options.indexOf(wanted));
            },
            Optional::empty);

    assertThat(seen).containsExactly(CartStatus.OPEN, CartStatus.PROCESSING);
    assertThat(run.schedule()).containsExactly("a", "a", "leitor", "a", "b", "b");
  }

  private Cart startProcessing() {
    Cart found = carts.findByIdForUpdate(cart.id()).orElseThrow();
    found.startProcessing();
    return carts.save(found);
  }

  private Run runFirstEnabled() {
    return execution.run(options -> 0, Optional::empty);
  }
}
