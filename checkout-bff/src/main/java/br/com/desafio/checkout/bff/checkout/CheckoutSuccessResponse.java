package br.com.desafio.checkout.bff.checkout;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Contrato de sucesso do desafio para a tela de sucesso (PRD RF-29, RF-30).
 *
 * <pre>
 * {"cartId": "…", "status": "APROVADO", "paidAt": "2026-10-14T16:00:00Z",
 *  "payment": {"method": "Cartão de Crédito", "lastDigits": "4242", "amount": 39.90, "currency": "BRL"},
 *  "products": [{"slug": "premium", "name": "Plano Premium", "price": 39.90}]}
 * </pre>
 *
 * @param status sempre {@code "APROVADO"}
 * @param paidAt instante da aprovação em UTC, com precisão de segundos (ISO-8601)
 */
public record CheckoutSuccessResponse(
    UUID cartId, String status, Instant paidAt, Payment payment, List<ProductResponse> products)
    implements CheckoutStatusResponse {

  public CheckoutSuccessResponse {
    products = List.copyOf(products);
  }

  /**
   * Dados do pagamento. {@code lastDigits} (cartão) e {@code pixCode} (Pix) são mutuamente
   * exclusivos: o ausente não aparece no JSON. Nenhum dado de cartão além dos 4 últimos dígitos.
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record Payment(
      String method, String lastDigits, String pixCode, BigDecimal amount, String currency) {}

  public record ProductResponse(String slug, String name, BigDecimal price) {}
}
