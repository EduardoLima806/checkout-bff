package br.com.desafio.checkout.mocks;

import java.util.List;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Serviço de produtos simulado: devolve o catálogo fixo de planos. */
@RestController
@RequestMapping("/mock/products")
public class ProductsMockController {

  private final FailureSimulator simulator;

  public ProductsMockController(FailureSimulator simulator) {
    this.simulator = Objects.requireNonNull(simulator, "simulator");
  }

  @GetMapping
  public ResponseEntity<List<MockProductResponse>> list() {
    if (simulator.delayAndDecideFailure()) {
      return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }
    return ResponseEntity.ok(MockCatalog.PRODUCTS);
  }
}
