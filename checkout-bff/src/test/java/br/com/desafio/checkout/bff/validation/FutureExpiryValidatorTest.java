package br.com.desafio.checkout.bff.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class FutureExpiryValidatorTest {

  private static final Clock NOV_2026 =
      Clock.fixed(Instant.parse("2026-11-20T12:00:00Z"), ZoneOffset.UTC);

  private final FutureExpiryValidator validator = new FutureExpiryValidator(NOV_2026);

  @ParameterizedTest
  @ValueSource(strings = {"11/26", "12/26", "01/27", "12/28", "12/99"})
  void currentOrFutureMonthIsValid(String expiry) {
    assertThat(validator.isValid(expiry, null)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"10/26", "01/26", "12/25", "11/00"})
  void pastMonthIsExpired(String expiry) {
    assertThat(validator.isValid(expiry, null)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"", " ", "00/27", "13/27", "1/27", "01/2027", "01-27", "0127", "ab/cd", " 12/28"})
  void malformedExpiryIsInvalid(String expiry) {
    assertThat(validator.isValid(expiry, null)).isFalse();
  }

  @Test
  void cardIsValidUntilTheLastInstantOfItsMonth() {
    Clock lastSecond = Clock.fixed(Instant.parse("2026-11-30T23:59:59Z"), ZoneOffset.UTC);
    Clock nextMonth = Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC);

    assertThat(new FutureExpiryValidator(lastSecond).isValid("11/26", null)).isTrue();
    assertThat(new FutureExpiryValidator(nextMonth).isValid("11/26", null)).isFalse();
  }

  @Test
  void nullIsLeftToNotBlank() {
    assertThat(validator.isValid(null, null)).isTrue();
  }

  @Test
  void requiresAClock() {
    assertThatNullPointerException().isThrownBy(() -> new FutureExpiryValidator(null));
  }
}
