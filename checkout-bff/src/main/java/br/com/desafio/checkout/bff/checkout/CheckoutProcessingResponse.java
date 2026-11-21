package br.com.desafio.checkout.bff.checkout;

import java.util.UUID;

/**
 * Pagamento ainda em andamento: corpo do {@code 202} do checkout (PRD RF-18) e do {@code 200} do
 * polling enquanto não há resultado (RF-28). O resultado é consultado em {@code GET
 * /operations/checkout/{cartId}}.
 *
 * @param status sempre {@code "PROCESSANDO"}
 */
public record CheckoutProcessingResponse(UUID cartId, String status)
    implements CheckoutStatusResponse {}
