package br.com.desafio.checkout.bff.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Fronteiras da arquitetura hexagonal (techspec → Unit Tests → ArchUnit). Analisa todos os módulos
 * presentes no classpath de teste do BFF (core, integration, mocks e o próprio BFF).
 */
@AnalyzeClasses(
    packages = "br.com.desafio.checkout",
    importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

  private static final String CORE = "br.com.desafio.checkout.core..";
  private static final String INTEGRATION = "br.com.desafio.checkout.integration..";
  private static final String BFF = "br.com.desafio.checkout.bff..";
  private static final String PERSISTENCE = "br.com.desafio.checkout.integration.persistence..";

  @ArchTest
  static final ArchRule coreDoesNotDependOnSpring =
      noClasses()
          .that()
          .resideInAPackage(CORE)
          .should()
          .dependOnClassesThat()
          .resideInAPackage("org.springframework..")
          .because("o checkout-core é Java puro; frameworks ficam nos adapters")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule coreDoesNotDependOnOuterModules =
      noClasses()
          .that()
          .resideInAPackage(CORE)
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(BFF, INTEGRATION, "br.com.desafio.checkout.mocks..")
          .because("as dependências apontam sempre para dentro (hexagonal)")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule bffDoesNotDependOnIntegration =
      noClasses()
          .that()
          .resideInAPackage(BFF)
          .should()
          .dependOnClassesThat()
          .resideInAPackage(INTEGRATION)
          .because("o BFF conversa apenas com as portas do core; a infraestrutura entra em runtime")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule controllersOnlyUseInboundPorts =
      noClasses()
          .that()
          .areAnnotatedWith("org.springframework.web.bind.annotation.RestController")
          .should()
          .dependOnClassesThat()
          .resideInAnyPackage(
              "br.com.desafio.checkout.core.port.out..",
              "br.com.desafio.checkout.core.application..")
          .because("controllers acessam somente portas de entrada (casos de uso)")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule jpaEntitiesLiveOnlyInThePersistenceAdapter =
      noClasses()
          .that()
          .resideOutsideOfPackage(PERSISTENCE)
          .should()
          .dependOnClassesThat()
          .areAnnotatedWith("jakarta.persistence.Entity")
          .orShould()
          .dependOnClassesThat()
          .areAnnotatedWith("jakarta.persistence.Embeddable")
          .because("entidades JPA são detalhe do adapter e nunca vazam para o core ou o BFF")
          .allowEmptyShould(true);

  @ArchTest
  static final ArchRule jpaEntitiesAreDeclaredInThePersistenceAdapter =
      classes()
          .that()
          .areAnnotatedWith("jakarta.persistence.Entity")
          .should()
          .resideInAPackage(PERSISTENCE)
          .because("o mapeamento objeto-relacional fica restrito ao checkout-integration")
          .allowEmptyShould(true);
}
