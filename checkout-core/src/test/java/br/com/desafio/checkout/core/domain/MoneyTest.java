package br.com.desafio.checkout.core.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.math.BigDecimal;
import java.util.Currency;
import org.junit.jupiter.api.Test;

class MoneyTest {

  private static final Currency BRL = Currency.getInstance("BRL");

  @Test
  void normalizesToScaleTwo() {
    Money money = new Money(new BigDecimal("39.9"), BRL);

    assertThat(money.amount()).isEqualByComparingTo("39.90");
    assertThat(money.amount().scale()).isEqualTo(2);
    assertThat(money).isEqualTo(Money.of("39.90", "BRL"));
    assertThat(money.currencyCode()).isEqualTo("BRL");
  }

  @Test
  void sumsKeepingScaleAndCurrency() {
    Money total = Money.of("19.90", "BRL").plus(Money.of("39.90", "BRL"));

    assertThat(total).isEqualTo(Money.of("59.80", "BRL"));
    assertThat(total.amount().scale()).isEqualTo(2);
  }

  @Test
  void zeroIsNeutralForSum() {
    assertThat(Money.zero(BRL).plus(Money.of("59.90", "BRL"))).isEqualTo(Money.of("59.90", "BRL"));
  }

  @Test
  void rejectsMoreThanTwoDecimalPlaces() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> Money.of("19.999", "BRL"))
        .withCauseInstanceOf(ArithmeticException.class);
  }

  @Test
  void rejectsNegativeAmount() {
    assertThatIllegalArgumentException().isThrownBy(() -> Money.of("-1.00", "BRL"));
  }

  @Test
  void rejectsSumOfDifferentCurrencies() {
    assertThatIllegalArgumentException()
        .isThrownBy(() -> Money.of("1.00", "BRL").plus(Money.of("1.00", "USD")));
  }

  @Test
  void rejectsNulls() {
    assertThatNullPointerException().isThrownBy(() -> new Money(null, BRL));
    assertThatNullPointerException().isThrownBy(() -> new Money(BigDecimal.ONE, null));
    assertThatNullPointerException().isThrownBy(() -> Money.zero(BRL).plus(null));
  }
}
