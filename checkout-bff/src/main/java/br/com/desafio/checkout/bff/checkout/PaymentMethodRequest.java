package br.com.desafio.checkout.bff.checkout;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Meio de pagamento escolhido. O nome é validado contra os meios do carrinho pelo core ({@code
 * PAYMENT_METHOD_NOT_ALLOWED}, PRD RF-12); aqui só se confere a coerência entre o meio e o cartão
 * ({@link CardMatchesMethod}).
 *
 * @param name nome exibido no pré-checkout (ex.: {@code "Cartão de Crédito"})
 * @param card obrigatório para cartão de crédito e débito; proibido para Pix
 */
@CardMatchesMethod
public record PaymentMethodRequest(
    @NotBlank @Size(max = 64) String name, @Valid CardRequest card) {}
