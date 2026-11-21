package br.com.desafio.checkout.mocks;

import java.math.BigDecimal;
import java.util.List;

/** Catálogo fixo dos serviços simulados (PRD RF-02 e RF-03). */
final class MockCatalog {

  private static final String BRL = "BRL";

  static final List<MockProductResponse> PRODUCTS =
      List.of(
          new MockProductResponse(
              "basico",
              "Básico",
              "Acesso ao conteúdo essencial em 1 tela, com qualidade HD.",
              new BigDecimal("19.90"),
              BRL),
          new MockProductResponse(
              "premium",
              "Premium",
              "Todo o catálogo em até 2 telas simultâneas, com qualidade Full HD e sem anúncios.",
              new BigDecimal("39.90"),
              BRL),
          new MockProductResponse(
              "familia",
              "Família",
              "Todo o catálogo em até 4 telas simultâneas, com qualidade 4K e perfis infantis.",
              new BigDecimal("59.90"),
              BRL));

  static final List<MockPaymentMethodResponse> PAYMENT_METHODS =
      List.of(
          new MockPaymentMethodResponse("Cartão de Crédito"),
          new MockPaymentMethodResponse("Cartão de Débito"),
          new MockPaymentMethodResponse("Pix"));

  private MockCatalog() {}
}
