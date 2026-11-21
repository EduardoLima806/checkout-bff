package br.com.desafio.checkout.integration.client;

import br.com.desafio.checkout.integration.client.dto.ProductResponse;
import java.util.List;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

/** Cliente HTTP declarativo do serviço de produtos (URL base em {@code clients.products}). */
@HttpExchange(accept = "application/json")
public interface ProductsHttpClient {

  @GetExchange("/products")
  List<ProductResponse> listProducts();
}
