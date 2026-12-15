package br.com.desafio.checkout.core.interleaving;

import br.com.desafio.checkout.core.interleaving.Execution.Run;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Busca em profundidade por todas as ordens possíveis de um {@link CheckoutScenario}. Cada ordem é
 * uma execução nova, do zero: repete as escolhas da anterior até certo ponto e troca a última que
 * ainda tem alternativa. Uma execução que viola a invariante para ali mesmo, então conta como uma
 * ordem só, sem as continuações.
 */
final class InterleavingExplorer {

  /**
   * @param complete se todas as ordens foram exploradas
   * @param counterexamples a execução mais curta de cada tipo de violação
   */
  record Report(
      long orderings,
      long violations,
      boolean complete,
      Duration elapsed,
      Collection<Run> counterexamples) {

    String describe() {
      StringBuilder text =
          new StringBuilder(
              "%d ordens exploradas (%s) em %d ms; %d com violação%n"
                  .formatted(
                      orderings,
                      complete ? "todas" : "parou na primeira violação",
                      elapsed.toMillis(),
                      violations));
      counterexamples.forEach(run -> text.append(InterleavingExplorer.describe(run)));
      return text.toString();
    }
  }

  private record Decision(List<String> options, int index) {}

  private InterleavingExplorer() {}

  static Report exploreAll(CheckoutScenario scenario) {
    return explore(scenario, false);
  }

  static Report exploreUntilViolation(CheckoutScenario scenario) {
    return explore(scenario, true);
  }

  /** Repete uma ordem já encontrada ({@link Run#schedule()}). */
  static Run replay(CheckoutScenario scenario, List<String> schedule) {
    int[] depth = {0};
    Run run =
        scenario.run(options -> {
          int index = depth[0] < schedule.size() ? options.indexOf(schedule.get(depth[0])) : -1;
          if (index < 0) {
            throw new IllegalArgumentException(
                "a ordem não se aplica ao cenário no passo " + (depth[0] + 1) + ": " + options);
          }
          depth[0]++;
          return index;
        });
    if (depth[0] != schedule.size()) {
      throw new IllegalArgumentException("a execução terminou antes do fim da ordem");
    }
    return run;
  }

  static String describe(Run run) {
    StringBuilder text = new StringBuilder();
    text.append("%n%s%n".formatted(run.violation().orElse("sem violação")));
    for (int i = 0; i < run.trace().size(); i++) {
      text.append("%3d. %s%n".formatted(i + 1, run.trace().get(i)));
    }
    return text.toString();
  }

  private static Report explore(CheckoutScenario scenario, boolean stopAtViolation) {
    long start = System.nanoTime();
    long orderings = 0;
    long violations = 0;
    Map<String, Run> shortest = new TreeMap<>();
    List<Decision> path = new ArrayList<>();
    boolean complete = false;
    while (!complete && !(stopAtViolation && violations > 0)) {
      Run run = runFollowing(scenario, path);
      orderings++;
      if (run.violation().isPresent()) {
        violations++;
        shortest.merge(
            run.violation().get(),
            run,
            (best, other) -> other.trace().size() < best.trace().size() ? other : best);
      }
      complete = !moveToNextOrdering(path);
    }
    return new Report(
        orderings,
        violations,
        complete,
        Duration.ofNanos(System.nanoTime() - start),
        List.copyOf(shortest.values()));
  }

  /** Segue {@code path} e, depois dele, escolhe sempre a primeira opção, registrando-a. */
  private static Run runFollowing(CheckoutScenario scenario, List<Decision> path) {
    int[] depth = {0};
    return scenario.run(options -> {
      if (depth[0] == path.size()) {
        path.add(new Decision(options, 0));
      }
      Decision decision = path.get(depth[0]++);
      if (!decision.options().equals(options)) {
        throw new AssertionError(
            "execução não determinística: esperado " + decision.options() + ", obtido " + options);
      }
      return decision.index();
    });
  }

  /** Troca a última escolha que ainda tem alternativa; {@code false} se não sobrou nenhuma. */
  private static boolean moveToNextOrdering(List<Decision> path) {
    while (!path.isEmpty()) {
      Decision last = path.removeLast();
      if (last.index() + 1 < last.options().size()) {
        path.add(new Decision(last.options(), last.index() + 1));
        return true;
      }
    }
    return false;
  }
}
