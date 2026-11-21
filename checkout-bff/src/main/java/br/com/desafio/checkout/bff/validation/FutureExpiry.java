package br.com.desafio.checkout.bff.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Validade do cartão no formato {@code MM/AA}, não vencida (PRD RF-15). O cartão vale até o último
 * dia do mês indicado: o mês corrente é aceito. {@code AA} é lido como {@code 20AA}. {@code null} é
 * válido: a obrigatoriedade fica com {@code @NotBlank}.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = FutureExpiryValidator.class)
public @interface FutureExpiry {

  String message() default "validade do cartão inválida ou vencida";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
