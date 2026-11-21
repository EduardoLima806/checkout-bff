package br.com.desafio.checkout.bff.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Número de cartão (PAN): de 12 a 19 dígitos, sem espaços nem separadores, e — quando {@code
 * checkout.card.luhn-check-enabled=true} (padrão) — válido no algoritmo de Luhn (PRD RF-15).
 *
 * <p>Equivale ao {@code @CreditCardNumber} do Hibernate Validator, com o Luhn ligado ou desligado
 * por configuração (ver {@link CardNumberValidator}). {@code null} é válido: a obrigatoriedade fica
 * com {@code @NotBlank}.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = CardNumberValidator.class)
public @interface CardNumber {

  String message() default "número de cartão inválido";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
