package br.com.desafio.checkout.integration.client;

/** Resposta do upstream fora do contrato esperado (campo ausente, moeda inválida etc.). */
public class InvalidUpstreamResponseException extends RuntimeException {

  public InvalidUpstreamResponseException(String message) {
    super(message);
  }

  public InvalidUpstreamResponseException(String message, Throwable cause) {
    super(message, cause);
  }
}
