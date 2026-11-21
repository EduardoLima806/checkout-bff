package br.com.desafio.checkout.core.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Objects;

/**
 * Valor monetário com {@link BigDecimal} em escala 2. Valores com mais de duas casas decimais ou
 * negativos são rejeitados: o domínio nunca arredonda silenciosamente.
 */
public record Money(BigDecimal amount, Currency currency) {

  public static final int SCALE = 2;

  public Money {
    Objects.requireNonNull(amount, "amount");
    Objects.requireNonNull(currency, "currency");
    if (amount.signum() < 0) {
      throw new IllegalArgumentException("valor monetário não pode ser negativo: " + amount);
    }
    try {
      amount = amount.setScale(SCALE, RoundingMode.UNNECESSARY);
    } catch (ArithmeticException e) {
      throw new IllegalArgumentException("valor monetário com mais de 2 casas: " + amount, e);
    }
  }

  public static Money of(String amount, String currencyCode) {
    return new Money(new BigDecimal(amount), Currency.getInstance(currencyCode));
  }

  public static Money zero(Currency currency) {
    return new Money(BigDecimal.ZERO, currency);
  }

  public Money plus(Money other) {
    Objects.requireNonNull(other, "other");
    if (!currency.equals(other.currency)) {
      throw new IllegalArgumentException("moedas diferentes: " + currency + " e " + other.currency);
    }
    return new Money(amount.add(other.amount), currency);
  }

  public String currencyCode() {
    return currency.getCurrencyCode();
  }
}
