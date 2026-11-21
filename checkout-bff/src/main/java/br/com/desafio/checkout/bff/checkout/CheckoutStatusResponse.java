package br.com.desafio.checkout.bff.checkout;

/**
 * Corpo de sucesso ({@code 200}) do {@code GET /operations/checkout/{cartId}}: pagamento em
 * andamento ou aprovado. A recusa e os demais erros saem no contrato {@code frontendError}.
 */
public sealed interface CheckoutStatusResponse
    permits CheckoutProcessingResponse, CheckoutSuccessResponse {}
