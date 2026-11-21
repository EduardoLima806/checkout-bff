package br.com.desafio.checkout.bff.checkout;

import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.CART_ALREADY_PAID;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.CART_EXPIRED;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.CART_NOT_FOUND;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.CHECKOUT_NOT_STARTED;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.INVALID_CARD_DATA;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.INVALID_REQUEST;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.PAYMENT_DECLINED;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.PAYMENT_IN_PROGRESS;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.PAYMENT_METHOD_NOT_ALLOWED;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.UNEXPECTED_ERROR;

import br.com.desafio.checkout.bff.config.ApiErrors;
import br.com.desafio.checkout.bff.config.CheckoutProperties;
import br.com.desafio.checkout.bff.observability.CorrelationIdFilter;
import br.com.desafio.checkout.bff.observability.LogContext;
import br.com.desafio.checkout.core.domain.CartId;
import br.com.desafio.checkout.core.domain.PaymentAttempt;
import br.com.desafio.checkout.core.domain.SimulationHint;
import br.com.desafio.checkout.core.port.in.CheckoutStatusQuery;
import br.com.desafio.checkout.core.port.in.StartCheckoutUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Checkout")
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

  @Operation(
      summary = "Valida o pedido e inicia o pagamento",
      description =
          "Erros de validação voltam nesta chamada. Aceito o pedido, o pagamento é processado de"
              + " forma assíncrona: consulte o resultado em GET /operations/checkout/{cartId}"
              + " (Location) a cada 1 s (Retry-After), no máximo 15 vezes. Cartão com final 0002"
              + " é recusado; os demais cartões válidos são aprovados.")
  @io.swagger.v3.oas.annotations.parameters.RequestBody(
      content =
          @Content(
              mediaType = "application/json",
              examples = {
                @ExampleObject(
                    name = "cartao-aprovado",
                    summary = "Cartão de crédito aprovado",
                    value =
                        """
                        {
                          "cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10",
                          "paymentMethod": {
                            "name": "Cartão de Crédito",
                            "card": {
                              "holderName": "Ana Souza",
                              "number": "4242424242424242",
                              "expiry": "12/30",
                              "cvv": "123"
                            }
                          }
                        }\
                        """),
                @ExampleObject(
                    name = "cartao-recusado",
                    summary = "Cartão de débito recusado (final 0002)",
                    value =
                        """
                        {
                          "cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10",
                          "paymentMethod": {
                            "name": "Cartão de Débito",
                            "card": {
                              "holderName": "Ana Souza",
                              "number": "4000000000000002",
                              "expiry": "12/30",
                              "cvv": "123"
                            }
                          }
                        }\
                        """),
                @ExampleObject(
                    name = "pix",
                    summary = "Pix (recusa com X-Payment-Simulation: DECLINE)",
                    value =
                        """
                        {
                          "cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10",
                          "paymentMethod": {"name": "Pix"}
                        }\
                        """)
              }))
  @ApiResponse(
      responseCode = "202",
      description = "Pagamento aceito e em processamento",
      headers = {
        @Header(
            name = "Location",
            description = "URL de consulta do status",
            schema = @Schema(type = "string", example = "/operations/checkout/{cartId}")),
        @Header(
            name = "Retry-After",
            description = "Intervalo de polling recomendado, em segundos",
            schema = @Schema(type = "integer", example = "1"))
      },
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = CheckoutProcessingResponse.class),
              examples =
                  @ExampleObject(
                      name = "processando",
                      value =
                          """
                          {"cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10", \
                          "status": "PROCESSANDO"}\
                          """)))
  @ApiErrors({
    INVALID_REQUEST,
    INVALID_CARD_DATA,
    PAYMENT_METHOD_NOT_ALLOWED,
    CART_NOT_FOUND,
    CART_EXPIRED,
    CART_ALREADY_PAID,
    PAYMENT_IN_PROGRESS,
    UNEXPECTED_ERROR
  })
  @PostMapping("/checkout")
  public ResponseEntity<CheckoutProcessingResponse> start(
      @Valid @RequestBody CheckoutRequest request,
      @Parameter(
              description =
                  "Simulação de recusa do Pix (demonstração da tela de erro). Só tem efeito com"
                      + " checkout.simulation.enabled=true (perfis dev e docker); caso contrário"
                      + " é ignorado. Cartões não usam este header: a recusa vem do final 0002.",
              schema = @Schema(type = "string", allowableValues = "DECLINE"),
              example = "DECLINE")
          @RequestHeader(name = SIMULATION_HEADER, required = false)
          String simulation,
      @Parameter(hidden = true)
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
  @Operation(
      summary = "Consulta o resultado do pagamento (polling)",
      description =
          "200 PROCESSANDO (com Retry-After) enquanto o pagamento está em andamento; 200 com o"
              + " contrato de sucesso quando aprovado (lastDigits no cartão, pixCode no Pix);"
              + " 422 PAYMENT_DECLINED quando recusado.")
  @ApiResponse(
      responseCode = "200",
      description = "Em processamento ou aprovado",
      content =
          @Content(
              mediaType = "application/json",
              schema =
                  @Schema(
                      oneOf = {CheckoutProcessingResponse.class, CheckoutSuccessResponse.class}),
              examples = {
                @ExampleObject(
                    name = "processando",
                    value =
                        """
                        {"cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10", \
                        "status": "PROCESSANDO"}\
                        """),
                @ExampleObject(
                    name = "aprovado-cartao",
                    summary = "Aprovado com cartão",
                    value =
                        """
                        {
                          "cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10",
                          "status": "APROVADO",
                          "paidAt": "2026-11-20T16:00:00Z",
                          "payment": {
                            "method": "Cartão de Crédito",
                            "lastDigits": "4242",
                            "amount": 39.90,
                            "currency": "BRL"
                          },
                          "products": [{"slug": "premium", "name": "Premium", "price": 39.90}]
                        }\
                        """),
                @ExampleObject(
                    name = "aprovado-pix",
                    summary = "Aprovado com Pix",
                    value =
                        """
                        {
                          "cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10",
                          "status": "APROVADO",
                          "paidAt": "2026-11-20T16:00:00Z",
                          "payment": {
                            "method": "Pix",
                            "pixCode": "00020101021226490014br.gov.bcb.pix0127pagamentos@checkout.example520400005303986540539.905802BR5920CHECKOUT ASSINATURAS6009SAO PAULO62360532588f9d0528ea4ed8aa4889e9089b3b556304FC6C",
                            "amount": 39.90,
                            "currency": "BRL"
                          },
                          "products": [{"slug": "premium", "name": "Premium", "price": 39.90}]
                        }\
                        """)
              }))
  @ApiErrors({
    INVALID_REQUEST,
    PAYMENT_DECLINED,
    CART_NOT_FOUND,
    CHECKOUT_NOT_STARTED,
    UNEXPECTED_ERROR
  })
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
