package br.com.desafio.checkout.bff.checkout;

import br.com.desafio.checkout.core.domain.PaymentMethodType;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Optional;

/**
 * Valida {@link CardMatchesMethod}. O caminho da violação decide o código de erro no {@code
 * GlobalExceptionHandler}: em {@code paymentMethod.card} vira {@code INVALID_CARD_DATA}; em {@code
 * paymentMethod} vira {@code INVALID_REQUEST}.
 */
public class CardMatchesMethodValidator
    implements ConstraintValidator<CardMatchesMethod, PaymentMethodRequest> {

  static final String CARD_REQUIRED = "cartão obrigatório para este meio de pagamento";
  static final String CARD_NOT_ALLOWED = "Pix não aceita dados de cartão";

  @Override
  public boolean isValid(PaymentMethodRequest method, ConstraintValidatorContext context) {
    if (method == null) {
      return true;
    }
    Optional<PaymentMethodType> type = PaymentMethodType.fromName(method.name());
    if (type.isEmpty()) {
      return true;
    }
    boolean hasCard = method.card() != null;
    if (type.get().requiresCard() == hasCard) {
      return true;
    }
    context.disableDefaultConstraintViolation();
    if (hasCard) {
      context.buildConstraintViolationWithTemplate(CARD_NOT_ALLOWED).addConstraintViolation();
    } else {
      context
          .buildConstraintViolationWithTemplate(CARD_REQUIRED)
          .addPropertyNode("card")
          .addConstraintViolation();
    }
    return false;
  }
}
