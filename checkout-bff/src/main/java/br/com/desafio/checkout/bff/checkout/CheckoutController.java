package br.com.desafio.checkout.bff.checkout;

import br.com.desafio.checkout.bff.config.CheckoutProperties;
import br.com.desafio.checkout.bff.observability.CorrelationIdFilter;
import br.com.desafio.checkout.bff.observability.LogContext;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.in.CheckoutStatusQuery;
import br.com.desafio.checkout.core.port.in.StartCheckoutUseCase;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Checkout assíncrono com polling (PRD RF-10 a RF-33).
 *
 * <ul>
 *   <li>{@code POST /operations/checkout}: valida o pedido e inicia o pagamento ({@code 202}).
 *   <li>{@code GET /operations/checkout/{cartId}}: {@code 200 PROCESSANDO} (com {@code
 *       Retry-After}), {@code 200} com o contrato de sucesso ou o {@code frontendError} ({@code
 *       PAYMENT_DECLINED}, {@code CART_NOT_FOUND}, {@code CHECKOUT_NOT_STARTED}).
 * </ul>
 *
 * <p>Só converte DTO ↔ core. A validação do cartão é síncrona (Bean Validation); as regras vêm dos
 * casos de uso. Todos os erros saem pelo {@code GlobalExceptionHandler} no padrão {@code
 * frontendError}.
 */
@RestController
@RequestMapping("/operations")
public class CheckoutController {

  static final String SIMULATION_HEADER = "X-Payment-Simulation";
  static final String STATUS_PATH = "/operations/checkout/{cartId}";

  /** Intervalo de polling recomendado ao frontend, em segundos (techspec → API Endpoints). */
  static final String RETRY_AFTER_SECONDS = "1";

  private final StartCheckoutUseCase startCheckout;
  private final CheckoutStatusQuery checkoutStatus;
  private final boolean simulationEnabled;

  public CheckoutController(
      StartCheckoutUseCase startCheckout,
      CheckoutStatusQuery checkoutStatus,
      CheckoutProperties properties) {
    this.startCheckout = Objects.requireNonNull(startCheckout, "startCheckout");
    this.checkoutStatus = Objects.requireNonNull(checkoutStatus, "checkoutStatus");
    this.simulationEnabled =
        Objects.requireNonNull(properties, "properties").simulation().enabled();
  }

  @PostMapping("/checkout")
  public ResponseEntity<CheckoutProcessingResponse> start(
      @Valid @RequestBody CheckoutRequest request,
      @RequestHeader(name = SIMULATION_HEADER, required = false) String simulation,
      @RequestAttribute(name = CorrelationIdFilter.ATTRIBUTE, required = false)
          String correlationId) {
    LogContext.cartId(request.cartId());
    SimulationHint hint = CheckoutMapper.toHint(simulation, simulationEnabled);
    PaymentAttempt attempt =
        startCheckout.start(CheckoutMapper.toCommand(request, hint, correlationId));
    URI location =
        UriComponentsBuilder.fromPath(STATUS_PATH).buildAndExpand(attempt.cartId()).toUri();
    return ResponseEntity.accepted()
        .location(location)
        .header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS)
        .body(CheckoutMapper.toProcessing(attempt));
  }

  /**
   * O resultado muda a cada consulta: {@code Cache-Control: no-store} impede que um proxy devolva
   * um {@code PROCESSANDO} antigo.
   */
  @GetMapping("/checkout/{cartId}")
  public ResponseEntity<CheckoutStatusResponse> status(@PathVariable UUID cartId) {
    LogContext.cartId(cartId);
    CheckoutStatusResponse body =
        CheckoutMapper.toStatusResponse(checkoutStatus.get(new CartId(cartId)));
    ResponseEntity.BodyBuilder response = ResponseEntity.ok().cacheControl(CacheControl.noStore());
    if (body instanceof CheckoutProcessingResponse) {
      response.header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS);
    }
    return response.body(body);
  }
}
