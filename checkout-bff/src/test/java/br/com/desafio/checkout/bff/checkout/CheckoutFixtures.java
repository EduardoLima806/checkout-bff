package br.com.desafio.checkout.bff.checkout;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

/** Dados de apoio dos testes do checkout. */
final class CheckoutFixtures {

  static final UUID CART_ID = UUID.fromString("3f2c8a3e-6d1b-4c4e-9b8f-1a2b3c4d5e6f");
  static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-20T12:00:00Z"), ZoneOffset.UTC);

  static final String CREDIT = "Cartão de Crédito";
  static final String DEBIT = "Cartão de Débito";
  static final String PIX = "Pix";

  /** Passa no Luhn; aprova na simulação. */
  static final String APPROVED_PAN = "4242424242424242";

  /** Exemplo do PDF do desafio: falha no Luhn. */
  static final String PDF_PAN = "4111111111114242";

  static final String CVV = "987";

  private CheckoutFixtures() {}

  static CardRequest card(String number) {
    return new CardRequest("Ana Souza", number, "12/28", CVV);
  }

  static CardRequest card() {
    return card(APPROVED_PAN);
  }

  static CheckoutRequest request(String method, CardRequest card) {
    return new CheckoutRequest(CART_ID, new PaymentMethodRequest(method, card));
  }

  static String cardJson(String holderName, String number, String expiry, String cvv) {
    return """
    {"holderName": %s, "number": %s, "expiry": %s, "cvv": %s}\
    """
        .formatted(quote(holderName), quote(number), quote(expiry), quote(cvv));
  }

  static String cardJson(String number) {
    return cardJson("Ana Souza", number, "12/28", CVV);
  }

  static String body(String method, String cardJson) {
    return body(CART_ID.toString(), method, cardJson);
  }

  static String body(String cartId, String method, String cardJson) {
    return """
    {"cartId": %s, "paymentMethod": {"name": %s%s}}\
    """
        .formatted(quote(cartId), quote(method), cardJson == null ? "" : ", \"card\": " + cardJson);
  }

  private static String quote(String value) {
    return value == null ? "null" : "\"" + value + "\"";
  }
}
