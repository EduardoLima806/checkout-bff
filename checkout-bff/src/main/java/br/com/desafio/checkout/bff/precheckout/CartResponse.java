package br.com.desafio.checkout.bff.precheckout;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Carrinho pronto para a tela de pagamento (PRD RF-04, exemplo do desafio). {@code price} é número
 * JSON com duas casas ({@code 39.90}) e {@code currency} é o código ISO 4217 ({@code BRL}).
 */
public record CartResponse(
    UUID cartId, List<ProductResponse> products, List<PaymentMethodResponse> paymentMethods) {

  public CartResponse {
    products = List.copyOf(products);
    paymentMethods = List.copyOf(paymentMethods);
  }

  public record ProductResponse(
      String slug, String name, String description, BigDecimal price, String currency) {}

  public record PaymentMethodResponse(String name) {}
}
