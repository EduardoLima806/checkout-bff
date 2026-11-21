package br.com.desafio.checkout.mocks;

import org.springframework.boot.SpringBootConfiguration;

/**
 * Configuração raiz dos testes de fatia. Sem component scan: os controllers entram somente pela
 * {@link MocksAutoConfiguration}, como acontece no BFF.
 */
@SpringBootConfiguration
class MocksTestApplication {}
