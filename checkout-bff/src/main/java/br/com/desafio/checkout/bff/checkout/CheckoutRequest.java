package br.com.desafio.checkout.bff.checkout;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Corpo do {@code POST /operations/checkout} (contrato do desafio). Um {@code cartId} que não é
 * UUID torna o corpo ilegível e resulta em {@code INVALID_REQUEST}.
 */
public record CheckoutRequest(
    @NotNull UUID cartId, @NotNull @Valid PaymentMethodRequest paymentMethod) {}
