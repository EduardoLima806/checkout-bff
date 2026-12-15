package br.com.desafio.checkout.core.interleaving;

import br.com.desafio.checkout.core.domain.PaymentAttemptId;
import br.com.desafio.checkout.core.domain.PaymentOutcome;
import br.com.desafio.checkout.core.port.out.PaymentCharge;
import br.com.desafio.checkout.core.port.out.PaymentGateway;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Provedor que sempre aprova, mas pode cobrar e perder a resposta. As cobranças ficam fora do
 * banco: rollback não as desfaz.
 *
 * <p><b>É idempotente pelo id da tentativa</b>: repetir o pedido devolve o resultado original sem
 * cobrar de novo. Assim, duas cobranças no mesmo carrinho só podem vir de duas tentativas
 * diferentes, e nunca do retry de uma mesma mensagem.
 */
final class LossyPaymentProvider implements PaymentGateway {

  static final String RESPONSE_LOST = "resposta perdida";

  static final class ResponseLostException extends RuntimeException {
    ResponseLostException() {
      super(RESPONSE_LOST);
    }
  }

  private final Execution execution;
  private final Clock clock;
  private final Function<PaymentAttemptId, String> label;
  private final Map<PaymentAttemptId, PaymentOutcome> outcomes = new HashMap<>();
  private final List<PaymentCharge> charges = new ArrayList<>();
  private int lossesLeft;

  LossyPaymentProvider(
      Execution execution, Clock clock, Function<PaymentAttemptId, String> label, int maxLosses) {
    this.execution = execution;
    this.clock = clock;
    this.label = label;
    this.lossesLeft = maxLosses;
  }

  @Override
  public PaymentOutcome charge(PaymentCharge charge) {
    String attempt = label.apply(charge.attemptId());
    String variant =
        execution.step(
            "pedir cobrança de " + attempt,
            () -> true,
            () ->
                lossesLeft > 0
                    ? List.of(Execution.NORMAL, RESPONSE_LOST)
                    : List.of(Execution.NORMAL));

    PaymentOutcome outcome = outcomes.get(charge.attemptId());
    if (outcome == null) {
      outcome = PaymentOutcome.approvedPix("pix-" + attempt, clock.instant());
      outcomes.put(charge.attemptId(), outcome);
      charges.add(charge);
      execution.note(attempt + " COBRADA");
    } else {
      execution.note(attempt + " já cobrada, sem nova cobrança");
    }
    if (variant.equals(RESPONSE_LOST)) {
      lossesLeft--;
      throw new ResponseLostException();
    }
    return outcome;
  }

  List<PaymentCharge> charges() {
    return List.copyOf(charges);
  }
}
