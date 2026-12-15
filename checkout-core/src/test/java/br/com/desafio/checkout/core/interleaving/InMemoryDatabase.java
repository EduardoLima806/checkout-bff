package br.com.desafio.checkout.core.interleaving;

import br.com.desafio.checkout.core.domain.BusinessError;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.CheckoutException;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.domain.PaymentStatus;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentEventPublisher;
import br.com.desafio.checkout.core.port.out.PaymentRequested;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Banco em memória com o que os casos de uso esperam do PostgreSQL: {@code READ COMMITTED}, locks
 * de linha até o fim da transação, versão otimista do carrinho, o índice único {@code
 * ux_attempt_active} e o outbox (eventos só saem no commit).
 *
 * <p>{@link #inTransaction} faz o papel do {@code @Transactional}, que não tem efeito sem o Spring.
 * Os agregados são mutáveis, então toda leitura e toda escrita é uma cópia.
 */
final class InMemoryDatabase {

  enum CartLock {
    /** {@code SELECT ... FOR UPDATE}, como em produção. */
    PESSIMISTIC,
    /** Defeito proposital: {@code findByIdForUpdate} lê sem travar. */
    BROKEN
  }

  private static final class Transaction {
    final Map<CartId, Cart> carts = new LinkedHashMap<>();
    final Map<PaymentAttemptId, PaymentAttempt> attempts = new LinkedHashMap<>();
    final List<PaymentRequested> outbox = new ArrayList<>();
  }

  private final Execution execution;
  private final CartLock cartLock;
  private final Consumer<PaymentRequested> onEventCommitted;

  private final Map<CartId, Cart> carts = new LinkedHashMap<>();
  private final Map<PaymentAttemptId, PaymentAttempt> attempts = new LinkedHashMap<>();
  private final Map<String, Transaction> lockOwners = new HashMap<>();
  private final Map<PaymentAttemptId, String> labels = new HashMap<>();
  private final ThreadLocal<Transaction> current = new ThreadLocal<>();

  InMemoryDatabase(
      Execution execution, CartLock cartLock, Consumer<PaymentRequested> onEventCommitted) {
    this.execution = execution;
    this.cartLock = cartLock;
    this.onEventCommitted = onEventCommitted;
  }

  /** Grava o estado inicial, fora de qualquer transação. */
  void seed(Cart cart) {
    carts.put(cart.id(), copy(cart, cart.version()));
  }

  /** Estado confirmado, para as verificações. */
  Cart committedCart(CartId id) {
    Cart cart = carts.get(id);
    return copy(cart, cart.version());
  }

  /** Nome estável da tentativa (A1, A2, ...), na ordem de criação: os ids são aleatórios. */
  String label(PaymentAttemptId id) {
    return labels.computeIfAbsent(id, ignored -> "A" + (labels.size() + 1));
  }

  /**
   * Não há passo no início: abrir a transação não altera nada que outro ator veja. Quem lê algo
   * antes da primeira operação no banco (o relógio, por exemplo) precisa de um passo próprio antes.
   */
  <T> T inTransaction(Supplier<T> useCase) {
    Transaction tx = new Transaction();
    current.set(tx);
    try {
      T result = useCase.get();
      execution.step("commit");
      carts.putAll(tx.carts);
      attempts.putAll(tx.attempts);
      releaseLocks(tx);
      tx.outbox.forEach(onEventCommitted);
      return result;
    } catch (RuntimeException e) {
      execution.step("rollback");
      releaseLocks(tx);
      throw e;
    } finally {
      current.remove();
    }
  }

  CartRepository cartRepository() {
    return new Carts();
  }

  PaymentAttemptRepository attemptRepository() {
    return new Attempts();
  }

  PaymentEventPublisher eventPublisher() {
    return event -> transaction().outbox.add(event);
  }

  private Transaction transaction() {
    Transaction tx = current.get();
    if (tx == null) {
      throw new AssertionError("operação exige transação ativa");
    }
    return tx;
  }

  /** Espera o lock; quem o pega fica com ele até o commit ou rollback. */
  private void stepWithLock(String label, String lock) {
    Transaction tx = transaction();
    execution.step(label, () -> lockOwners.getOrDefault(lock, tx) == tx);
    lockOwners.put(lock, tx);
  }

  private void releaseLocks(Transaction tx) {
    lockOwners.values().removeIf(owner -> owner == tx);
  }

  /** O que a transação atual enxerga: o confirmado mais as próprias escritas. */
  private Map<PaymentAttemptId, PaymentAttempt> visibleAttempts() {
    Map<PaymentAttemptId, PaymentAttempt> visible = new LinkedHashMap<>(attempts);
    Transaction tx = current.get();
    if (tx != null) {
      visible.putAll(tx.attempts);
    }
    return visible;
  }

  private Optional<Cart> visibleCart(CartId id) {
    Transaction tx = current.get();
    Cart cart = tx == null ? carts.get(id) : tx.carts.getOrDefault(id, carts.get(id));
    return Optional.ofNullable(cart).map(found -> copy(found, found.version()));
  }

  private static String cartRow(CartId id) {
    return "cart " + id;
  }

  /**
   * Um lock só para as tentativas do carrinho: no PostgreSQL, um INSERT que conflita com o índice
   * {@code ux_attempt_active} também espera a transação que está alterando a outra tentativa.
   */
  private static String attemptRows(CartId id) {
    return "attempts " + id;
  }

  private static Cart copy(Cart cart, long version) {
    return Cart.restore(
        cart.id(),
        cart.items(),
        cart.allowedMethods(),
        cart.total(),
        cart.status(),
        cart.createdAt(),
        cart.expiresAt(),
        version);
  }

  private static PaymentAttempt copy(PaymentAttempt attempt) {
    return PaymentAttempt.restore(
        attempt.id(),
        attempt.cartId(),
        attempt.method(),
        attempt.status(),
        attempt.amount(),
        attempt.lastDigits().orElse(null),
        attempt.pixCode().orElse(null),
        attempt.declineReason().orElse(null),
        attempt.correlationId(),
        attempt.createdAt(),
        attempt.processedAt().orElse(null));
  }

  private final class Carts implements CartRepository {

    @Override
    public Cart save(Cart cart) {
      Transaction tx = transaction();
      stepWithLock("gravar carrinho " + cart.status(), cartRow(cart.id()));
      long version = visibleCart(cart.id()).map(Cart::version).orElse(cart.version());
      if (version != cart.version()) {
        execution.note("versão desatualizada");
        throw new IllegalStateException("carrinho alterado por outra transação");
      }
      Cart saved = copy(cart, version + 1);
      tx.carts.put(cart.id(), saved);
      return copy(saved, saved.version());
    }

    @Override
    public Optional<Cart> findById(CartId id) {
      execution.step("ler carrinho");
      return noted(visibleCart(id));
    }

    @Override
    public Optional<Cart> findByIdForUpdate(CartId id) {
      transaction();
      if (cartLock == CartLock.BROKEN) {
        execution.step("ler carrinho SEM lock");
      } else {
        stepWithLock("lock e leitura do carrinho", cartRow(id));
      }
      return noted(visibleCart(id));
    }

    private Optional<Cart> noted(Optional<Cart> cart) {
      execution.note(cart.map(found -> found.status().name()).orElse("não existe"));
      return cart;
    }
  }

  private final class Attempts implements PaymentAttemptRepository {

    @Override
    public PaymentAttempt save(PaymentAttempt attempt) {
      Transaction tx = transaction();
      stepWithLock(
          "gravar " + label(attempt.id()) + " " + attempt.status(), attemptRows(attempt.cartId()));
      boolean conflict =
          isActive(attempt)
              && visibleAttempts().values().stream()
                  .filter(other -> other.cartId().equals(attempt.cartId()))
                  .filter(other -> !other.id().equals(attempt.id()))
                  .anyMatch(Attempts::isActive);
      if (conflict) {
        execution.note("viola ux_attempt_active");
        throw new CheckoutException(BusinessError.PAYMENT_IN_PROGRESS, attempt.cartId());
      }
      tx.attempts.put(attempt.id(), copy(attempt));
      return copy(attempt);
    }

    private static boolean isActive(PaymentAttempt attempt) {
      return attempt.status() != PaymentStatus.RECUSADO;
    }

    /**
     * Com {@code createdAt} igual, vence a última gravada. O banco real desempata pelo id, que é
     * aleatório e tornaria a execução impossível de repetir.
     */
    @Override
    public Optional<PaymentAttempt> findLatestByCart(CartId id) {
      execution.step("ler última tentativa");
      Optional<PaymentAttempt> latest =
          visibleAttempts().values().stream()
              .filter(attempt -> attempt.cartId().equals(id))
              .reduce((a, b) -> b.createdAt().isBefore(a.createdAt()) ? a : b)
              .map(InMemoryDatabase::copy);
      execution.note(
          latest.map(found -> label(found.id()) + " " + found.status()).orElse("nenhuma"));
      return latest;
    }

    @Override
    public boolean finalizeIfProcessing(PaymentAttemptId id, PaymentOutcome outcome) {
      Transaction tx = transaction();
      PaymentAttempt target = visibleAttempts().get(id);
      if (target == null) {
        return false;
      }
      stepWithLock(
          "finalizar " + label(id) + " como " + describe(outcome), attemptRows(target.cartId()));
      // Relê depois do lock: outra transação pode ter finalizado durante a espera.
      PaymentAttempt attempt = copy(visibleAttempts().get(id));
      if (attempt.status() != PaymentStatus.PROCESSANDO) {
        execution.note("já estava " + attempt.status());
        return false;
      }
      attempt.finish(outcome);
      tx.attempts.put(id, attempt);
      return true;
    }

    private static String describe(PaymentOutcome outcome) {
      return outcome.status()
          + (outcome.declineReason() == null ? "" : "(" + outcome.declineReason() + ")");
    }

    @Override
    public List<PaymentAttempt> findProcessingCreatedBefore(Instant cutoff, int limit) {
      execution.step("buscar tentativas presas");
      List<PaymentAttempt> stuck =
          visibleAttempts().values().stream()
              .filter(attempt -> attempt.status() == PaymentStatus.PROCESSANDO)
              .filter(attempt -> attempt.createdAt().isBefore(cutoff))
              .sorted(Comparator.comparing(PaymentAttempt::createdAt))
              .limit(limit)
              .map(InMemoryDatabase::copy)
              .toList();
      execution.note(
          stuck.isEmpty()
              ? "nenhuma"
              : String.join(", ", stuck.stream().map(attempt -> label(attempt.id())).toList()));
      return stuck;
    }
  }
}
