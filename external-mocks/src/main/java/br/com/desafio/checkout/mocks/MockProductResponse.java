package br.com.desafio.checkout.mocks;

import java.math.BigDecimal;

/** Plano como o serviço de produtos simulado o expõe. */
public record MockProductResponse(
    String slug, String name, String description, BigDecimal price, String currency) {}
