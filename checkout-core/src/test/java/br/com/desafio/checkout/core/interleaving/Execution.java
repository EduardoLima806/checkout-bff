package br.com.desafio.checkout.core.interleaving;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/**
 * Uma execução com concorrência controlada: cada ator roda em sua própria thread, mas só um avança
 * por vez. O ator para em cada {@link #step} e quem escolhe o próximo a andar é o chamador de
 * {@link #run}. Assim o código real roda sem alteração, e as mesmas escolhas dão sempre o mesmo
 * resultado.
 *
 * <p>O código entre dois passos roda junto com o primeiro deles.
 */
final class Execution {

  /** Variante padrão de um passo: nenhuma falha injetada. */
  static final String NORMAL = "";

  /** Resultado de uma execução. {@code schedule} basta para repeti-la. */
  record Run(List<String> schedule, List<String> trace, Optional<String> violation) {}

  /** Encerra a thread de um ator quando a execução termina antes dele. */
  private static final class Cancelled extends Error {
    Cancelled() {
      super("execução encerrada", null, false, false);
    }
  }

  private record Step(String label, BooleanSupplier enabled, Supplier<List<String>> variants) {}

  private record Option(Actor actor, String variant) {
    String name() {
      return variant.equals(NORMAL) ? actor.name : actor.name + " [" + variant + "]";
    }
  }

  private static final class Actor {
    final String name;
    final Runnable body;
    final Semaphore resume = new Semaphore(0);
    Step pending;
    String chosenVariant;
    boolean started;
    boolean finished;
    Throwable failure;

    Actor(String name, Runnable body) {
      this.name = name;
      this.body = body;
    }
  }

  private final List<Actor> actors = new ArrayList<>();
  private final List<String> trace = new ArrayList<>();
  private final ThreadLocal<Actor> current = new ThreadLocal<>();
  private final Semaphore paused = new Semaphore(0);
  private boolean cancelled;

  /** Registra um ator; pode ser chamado por outro ator no meio da execução. */
  void spawn(String name, Runnable body) {
    actors.add(new Actor(name, body));
  }

  void step(String label) {
    step(label, () -> true);
  }

  /** Passo que só pode ser escolhido enquanto {@code enabled} for verdadeiro (ex.: lock livre). */
  void step(String label, BooleanSupplier enabled) {
    step(label, enabled, () -> List.of(NORMAL));
  }

  /** Passo com mais de um desfecho possível; devolve o escolhido. */
  String step(String label, BooleanSupplier enabled, Supplier<List<String>> variants) {
    Actor actor = current.get();
    if (actor == null) {
      throw new AssertionError("passo fora de um ator: " + label);
    }
    actor.pending = new Step(label, enabled, variants);
    paused.release();
    actor.resume.acquireUninterruptibly();
    if (cancelled) {
      throw new Cancelled();
    }
    return actor.chosenVariant;
  }

  /** Acrescenta o resultado ao último passo do trace. */
  void note(String result) {
    trace.set(trace.size() - 1, trace.getLast() + " → " + result);
  }

  /**
   * Roda até todos os atores terminarem ou até a invariante quebrar.
   *
   * @param chooser recebe as opções do momento e devolve o índice da escolhida
   * @param invariant descrição da violação, ou vazio se está tudo certo; avaliada após cada passo
   */
  Run run(ToIntFunction<List<String>> chooser, Supplier<Optional<String>> invariant) {
    List<String> schedule = new ArrayList<>();
    try {
      startNewActors();
      while (true) {
        List<Option> options = options();
        if (options.isEmpty()) {
          failIfDeadlocked();
          return new Run(List.copyOf(schedule), List.copyOf(trace), Optional.empty());
        }
        List<String> names = options.stream().map(Option::name).toList();
        Option chosen = options.get(chooser.applyAsInt(names));
        schedule.add(chosen.name());
        trace.add(chosen.name() + ": " + chosen.actor().pending.label());
        advance(chosen);
        startNewActors();
        Optional<String> violation = invariant.get();
        if (violation.isPresent()) {
          return new Run(List.copyOf(schedule), List.copyOf(trace), violation);
        }
      }
    } finally {
      cancelRemaining();
    }
  }

  private List<Option> options() {
    List<Option> options = new ArrayList<>();
    for (Actor actor : actors) {
      if (!actor.finished && actor.pending.enabled().getAsBoolean()) {
        for (String variant : actor.pending.variants().get()) {
          options.add(new Option(actor, variant));
        }
      }
    }
    return options;
  }

  private void advance(Option option) {
    option.actor().chosenVariant = option.variant();
    option.actor().resume.release();
    awaitPause(option.actor());
  }

  /** Leva cada ator novo até o seu primeiro passo. */
  private void startNewActors() {
    for (int i = 0; i < actors.size(); i++) {
      Actor actor = actors.get(i);
      if (!actor.started) {
        actor.started = true;
        Thread.ofVirtual().name(actor.name).start(() -> runBody(actor));
        awaitPause(actor);
      }
    }
  }

  private void runBody(Actor actor) {
    current.set(actor);
    try {
      actor.body.run();
    } catch (Cancelled e) {
      // execução encerrada antes do fim do ator
    } catch (Throwable e) {
      actor.failure = e;
    } finally {
      actor.finished = true;
      paused.release();
    }
  }

  private void awaitPause(Actor actor) {
    paused.acquireUninterruptibly();
    if (actor.failure != null) {
      throw new AssertionError(
          "falha inesperada em " + actor.name + "\n" + String.join("\n", trace), actor.failure);
    }
  }

  private void failIfDeadlocked() {
    List<String> blocked =
        actors.stream()
            .filter(actor -> !actor.finished)
            .map(actor -> actor.name + " em '" + actor.pending.label() + "'")
            .toList();
    if (!blocked.isEmpty()) {
      throw new AssertionError("deadlock: " + blocked + "\n" + String.join("\n", trace));
    }
  }

  private void cancelRemaining() {
    cancelled = true;
    for (Actor actor : actors) {
      if (actor.started && !actor.finished) {
        actor.resume.release();
        paused.acquireUninterruptibly();
      }
    }
  }
}
