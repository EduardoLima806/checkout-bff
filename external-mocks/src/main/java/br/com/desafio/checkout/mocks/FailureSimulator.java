package br.com.desafio.checkout.mocks;

import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;

/**
 * Aplica a latência configurada e sorteia se a resposta deve falhar, conforme {@code
 * mocks.failure-rate}. Serve para exercitar timeout, retry e circuit breaker dos clientes.
 */
public class FailureSimulator {

  private final MocksProperties properties;
  private final DoubleSupplier random;

  public FailureSimulator(MocksProperties properties) {
    this(properties, () -> ThreadLocalRandom.current().nextDouble());
  }

  FailureSimulator(MocksProperties properties, DoubleSupplier random) {
    this.properties = Objects.requireNonNull(properties, "properties");
    this.random = Objects.requireNonNull(random, "random");
  }

  /**
   * Aguarda a latência configurada e indica se esta resposta deve simular uma falha.
   *
   * @return {@code true} quando a chamada deve responder {@code 503}
   */
  public boolean delayAndDecideFailure() {
    delay();
    double failureRate = properties.failureRate();
    return failureRate > 0 && random.getAsDouble() < failureRate;
  }

  private void delay() {
    if (properties.latency().isPositive()) {
      try {
        Thread.sleep(properties.latency());
      } catch (InterruptedException e) {
        // Encerramento da aplicação: responde sem completar a espera e preserva o sinal.
        Thread.currentThread().interrupt();
      }
    }
  }
}
