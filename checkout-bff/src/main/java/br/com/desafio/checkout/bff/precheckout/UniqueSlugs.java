package br.com.desafio.checkout.bff.precheckout;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Cada plano entra no carrinho uma única vez: a lista de produtos não pode repetir slug (PRD
 * RF-07). Itens nulos são ignorados aqui e reprovados pelo {@code @NotNull} do elemento.
 */
@Documented
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = UniqueSlugsValidator.class)
public @interface UniqueSlugs {

  String message() default "a lista de produtos não pode repetir slug";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
