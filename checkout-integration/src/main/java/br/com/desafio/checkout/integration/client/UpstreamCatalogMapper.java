package br.com.desafio.checkout.integration.client;

import br.com.desafio.checkout.core.domain.Money;
import br.com.desafio.checkout.core.domain.PaymentMethod;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.core.domain.ProductSlug;
import br.com.desafio.checkout.integration.client.dto.PaymentMethodResponse;
import br.com.desafio.checkout.integration.client.dto.ProductResponse;
import java.util.Currency;
import java.util.List;

/** Traduz os contratos dos serviços externos para o domínio, rejeitando respostas inválidas. */
final class UpstreamCatalogMapper {

  private UpstreamCatalogMapper() {}

  static List<Product> toProducts(List<ProductResponse> body) {
    return requireBody(body, "produtos").stream().map(UpstreamCatalogMapper::toProduct).toList();
  }

  static List<PaymentMethod> toPaymentMethods(List<PaymentMethodResponse> body) {
    return requireBody(body, "meios de pagamento").stream()
        .map(UpstreamCatalogMapper::toPaymentMethod)
        .toList();
  }

  static Product toProduct(ProductResponse response) {
    if (response == null
        || response.slug() == null
        || response.name() == null
        || response.description() == null
        || response.price() == null
        || response.currency() == null) {
      throw new InvalidUpstreamResponseException("produto com campos obrigatórios ausentes");
    }
    try {
      return new Product(
          new ProductSlug(response.slug()),
          response.name(),
          response.description(),
          new Money(response.price(), Currency.getInstance(response.currency())));
    } catch (IllegalArgumentException e) {
      throw new InvalidUpstreamResponseException("produto inválido: " + response.slug(), e);
    }
  }

  static PaymentMethod toPaymentMethod(PaymentMethodResponse response) {
    if (response == null || response.name() == null) {
      throw new InvalidUpstreamResponseException("meio de pagamento sem nome");
    }
    try {
      return new PaymentMethod(response.name());
    } catch (IllegalArgumentException e) {
      throw new InvalidUpstreamResponseException("meio de pagamento inválido", e);
    }
  }

  private static <T> List<T> requireBody(List<T> body, String what) {
    if (body == null) {
      throw new InvalidUpstreamResponseException("resposta vazia do serviço de " + what);
    }
    return body;
  }
}
