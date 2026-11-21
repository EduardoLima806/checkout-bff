package br.com.desafio.checkout.bff.checkout;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Coerência entre o meio de pagamento e o cartão:
 *
 * <ul>
 *   <li>cartão de crédito ou débito sem {@code card} → violação em {@code card} ({@code
 *       INVALID_CARD_DATA}, PRD RF-13);
 *   <li>Pix com {@code card} → violação no próprio meio ({@code INVALID_REQUEST}, PRD RF-14).
 * </ul>
 *
 * Meios desconhecidos passam: o core responde {@code PAYMENT_METHOD_NOT_ALLOWED} (RF-12).
 */
@Documented
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = CardMatchesMethodValidator.class)
public @interface CardMatchesMethod {

  String message() default "cartão incompatível com o meio de pagamento";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
