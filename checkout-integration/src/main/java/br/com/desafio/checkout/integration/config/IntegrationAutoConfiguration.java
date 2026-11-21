package br.com.desafio.checkout.integration.config;

import br.com.desafio.checkout.integration.gateway.GatewayConfiguration;
import br.com.desafio.checkout.integration.messaging.MessagingConfiguration;
import br.com.desafio.checkout.integration.observability.ObservabilityConfiguration;
import br.com.desafio.checkout.integration.persistence.PersistenceConfiguration;
import br.com.desafio.checkout.integration.scheduling.SchedulingConfiguration;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.config.EventExternalizationAutoConfiguration;

/**
 * Ponto de entrada da infraestrutura do checkout. Registra os adapters que implementam as portas do
 * {@code checkout-core}. O BFF não conhece este módulo em tempo de compilação: ele é carregado em
 * runtime via {@code AutoConfiguration.imports}.
 *
 * <p>A ordem importa porque os padrões do Boot e do Modulith são {@code @ConditionalOnMissingBean}:
 *
 * <ul>
 *   <li>antes da {@link CacheAutoConfiguration}: o {@code RedisCacheManager} próprio (TTL e
 *       serialização dos catálogos) prevalece;
 *   <li>antes da {@link DataJpaRepositoriesAutoConfiguration}: os repositórios Spring Data vêm do
 *       {@link PersistenceConfiguration} (o pacote da aplicação não contém este módulo);
 *   <li>antes da {@link RabbitAutoConfiguration}: o {@code RabbitMessagingTemplate} com publisher
 *       confirms do {@link MessagingConfiguration} substitui o do Boot;
 *   <li>antes da {@link EventExternalizationAutoConfiguration}: a seleção de eventos externalizados
 *       do {@link MessagingConfiguration} substitui a padrão, que só olha o pacote da aplicação.
 * </ul>
 */
@AutoConfiguration(
    after = {
      RestClientAutoConfiguration.class,
      DataRedisAutoConfiguration.class,
      HibernateJpaAutoConfiguration.class
    },
    before = {
      CacheAutoConfiguration.class,
      DataJpaRepositoriesAutoConfiguration.class,
      RabbitAutoConfiguration.class,
      EventExternalizationAutoConfiguration.class
    })
@Import({
  CatalogClientsConfiguration.class,
  CatalogCacheConfiguration.class,
  PersistenceConfiguration.class,
  MessagingConfiguration.class,
  GatewayConfiguration.class,
  SchedulingConfiguration.class,
  ObservabilityConfiguration.class
})
public class IntegrationAutoConfiguration {}
