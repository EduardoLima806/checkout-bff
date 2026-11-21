package br.com.desafio.checkout.bff.precheckout;

import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.INVALID_REQUEST;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.PRODUCT_NOT_FOUND;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.SERVICE_UNAVAILABLE;
import static br.com.desafio.checkout.bff.error.FrontendErrorCatalog.UNEXPECTED_ERROR;

import br.com.desafio.checkout.bff.config.ApiErrors;
import br.com.desafio.checkout.bff.observability.LogContext;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.port.in.PreCheckoutUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /operations/pre-checkout}: monta o carrinho a partir dos slugs (PRD RF-01 a RF-09).
 *
 * <p>Só converte DTO ↔ core. Erros de validação, de negócio ({@code PRODUCT_NOT_FOUND}) e de
 * upstream ({@code SERVICE_UNAVAILABLE}) saem pelo {@code GlobalExceptionHandler}.
 */
@RestController
@RequestMapping("/operations")
@Tag(name = "Checkout", description = "Pré-checkout, checkout assíncrono e consulta de status")
public class PreCheckoutController {

  /** Rota completa do pré-checkout (usada também nas métricas). */
  public static final String PATH = "/operations/pre-checkout";

  private static final Logger LOG = LoggerFactory.getLogger(PreCheckoutController.class);

  private final PreCheckoutUseCase preCheckout;

  public PreCheckoutController(PreCheckoutUseCase preCheckout) {
    this.preCheckout = Objects.requireNonNull(preCheckout, "preCheckout");
  }

  @Operation(
      summary = "Monta o carrinho a partir dos planos escolhidos",
      description =
          "Busca produtos e meios de pagamento nos serviços externos (com cache) e cria o"
              + " carrinho que o checkout vai usar. O carrinho expira após checkout.cart.ttl (padrão: 30 minutos).")
  @io.swagger.v3.oas.annotations.parameters.RequestBody(
      content =
          @Content(
              mediaType = "application/json",
              examples = {
                @ExampleObject(
                    name = "premium",
                    summary = "Um plano",
                    value =
                        """
                        {"products": [{"slug": "premium"}]}\
                        """),
                @ExampleObject(
                    name = "dois-planos",
                    summary = "Dois planos",
                    value =
                        """
                        {"products": [{"slug": "basico"}, {"slug": "familia"}]}\
                        """)
              }))
  @ApiResponse(
      responseCode = "201",
      description = "Carrinho criado",
      content =
          @Content(
              mediaType = "application/json",
              schema = @Schema(implementation = CartResponse.class),
              examples =
                  @ExampleObject(
                      name = "carrinho",
                      value =
                          """
                          {
                            "cartId": "3f6c1a52-8d0e-4b7a-9c21-5e4f8a7b6d10",
                            "products": [
                              {
                                "slug": "premium",
                                "name": "Premium",
                                "description": "Todo o catálogo em até 2 telas simultâneas, com \
                          qualidade Full HD e sem anúncios.",
                                "price": 39.90,
                                "currency": "BRL"
                              }
                            ],
                            "paymentMethods": [
                              {"name": "Cartão de Crédito"},
                              {"name": "Cartão de Débito"},
                              {"name": "Pix"}
                            ]
                          }\
                          """)))
  @ApiErrors({INVALID_REQUEST, PRODUCT_NOT_FOUND, SERVICE_UNAVAILABLE, UNEXPECTED_ERROR})
  @PostMapping("/pre-checkout")
  @ResponseStatus(HttpStatus.CREATED)
  public CartResponse preCheckout(@Valid @RequestBody PreCheckoutRequest request) {
    Cart cart = preCheckout.create(PreCheckoutMapper.toSlugs(request));
    LogContext.cartId(cart.id());
    LOG.info(
        "Carrinho {} criado com {} produto(s), total {}",
        cart.id(),
        cart.items().size(),
        cart.total().amount());
    return PreCheckoutMapper.toResponse(cart);
  }
}
