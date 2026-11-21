package br.com.desafio.checkout.core.port.out;

import br.com.desafio.checkout.core.domain.PaymentMethod;
import java.util.List;

/**
 * Serviço externo de meios de pagamento.
 *
 * @throws br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException quando o serviço
 *     estiver indisponível
 */
public interface PaymentMethodCatalog {

  List<PaymentMethod> findAvailable();
}
