package br.com.desafio.checkout.core.domain;

/** Serviço externo (produtos, meios de pagamento) indisponível após esgotar a resiliência. */
public class ExternalServiceUnavailableException extends RuntimeException {

  private final String service;

  public ExternalServiceUnavailableException(String service, Throwable cause) {
    super("serviço externo indisponível: " + service, cause);
    this.service = service;
  }

  public String service() {
    return service;
  }
}
