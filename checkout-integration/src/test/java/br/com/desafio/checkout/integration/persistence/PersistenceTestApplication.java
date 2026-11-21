package br.com.desafio.checkout.integration.persistence;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.context.annotation.Import;

/**
 * Fatia dos testes de persistência: só JPA + Flyway (via {@code @DataJpaTest}) e os adapters. Fica
 * neste pacote para ser encontrada antes da configuração dos testes de catálogo.
 */
@SpringBootConfiguration
@Import(PersistenceConfiguration.class)
class PersistenceTestApplication {}
