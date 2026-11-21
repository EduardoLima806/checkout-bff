package br.com.desafio.checkout.core.port.in;

import br.com.desafio.checkout.core.domain.Cart;
import br.com.desafio.checkout.core.domain.ProductSlug;
import java.util.List;

/** Pré-checkout: monta e persiste o carrinho a partir dos slugs escolhidos. */
public interface PreCheckoutUseCase {

  Cart create(List<ProductSlug> slugs);
}
