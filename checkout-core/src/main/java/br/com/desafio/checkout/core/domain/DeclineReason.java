package br.com.desafio.checkout.core.domain;

/** Motivo de recusa de uma tentativa de pagamento. */
public enum DeclineReason {
  CARD_DECLINED,
  PIX_DECLINED,
  TIMEOUT
}
