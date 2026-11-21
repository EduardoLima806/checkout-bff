package br.com.desafio.checkout.integration.persistence;

import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * Persistência PostgreSQL: entidades e repositórios Spring Data deste pacote e os adapters das
 * portas {@link CartRepository} e {@link PaymentAttemptRepository}. O schema vem do Flyway ({@code
 * db/migration}); o Hibernate só valida ({@code ddl-auto=validate}).
 *
 * <p>{@code @EntityScan} e {@code @EnableJpaRepositories} são explícitos porque o pacote da
 * aplicação ({@code ..bff}) não contém este módulo.
 */
@Configuration(proxyBeanMethods = false)
@EntityScan(basePackageClasses = PersistenceConfiguration.class)
@EnableJpaRepositories(basePackageClasses = PersistenceConfiguration.class)
public class PersistenceConfiguration {

  @Bean
  JpaCartRepository cartRepository(CartEntityRepository carts) {
    return new JpaCartRepository(carts);
  }

  @Bean
  JpaPaymentAttemptRepository paymentAttemptRepository(PaymentAttemptEntityRepository attempts) {
    return new JpaPaymentAttemptRepository(attempts);
  }
}
