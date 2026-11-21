package br.com.desafio.checkout.core.domain;

/** Gatilho determinístico para a simulação de pagamento (ex.: recusa de Pix). */
public enum SimulationHint {
  NONE,
  DECLINE
}
