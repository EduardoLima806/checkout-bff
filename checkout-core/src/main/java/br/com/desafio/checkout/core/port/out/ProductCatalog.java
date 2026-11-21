package br.com.desafio.checkout.core.port.out;

import br.com.desafio.checkout.core.domain.Product;
import java.util.List;

/**
 * Serviço externo de produtos. O catálogo é pequeno e cacheado inteiro.
 *
 * @throws br.com.desafio.checkout.core.domain.ExternalServiceUnavailableException quando o serviço
 *     estiver indisponível
 */
public interface ProductCatalog {

  List<Product> findAll();
}
