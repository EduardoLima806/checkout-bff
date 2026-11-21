package br.com.desafio.checkout.mocks;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(properties = "mocks.enabled=true")
@ImportAutoConfiguration(MocksAutoConfiguration.class)
class MockControllersTest {

  @Autowired MockMvc mockMvc;

  @Test
  void productsReturnsTheFixedCatalog() throws Exception {
    mockMvc
        .perform(get("/mock/products"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(3))
        .andExpect(jsonPath("$[*].slug", contains("basico", "premium", "familia")))
        .andExpect(jsonPath("$[*].name", contains("Básico", "Premium", "Família")))
        .andExpect(jsonPath("$[*].price", contains(19.90, 39.90, 59.90)))
        .andExpect(jsonPath("$[*].currency", contains("BRL", "BRL", "BRL")))
        .andExpect(jsonPath("$[0].description").isNotEmpty());
  }

  @Test
  void paymentMethodsReturnsCardsAndPix() throws Exception {
    mockMvc
        .perform(get("/mock/payment-methods"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].name", contains("Cartão de Crédito", "Cartão de Débito", "Pix")));
  }
}
