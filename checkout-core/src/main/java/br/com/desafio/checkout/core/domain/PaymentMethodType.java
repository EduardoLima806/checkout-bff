package br.com.desafio.checkout.core.domain;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;

/** Tipos de meio de pagamento que o checkout sabe processar. */
public enum PaymentMethodType {
  CREDIT_CARD("cartao de credito", true),
  DEBIT_CARD("cartao de debito", true),
  PIX("pix", false);

  private final String normalizedName;
  private final boolean requiresCard;

  PaymentMethodType(String normalizedName, boolean requiresCard) {
    this.normalizedName = normalizedName;
    this.requiresCard = requiresCard;
  }

  public boolean requiresCard() {
    return requiresCard;
  }

  /**
   * Resolve o tipo pelo nome exibido (ex.: "Cartão de Crédito"), ignorando acentos, caixa e espaços
   * nas pontas.
   */
  public static Optional<PaymentMethodType> fromName(String name) {
    if (name == null) {
      return Optional.empty();
    }
    String normalized = normalize(name);
    for (PaymentMethodType type : values()) {
      if (type.normalizedName.equals(normalized)) {
        return Optional.of(type);
      }
    }
    return Optional.empty();
  }

  private static String normalize(String name) {
    return Normalizer.normalize(name.strip(), Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "")
        .toLowerCase(Locale.ROOT);
  }
}
