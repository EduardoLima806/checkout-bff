package br.com.desafio.checkout.integration.client.dto;

import java.math.BigDecimal;

/** Contrato do serviço de produtos (upstream). Mantido separado do domínio. */
public record ProductResponse(
    String slug, String name, String description, BigDecimal price, String currency) {}
