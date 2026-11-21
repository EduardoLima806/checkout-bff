package br.com.desafio.checkout.core.port.out;

import br.com.desafio.checkout.core.domain.PaymentOutcome;

/** Gateway de cobrança (simulado neste projeto). */
public interface PaymentGateway {

  PaymentOutcome charge(PaymentCharge charge);
}
