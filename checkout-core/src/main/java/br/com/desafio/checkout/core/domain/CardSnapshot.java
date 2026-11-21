package br.com.desafio.checkout.core.domain;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Únicos dados de cartão que chegam ao core. Por construção, não existe campo para o número
 * completo (PAN) nem para o CVV (PCI-DSS / LGPD).
 */
public record CardSnapshot(String holderName, String lastDigits) {

  private static final Pattern LAST_DIGITS = Pattern.compile("\\d{4}");

  public CardSnapshot {
    Objects.requireNonNull(holderName, "holderName");
    Objects.requireNonNull(lastDigits, "lastDigits");
  }

  /** Titular preenchido e exatamente 4 dígitos finais. */
  public boolean isValid() {
    return !holderName.isBlank() && LAST_DIGITS.matcher(lastDigits).matches();
  }
}
