package br.com.desafio.checkout.mocks;

import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Serviço de meios de pagamento simulado: Cartão de Crédito, Cartão de Débito e Pix. */
@RestController
@RequestMapping("/mock/payment-methods")
public class PaymentMethodsMockController {

  private final FailureSimulator simulator;

  public PaymentMethodsMockController(FailureSimulator simulator) {
    this.simulator = Objects.requireNonNull(simulator, "simulator");
  }

  @GetMapping
  public ResponseEntity<List<MockPaymentMethodResponse>> list() {
    if (simulator.delayAndDecideFailure()) {
      return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }
    return ResponseEntity.ok(MockCatalog.PAYMENT_METHODS);
  }
}
