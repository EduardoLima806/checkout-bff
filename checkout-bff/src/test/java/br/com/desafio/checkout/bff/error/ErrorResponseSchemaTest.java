package br.com.desafio.checkout.bff.error;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** O schema rejeita respostas fora do contrato (garante que as asserções não passam vazias). */
class ErrorResponseSchemaTest {

  private static final String BUTTON = "{\"label\": \"Tentar novamente\", \"url\": \"RETRY\"}";

  @ParameterizedTest
  @ValueSource(
      strings = {
        // sem primaryButton
        "{\"displayType\": \"BLOCK\", \"errorCode\": \"CART_EXPIRED\", \"frontendError\":"
            + " {\"code\": \"P-2003\", \"title\": \"t\", \"description\": \"d\"}}",
        // displayType fora do enum
        "{\"displayType\": \"TOAST\", \"errorCode\": \"CART_EXPIRED\", \"frontendError\":"
            + " {\"code\": \"P-2003\", \"title\": \"t\", \"description\": \"d\", \"primaryButton\": "
            + BUTTON
            + "}}",
        // campo extra (ex.: stack trace)
        "{\"displayType\": \"BLOCK\", \"errorCode\": \"CART_EXPIRED\", \"trace\": \"x\","
            + " \"frontendError\": {\"code\": \"P-2003\", \"title\": \"t\", \"description\": \"d\","
            + " \"primaryButton\": "
            + BUTTON
            + "}}",
        // secondaryButton nulo em vez de omitido
        "{\"displayType\": \"BLOCK\", \"errorCode\": \"CART_EXPIRED\", \"frontendError\":"
            + " {\"code\": \"P-2003\", \"title\": \"t\", \"description\": \"d\", \"primaryButton\": "
            + BUTTON
            + ", \"secondaryButton\": null}}"
      })
  void rejectsResponsesOutsideTheContract(String json) {
    assertThatThrownBy(() -> ErrorResponseSchema.assertValid(json))
        .isInstanceOf(AssertionError.class);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"displayType\": \"BLOCK\", \"errorCode\": \"CART_EXPIRED\", \"frontendError\":"
            + " {\"code\": \"P-2003\", \"title\": \"t\", \"description\": \"d\", \"primaryButton\": "
            + BUTTON
            + "}}"
      })
  void acceptsAMinimalValidResponse(String json) {
    assertThatCode(() -> ErrorResponseSchema.assertValid(json)).doesNotThrowAnyException();
  }
}
