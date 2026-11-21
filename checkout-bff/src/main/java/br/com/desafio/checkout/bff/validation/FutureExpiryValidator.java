package br.com.desafio.checkout.bff.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.Clock;
import java.time.YearMonth;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Valida {@link FutureExpiry} contra o {@link Clock} da aplicação (UTC), injetado pelo {@code
 * SpringConstraintValidatorFactory}.
 */
public class FutureExpiryValidator implements ConstraintValidator<FutureExpiry, String> {

  private static final Pattern MM_YY = Pattern.compile("(0[1-9]|1[0-2])/(\\d{2})");
  private static final int CENTURY = 2000;

  private final Clock clock;

  public FutureExpiryValidator(Clock clock) {
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  @Override
  public boolean isValid(String expiry, ConstraintValidatorContext context) {
    if (expiry == null) {
      return true;
    }
    Matcher matcher = MM_YY.matcher(expiry);
    if (!matcher.matches()) {
      return false;
    }
    YearMonth cardExpiry =
        YearMonth.of(
            CENTURY + Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(1)));
    return !cardExpiry.isBefore(YearMonth.now(clock));
  }
}
