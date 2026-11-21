package br.com.desafio.checkout.integration;

import br.com.desafio.checkout.integration.config.CatalogCacheConfiguration;
import br.com.desafio.checkout.integration.config.CatalogClientsConfiguration;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.context.annotation.Import;

/**
 * Fatia dos testes de integração dos catálogos: só clientes HTTP, resiliência e cache Redis, sem
 * banco nem mensageria.
 */
@SpringBootConfiguration
@ImportAutoConfiguration({
  JacksonAutoConfiguration.class,
  HttpMessageConvertersAutoConfiguration.class,
  RestClientAutoConfiguration.class,
  DataRedisAutoConfiguration.class
})
@Import({CatalogClientsConfiguration.class, CatalogCacheConfiguration.class})
public class CatalogIntegrationTestApplication {}
