package br.com.desafio.checkout.integration.client;

import br.com.desafio.checkout.integration.client.dto.PaymentMethodResponse;
import java.util.List;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/**
 * Cliente HTTP declarativo do serviço de meios de pagamento (URL base em {@code
 * clients.payment-methods}).
 */
@HttpExchange(accept = "application/json")
public interface PaymentMethodsHttpClient {

  @GetExchange("/payment-methods")
  List<PaymentMethodResponse> listPaymentMethods();
}
