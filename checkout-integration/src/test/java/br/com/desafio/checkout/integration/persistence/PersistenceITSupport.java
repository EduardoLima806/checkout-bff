package br.com.desafio.checkout.integration.persistence;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase.Replace;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Base dos ITs de persistência: PostgreSQL real com o schema do Flyway e {@code ddl-auto=validate}.
 * Os testes não rodam dentro da transação de teste ({@code NOT_SUPPORTED}): cada passo faz commit
 * de verdade, como em produção, para exercitar locks e o índice único entre transações. As tabelas
 * são esvaziadas antes de cada teste.
 */
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = Replace.NONE)
@Import(PostgresTestcontainer.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
abstract class PersistenceITSupport {

  @Autowired DataSource dataSource;
  @Autowired PlatformTransactionManager transactionManager;
  @Autowired JpaCartRepository cartRepository;
  @Autowired JpaPaymentAttemptRepository attemptRepository;

  JdbcTemplate jdbc;
  TransactionTemplate tx;

  @BeforeEach
  void cleanDatabase() {
    jdbc = new JdbcTemplate(dataSource);
    tx = new TransactionTemplate(transactionManager);
    jdbc.execute("TRUNCATE cart, cart_item, cart_payment_method, payment_attempt");
  }

  static void await(CountDownLatch latch) {
    try {
      if (!latch.await(10, TimeUnit.SECONDS)) {
        throw new IllegalStateException("latch não liberado a tempo");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("interrompido aguardando latch", e);
    }
  }
}
