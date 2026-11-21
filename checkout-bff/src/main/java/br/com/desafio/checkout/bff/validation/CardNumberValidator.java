package br.com.desafio.checkout.bff.validation;

import br.com.desafio.checkout.bff.config.CheckoutProperties;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Valida {@link CardNumber}: formato sempre; Luhn só com {@code checkout.card.luhn-check-enabled}.
 *
 * <p>Instanciado pelo {@code SpringConstraintValidatorFactory} do Bean Validation do Spring, que
 * injeta as propriedades pelo construtor. O {@code @CreditCardNumber} do Hibernate Validator não é
 * usado diretamente porque não pode ser desligado por configuração e o seu validador de Luhn fica
 * em pacote interno ({@code org.hibernate.validator.internal}).
 */
public class CardNumberValidator implements ConstraintValidator<CardNumber, String> {

  private static final Pattern DIGITS = Pattern.compile("\\d{12,19}");

  private final boolean luhnCheckEnabled;

  public CardNumberValidator(CheckoutProperties properties) {
    this.luhnCheckEnabled =
        Objects.requireNonNull(properties, "properties").card().luhnCheckEnabled();
  }

  @Override
  public boolean isValid(String number, ConstraintValidatorContext context) {
    if (number == null) {
      return true;
    }
    if (!DIGITS.matcher(number).matches()) {
      return false;
    }
    return !luhnCheckEnabled || passesLuhn(number);
  }

  /** Algoritmo de Luhn (mod 10) sobre uma sequência só de dígitos. */
  static boolean passesLuhn(String digits) {
    int sum = 0;
    boolean doubleIt = false;
    for (int i = digits.length() - 1; i >= 0; i--) {
      int digit = digits.charAt(i) - '0';
      if (doubleIt) {
        digit *= 2;
        if (digit > 9) {
          digit -= 9;
        }
      }
      sum += digit;
      doubleIt = !doubleIt;
    }
    return sum % 10 == 0;
  }
}
