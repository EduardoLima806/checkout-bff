package br.com.desafio.checkout.core.domain;

/** Estados de uma tentativa de pagamento (valores do contrato com o frontend). */
public enum PaymentStatus {
  PROCESSANDO,
  APROVADO,
  RECUSADO;

  public boolean isFinal() {
    return this != PROCESSANDO;
  }
}
