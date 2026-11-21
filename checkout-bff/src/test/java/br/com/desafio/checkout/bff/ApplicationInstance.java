package br.com.desafio.checkout.bff;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.springframework.test.util.TestSocketUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.rabbitmq.RabbitMQContainer;

/**
 * Sobe uma instância extra e completa da aplicação, fora do contexto do teste, apontando para os
 * mesmos containers. Serve para simular um processo que cai e outro que sobe (restart) sobre o
 * mesmo banco e o mesmo broker.
 *
 * <p>Duas precauções por ser um segundo {@code SpringApplication} na mesma JVM:
 *
 * <ul>
 *   <li>as classes {@link TestConfiguration} do diretório de testes ficam fora do component scan
 *       (sem o filtro de teste do Boot, elas subiriam outros containers);
 *   <li>a instância não mexe no logging: ao fechar, ela não pode desligar o Logback do contexto do
 *       teste.
 * </ul>
 */
public final class ApplicationInstance implements AutoCloseable {

  private final ConfigurableApplicationContext context;
  private final int port;

  private ApplicationInstance(ConfigurableApplicationContext context, int port) {
    this.context = context;
    this.port = port;
  }

  /**
   * @param rabbitPort porta AMQP; uma porta sem broker simula o RabbitMQ fora do ar
   * @param extraProperties propriedades adicionais ({@code chave=valor})
   */
  public static ApplicationInstance start(
      PostgreSQLContainer postgres,
      RabbitMQContainer rabbit,
      int rabbitPort,
      GenericContainer<?> redis,
      String... extraProperties) {
    int port = TestSocketUtils.findAvailableTcpPort();
    Map<String, Object> properties = new HashMap<>();
    properties.put("server.port", port);
    properties.put("spring.main.banner-mode", "off");
    properties.put("mocks.enabled", true);
    properties.put("checkout.payment.sweeper.enabled", false);
    properties.put("checkout.payment.outbox.enabled", false);
    properties.put("spring.datasource.url", postgres.getJdbcUrl());
    properties.put("spring.datasource.username", postgres.getUsername());
    properties.put("spring.datasource.password", postgres.getPassword());
    properties.put("spring.rabbitmq.host", rabbit.getHost());
    properties.put("spring.rabbitmq.port", rabbitPort);
    properties.put("spring.rabbitmq.username", rabbit.getAdminUsername());
    properties.put("spring.rabbitmq.password", rabbit.getAdminPassword());
    properties.put("spring.data.redis.host", redis.getHost());
    properties.put("spring.data.redis.port", redis.getMappedPort(6379));
    for (String property : extraProperties) {
      String[] keyValue = property.split("=", 2);
      properties.put(keyValue[0], keyValue[1]);
    }

    String previousLogging = System.getProperty(LoggingSystem.SYSTEM_PROPERTY);
    System.setProperty(LoggingSystem.SYSTEM_PROPERTY, LoggingSystem.NONE);
    try {
      ConfigurableApplicationContext context =
          new SpringApplicationBuilder(CheckoutBffApplication.class)
              .profiles("test")
              .properties(properties)
              .initializers(applicationContext ->
                  applicationContext
                      .getBeanFactory()
                      .registerSingleton(
                          "excludeTestConfigurations", new ExcludeTestConfigurations()))
              .run();
      return new ApplicationInstance(context, port);
    } finally {
      if (previousLogging == null) {
        System.clearProperty(LoggingSystem.SYSTEM_PROPERTY);
      } else {
        System.setProperty(LoggingSystem.SYSTEM_PROPERTY, previousLogging);
      }
    }
  }

  public int port() {
    return port;
  }

  @Override
  public void close() {
    context.close();
  }

  /**
   * Tira do component scan as {@code @TestConfiguration} (o Boot faz isso só em contextos de
   * teste).
   */
  private static final class ExcludeTestConfigurations extends TypeExcludeFilter {

    @Override
    public boolean match(MetadataReader reader, MetadataReaderFactory factory) throws IOException {
      return reader.getAnnotationMetadata().isAnnotated(TestConfiguration.class.getName());
    }

    @Override
    public boolean equals(Object other) {
      return other instanceof ExcludeTestConfigurations;
    }

    @Override
    public int hashCode() {
      return ExcludeTestConfigurations.class.hashCode();
    }
  }
}
