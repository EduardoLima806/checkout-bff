package br.com.desafio.checkout.bff.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import br.com.desafio.checkout.core.domain.CartId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.MessageSource;
import org.springframework.context.NoSuchMessageException;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.json.JsonMapper;

class ErrorResponseFactoryTest {

  private static final CartId CART_ID = CartId.of("3f2c8a3e-6d1b-4c4e-9b8f-1a2b3c4d5e6f");

  private final ErrorResponseFactory factory = new ErrorResponseFactory(bundle());

  @Test
  void paymentDeclinedMatchesTheChallengeExample() {
    ErrorResponse response = factory.create(FrontendErrorCatalog.PAYMENT_DECLINED, CART_ID);

    assertThat(response)
        .isEqualTo(
            new ErrorResponse(
                DisplayType.BLOCK,
                "PAYMENT_DECLINED",
                CART_ID.toString(),
                new FrontendError(
                    "P-1001",
                    "Pagamento não aprovado",
                    "Não foi possível concluir o pagamento. Tente novamente ou escolha outro meio.",
                    new ErrorButton("Tentar novamente", "RETRY"),
                    new ErrorButton("Trocar meio de pagamento", "/checkout/pagamento"))));
  }

  @ParameterizedTest
  @EnumSource(FrontendErrorCatalog.class)
  void everyEntryBuildsAValidResponse(FrontendErrorCatalog entry) {
    ErrorResponse response = factory.create(entry, null);

    assertThat(response.displayType()).isEqualTo(entry.displayType());
    assertThat(response.errorCode()).isEqualTo(entry.name());
    assertThat(response.cartId()).isNull();
    assertThat(response.frontendError().code()).isEqualTo(entry.code());
    assertThat(response.frontendError().title()).isNotBlank();
    assertThat(response.frontendError().description()).isNotBlank();
    assertThat(response.frontendError().primaryButton()).isNotNull();
    assertThat(response.frontendError().secondaryButton() != null)
        .isEqualTo(entry.hasSecondaryButton());
  }

  @Test
  void responseEntityUsesTheCatalogStatus() {
    ResponseEntity<ErrorResponse> entity =
        factory.toResponseEntity(FrontendErrorCatalog.CART_EXPIRED, CART_ID);

    assertThat(entity.getStatusCode()).isEqualTo(HttpStatus.GONE);
    assertThat(entity.getBody()).isNotNull();
    assertThat(entity.getBody().cartId()).isEqualTo(CART_ID.toString());
  }

  @Test
  void nullFieldsAreOmittedFromJson() {
    String json =
        JsonMapper.builder()
            .build()
            .writeValueAsString(factory.create(FrontendErrorCatalog.CART_NOT_FOUND, null));

    assertThat(json).doesNotContain("cartId", "secondaryButton", "null");
    ErrorResponseSchema.assertValid(json);
  }

  @Test
  void missingMessageFailsInsteadOfLeakingTheKey() {
    MessageSource empty = mock(MessageSource.class);
    when(empty.getMessage(anyString(), any(), eq(ErrorResponseFactory.LOCALE)))
        .thenThrow(new NoSuchMessageException("error.X.title", ErrorResponseFactory.LOCALE));

    assertThatThrownBy(
            () -> new ErrorResponseFactory(empty).create(FrontendErrorCatalog.CART_NOT_FOUND, null))
        .isInstanceOf(NoSuchMessageException.class);
  }

  /** Mesma configuração do {@code spring.messages} do application.yml. */
  static MessageSource bundle() {
    ResourceBundleMessageSource source = new ResourceBundleMessageSource();
    source.setBasename("messages");
    source.setDefaultEncoding("UTF-8");
    source.setFallbackToSystemLocale(false);
    return source;
  }
}
