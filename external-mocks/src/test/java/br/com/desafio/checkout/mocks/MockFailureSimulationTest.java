package br.com.desafio.checkout.mocks;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(properties = {"mocks.enabled=true", "mocks.failure-rate=1.0"})
@ImportAutoConfiguration(MocksAutoConfiguration.class)
class MockFailureSimulationTest {

  @Autowired MockMvc mockMvc;

  @ParameterizedTest
  @ValueSource(strings = {"/mock/products", "/mock/payment-methods"})
  void respondsServiceUnavailableWhenFailureRateIsOne(String path) throws Exception {
    mockMvc
        .perform(get(path))
        .andExpect(status().isServiceUnavailable())
        .andExpect(content().string(""));
  }
}
