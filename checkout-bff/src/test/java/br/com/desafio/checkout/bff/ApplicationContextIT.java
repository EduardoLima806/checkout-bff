package br.com.desafio.checkout.bff;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.desafio.checkout.core.port.in.ExpireStuckPaymentUseCase;
import br.com.desafio.checkout.core.port.in.ProcessPaymentUseCase;
import br.com.desafio.checkout.core.port.out.CartRepository;
import br.com.desafio.checkout.core.port.out.PaymentAttemptRepository;
import br.com.desafio.checkout.core.port.out.PaymentEventPublisher;
import br.com.desafio.checkout.core.port.out.PaymentGateway;
import br.com.desafio.checkout.core.port.out.PaymentMethodCatalog;
import br.com.desafio.checkout.core.port.out.ProductCatalog;
import com.rabbitmq.client.Channel;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Teste de fumaça da tarefa 1.0: prova que a matriz Boot 4.1 + Java 21 + Jackson 3 + Modulith +
 * springdoc + Testcontainers sobe com PostgreSQL, RabbitMQ e Redis reais.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ApplicationContextIT {

  @Autowired ApplicationContext context;

  @Test
  void contextLoadsWithRealInfrastructure() throws Exception {
    assertThat(context.getBean(DataSource.class).getConnection().isValid(2)).isTrue();
    Boolean rabbitChannelOpen = context.getBean(RabbitTemplate.class).execute(Channel::isOpen);
    assertThat(rabbitChannelOpen).isTrue();
    try (var redis = context.getBean(RedisConnectionFactory.class).getConnection()) {
      assertThat(redis.ping()).isEqualTo("PONG");
    }
  }

  @Test
  void runtimeModulesAreLoadedThroughAutoConfiguration() {
    assertThat(
            context.containsBean(
                "br.com.desafio.checkout.integration.config.IntegrationAutoConfiguration"))
        .isTrue();
    assertThat(context.getBeansOfType(ProductCatalog.class)).hasSize(1);
    assertThat(context.getBeansOfType(PaymentMethodCatalog.class)).hasSize(1);
    assertThat(context.getBeansOfType(CartRepository.class)).hasSize(1);
    assertThat(context.getBeansOfType(PaymentAttemptRepository.class)).hasSize(1);
    assertThat(context.getBeansOfType(PaymentEventPublisher.class)).hasSize(1);
    assertThat(context.getBeansOfType(PaymentGateway.class)).hasSize(1);
    // Sem @Lazy: os casos de uso assíncronos resolvem no startup.
    assertThat(context.getBean(ProcessPaymentUseCase.class)).isNotNull();
    assertThat(context.getBean(ExpireStuckPaymentUseCase.class)).isNotNull();
  }

  @Test
  void flywayOwnsTheSchemaAndHibernateOnlyValidatesIt() {
    assertThat(context.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto"))
        .isEqualTo("validate");
    // V1 schema do checkout, V2 registry do Modulith (outbox), V3 índice da varredura.
    assertThat(
            new JdbcTemplate(context.getBean(DataSource.class))
                .queryForList(
                    "select version from flyway_schema_history where success"
                        + " order by installed_rank",
                    String.class))
        .containsExactly("1", "2", "3");
    assertThat(
            context
                .getEnvironment()
                .getProperty("spring.modulith.events.jdbc.schema-initialization.enabled"))
        .isNull();
  }
}
