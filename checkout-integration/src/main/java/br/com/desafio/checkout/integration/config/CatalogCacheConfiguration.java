package br.com.desafio.checkout.integration.config;

import br.com.desafio.checkout.core.domain.PaymentMethod;
import br.com.desafio.checkout.core.domain.Product;
import br.com.desafio.checkout.integration.cache.CacheNames;
import br.com.desafio.checkout.integration.cache.CheckoutCacheProperties;
import br.com.desafio.checkout.integration.cache.TolerantCacheErrorHandler;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cache Redis dos catálogos: TTL configurável, valores em JSON tipado (sem informação de classe no
 * payload) e {@link TolerantCacheErrorHandler} para seguir sem cache quando o Redis falhar.
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
@EnableConfigurationProperties(CheckoutCacheProperties.class)
public class CatalogCacheConfiguration implements CachingConfigurer {

  @Override
  public CacheErrorHandler errorHandler() {
    return new TolerantCacheErrorHandler();
  }

  @Bean
  RedisCacheManager cacheManager(
      RedisConnectionFactory connectionFactory, CheckoutCacheProperties properties) {
    JsonMapper mapper = JsonMapper.builder().build();
    RedisCacheConfiguration defaults =
        RedisCacheConfiguration.defaultCacheConfig()
            .entryTtl(properties.ttl())
            .disableCachingNullValues();
    // Escritas síncronas: no Spring Data Redis 4 o padrão é put/clear assíncrono, o que esconde
    // falhas de escrita do CacheErrorHandler e deixa o "cache hit" não determinístico.
    RedisCacheWriter writer =
        RedisCacheWriter.create(connectionFactory, writerConfig -> writerConfig.immediateWrites());
    // Estatísticas ligadas: o Actuator expõe cache_gets_total{result="hit|miss"} dos dois caches,
    // criados já na inicialização (withCacheConfiguration).
    return RedisCacheManager.builder(writer)
        .cacheDefaults(defaults)
        .enableStatistics()
        .withCacheConfiguration(
            CacheNames.PRODUCTS, defaults.serializeValuesWith(listOf(mapper, Product.class)))
        .withCacheConfiguration(
            CacheNames.PAYMENT_METHODS,
            defaults.serializeValuesWith(listOf(mapper, PaymentMethod.class)))
        .build();
  }

  private static <T> SerializationPair<List<T>> listOf(JsonMapper mapper, Class<T> elementType) {
    var type = mapper.getTypeFactory().constructCollectionType(List.class, elementType);
    return SerializationPair.fromSerializer(new JacksonJsonRedisSerializer<>(mapper, type));
  }
}
