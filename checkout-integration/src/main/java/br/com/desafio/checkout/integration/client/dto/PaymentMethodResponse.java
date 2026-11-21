package br.com.desafio.checkout.integration.client.dto;

/** Contrato do serviço de meios de pagamento (upstream). Mantido separado do domínio. */
public record PaymentMethodResponse(String name) {}
