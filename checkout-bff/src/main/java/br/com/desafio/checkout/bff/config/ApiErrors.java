package br.com.desafio.checkout.bff.config;

import br.com.desafio.checkout.bff.error.FrontendErrorCatalog;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Erros do catálogo que um endpoint pode devolver. O {@link OpenApiConfiguration} transforma cada
 * entrada em um exemplo de {@code ErrorResponse} no OpenAPI, agrupado pelo status HTTP do catálogo
 * e com os mesmos textos em pt-BR que a API devolve (PRD RF-41).
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiErrors {

  FrontendErrorCatalog[] value();
}
