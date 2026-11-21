package br.com.desafio.checkout.bff.checkout;

import br.com.desafio.checkout.bff.validation.CardNumber;
import br.com.desafio.checkout.bff.validation.FutureExpiry;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Dados do cartão no corpo do checkout (contrato do desafio). Qualquer violação aqui vira {@code
 * INVALID_CARD_DATA} (PRD RF-13, RF-15).
 *
 * <p>Vive só durante a requisição: o mapper extrai os últimos 4 dígitos e o PAN e o CVV são
 * descartados, nunca chegando ao core, ao banco, aos eventos ou aos logs. Por isso {@link
 * #toString()} é mascarado: um log acidental do DTO não expõe o cartão.
 *
 * @param number PAN só com dígitos (ver {@link CardNumber})
 * @param expiry validade {@code MM/AA}
 * @param cvv 3 ou 4 dígitos
 */
public record CardRequest(
    @NotBlank @Size(max = 128) String holderName,
    @NotBlank @CardNumber String number,
    @NotBlank @FutureExpiry String expiry,
    @NotBlank @Pattern(regexp = "\\d{3,4}") String cvv) {

  private static final String MASK = "***";
  private static final int VISIBLE_DIGITS = 4;

  /** Últimos 4 caracteres do número, ou {@code null} se o número for menor que isso. */
  public String lastDigits() {
    return number == null || number.length() < VISIBLE_DIGITS
        ? null
        : number.substring(number.length() - VISIBLE_DIGITS);
  }

  /** Mascara titular, número (exceto os 4 últimos dígitos), validade e CVV. */
  @Override
  public String toString() {
    String last = lastDigits();
    return "CardRequest[holderName="
        + MASK
        + ", number="
        + (last == null ? MASK : "************" + last)
        + ", expiry="
        + MASK
        + ", cvv="
        + MASK
        + "]";
  }
}
