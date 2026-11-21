package br.com.desafio.checkout.bff.precheckout;

import br.com.desafio.checkout.bff.observability.LogContext;
import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.port.in.PreCheckoutUseCase;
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
public class PreCheckoutController {

  /** Rota completa do pré-checkout (usada também nas métricas). */
  public static final String PATH = "/operations/pre-checkout";

  private static final Logger LOG = LoggerFactory.getLogger(PreCheckoutController.class);

  private final PreCheckoutUseCase preCheckout;

  public PreCheckoutController(PreCheckoutUseCase preCheckout) {
    this.preCheckout = Objects.requireNonNull(preCheckout, "preCheckout");
  }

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
