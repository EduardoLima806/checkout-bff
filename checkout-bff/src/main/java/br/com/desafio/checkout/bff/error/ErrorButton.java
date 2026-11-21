package br.com.desafio.checkout.bff.error;

import java.util.Objects;

/**
 * Botão da tela de erro. {@code url} é uma rota do frontend (ex.: {@code /checkout/pagamento}) ou
 * uma ação: {@code RETRY} (repete a última ação) ou {@code DISMISS} (fecha o aviso e mantém a
 * tela).
 */
public record ErrorButton(String label, String url) {

  public ErrorButton {
    Objects.requireNonNull(label, "label");
    Objects.requireNonNull(url, "url");
  }
}
