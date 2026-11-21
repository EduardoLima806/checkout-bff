package br.com.desafio.checkout.integration.gateway;

import br.com.desafio.checkout.core.domain.DeclineReason;
import br.com.desafio.checkout.core.domain.PaymentMethodType;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.out.PaymentCharge;
import br.com.desafio.checkout.core.port.out.PaymentGateway;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * Cobrança simulada, sem gateway real (PRD RF-21 a RF-24, RF-30). As regras são determinísticas:
 *
 * <ul>
 *   <li>cartão (crédito ou débito) terminado em {@value #DECLINED_CARD_SUFFIX} → recusado ({@code
 *       CARD_DECLINED});
 *   <li>Pix com {@link SimulationHint#DECLINE} (header {@code X-Payment-Simulation}) → recusado
 *       ({@code PIX_DECLINED});
 *   <li>demais casos → aprovado; no Pix, com um {@code pixCode} simulado.
 * </ul>
 *
 * <p>Cada cobrança espera uma latência sorteada entre os limites configurados, para o polling do
 * frontend ter o que mostrar.
 */
public class SimulatedPaymentGateway implements PaymentGateway {

  static final String DECLINED_CARD_SUFFIX = "0002";

  /** Espera bloqueante; substituível nos testes. */
  @FunctionalInterface
  public interface Sleeper {
    void sleep(Duration duration) throws InterruptedException;
  }

  private final Clock clock;
  private final PixCodeGenerator pixCodes;
  private final Duration minLatency;
  private final Duration maxLatency;
  private final RandomGenerator random;
  private final Sleeper sleeper;

  public SimulatedPaymentGateway(
      Clock clock,
      PixCodeGenerator pixCodes,
      SimulatedGatewayProperties properties,
      RandomGenerator random,
      Sleeper sleeper) {
    this.clock = Objects.requireNonNull(clock, "clock");
    this.pixCodes = Objects.requireNonNull(pixCodes, "pixCodes");
    Objects.requireNonNull(properties, "properties");
    this.minLatency = properties.minLatency();
    this.maxLatency = properties.maxLatency();
    this.random = Objects.requireNonNull(random, "random");
    this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
  }

  /**
   * @throws IllegalArgumentException se o meio for desconhecido ou o cartão vier sem os últimos
   *     dígitos (o checkout já barra os dois casos: chegar aqui é defeito)
   */
  @Override
  public PaymentOutcome charge(PaymentCharge charge) {
    Objects.requireNonNull(charge, "charge");
    PaymentMethodType type =
        PaymentMethodType.fromName(charge.method())
            .orElseThrow(() ->
                new IllegalArgumentException("meio de pagamento desconhecido: " + charge.method()));
    if (type.requiresCard() && charge.lastDigits() == null) {
      throw new IllegalArgumentException("cobrança de cartão sem os últimos dígitos");
    }

    simulateLatency();
    Instant now = clock.instant();

    if (type == PaymentMethodType.PIX) {
      return charge.hint() == SimulationHint.DECLINE
          ? PaymentOutcome.declined(DeclineReason.PIX_DECLINED, now)
          : PaymentOutcome.approvedPix(pixCodes.generate(charge.attemptId(), charge.amount()), now);
    }
    return DECLINED_CARD_SUFFIX.equals(charge.lastDigits())
        ? PaymentOutcome.declined(DeclineReason.CARD_DECLINED, now)
        : PaymentOutcome.approved(now);
  }

  private void simulateLatency() {
    long spread = maxLatency.minus(minLatency).toMillis();
    Duration latency = minLatency.plusMillis(spread == 0 ? 0 : random.nextLong(spread + 1));
    if (latency.isZero()) {
      return;
    }
    try {
      sleeper.sleep(latency);
    } catch (InterruptedException e) {
      // Desligamento do listener: a mensagem volta para a fila e é processada depois.
      Thread.currentThread().interrupt();
      throw new IllegalStateException("cobrança simulada interrompida", e);
    }
  }
}
