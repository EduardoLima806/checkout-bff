package br.com.desafio.checkout.bff;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Substitui o {@code Clock} da aplicação por um {@link MutableClock} (casos de uso e validadores o
 * recebem por injeção). Reutilize com {@code @Import(MutableClockConfiguration.class)} e chame
 * {@link MutableClock#reset()} depois de cada teste.
 */
@TestConfiguration(proxyBeanMethods = false)
public class MutableClockConfiguration {

  @Bean
  @Primary
  MutableClock mutableClock() {
    return new MutableClock();
  }
}
