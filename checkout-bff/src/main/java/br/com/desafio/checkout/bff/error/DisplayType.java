package br.com.desafio.checkout.bff.error;

/** Como o frontend exibe o erro (PRD RF-35). */
public enum DisplayType {
  /** Erro de tela, com ações: substitui o conteúdo atual. */
  BLOCK,
  /** Aviso que não encerra o fluxo: exibido sobre a tela atual. */
  INTERVENTION
}
